package com.example.chat.abs

import android.content.Context
import android.util.Log
import com.example.chat.ChatEngine
import com.example.chat.ChatProtocol
import com.example.chat.MqttConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * 🏰 Absolutions hub: joined servers, the public directory, members and RSVPs.
 *
 * Topics (all under app_chat_v1/abs/):
 *  - `dir/<SID>`            retained public card (Discover); empty = unlisted
 *  - `s/<SID>/meta`         retained full server JSON (owner/mods edit; `deleted` = gone for everyone)
 *  - `s/<SID>/m/<uid>`      retained member card; empty = left / kicked
 *  - `s/<SID>/rsvp/<uid>`   retained list of event ids this member is going to
 *
 * The invite code IS the server id (8 unguessable chars), so private servers stay private.
 */
object AbsolutionHub {
    private const val TAG = "AbsolutionHub"
    private const val PREFS = "absolutions_v1"
    const val HQ_ID = "HQ"
    private val ROOT = "${ChatProtocol.ROOT}/abs"
    private val CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engine: ChatEngine? = null
    private var ctx: Context? = null
    private var started = false

    private val joined = LinkedHashMap<String, Absolution>()
    private val pending = LinkedHashMap<String, Long>()
    private val dir = LinkedHashMap<String, AbsCard>()
    private val membersMap = HashMap<String, LinkedHashMap<String, AbsMember>>()
    private val rsvpMap = HashMap<String, HashMap<String, Set<String>>>()
    private val outbox = LinkedHashMap<String, Pair<String, Boolean>>()
    private var order = mutableListOf<String>()
    private var dirCardJob: Job? = null

    /** HQ "Community" category comes from the classic user-created public rooms. */
    private val _hqCommunity = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    private val _servers = MutableStateFlow<List<Absolution>>(listOf(hq()))
    /** HQ first, then my Absolutions in my order. */
    val servers: StateFlow<List<Absolution>> = _servers.asStateFlow()
    private val _directory = MutableStateFlow<List<AbsCard>>(emptyList())
    val directory: StateFlow<List<AbsCard>> = _directory.asStateFlow()
    private val _members = MutableStateFlow<Map<String, List<AbsMember>>>(emptyMap())
    val members: StateFlow<Map<String, List<AbsMember>>> = _members.asStateFlow()
    private val _rsvps = MutableStateFlow<Map<String, Map<String, Set<String>>>>(emptyMap())
    /** sid → (eventId → member ids going). */
    val rsvps: StateFlow<Map<String, Map<String, Set<String>>>> = _rsvps.asStateFlow()
    private val _pendingJoins = MutableStateFlow<Set<String>>(emptySet())
    val pendingJoins: StateFlow<Set<String>> = _pendingJoins.asStateFlow()
    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toasts: SharedFlow<String> = _toasts.asSharedFlow()

    // ================================================================== lifecycle

    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        ctx = context.applicationContext
        val e = ChatEngine.get(context)
        engine = e
        load()
        e.absListener = { topic, raw, retained -> onRaw(topic, raw, retained) }
        val subs = LinkedHashMap<String, Int>()
        subs["$ROOT/dir/+"] = 0
        joined.keys.forEach { subs["$ROOT/s/$it/#"] = 1 }
        e.subscribeExtra(subs)
        emit()
        scope.launch {
            e.connectionState.collect { st -> if (st == MqttConnectionState.CONNECTED) onConnected() }
        }
        scope.launch {
            e.publicRooms.collect { rooms ->
                _hqCommunity.value = rooms.filter { !it.room.builtIn && !it.room.id.startsWith("abs.") && !it.room.id.startsWith("hq.") }
                    .map { it.room.id to it.room.topic }
                synchronized(this@AbsolutionHub) { emit() }
            }
        }
        // Make sure every chamber of my servers is a joined conversation (unread dots + notifications).
        scope.launch { delay(2500); joined.values.toList().forEach { joinChambers(it) } }
    }

    private fun onConnected() {
        val me = engine?.me.orEmpty()
        val flush: List<Pair<String, Pair<String, Boolean>>>
        synchronized(this) {
            flush = outbox.entries.map { it.key to it.value }
            outbox.clear()
        }
        flush.forEach { (t, p) -> pub(t, p.first, p.second) }
        // Idempotent retained state: my member cards + everything I own.
        synchronized(this) { joined.values.toList() }.forEach { s ->
            publishMemberCard(s.id)
            if (s.ownerId == me) {
                pub("$ROOT/s/${s.id}/meta", s.toJson().toString(), true)
                if (s.public) publishDirCard(s) else pub("$ROOT/dir/${s.id}", "", true)
            }
        }
    }

    private fun pub(topic: String, payload: String, retain: Boolean) {
        val ok = engine?.publishExtra(topic, payload, retain) == true
        if (!ok) synchronized(this) { outbox[topic] = payload to retain }
    }

    // ================================================================== incoming

    private fun onRaw(topic: String, raw: String, retained: Boolean) {
        val rest = topic.removePrefix("$ROOT/")
        val parts = rest.split('/')
        try {
            when {
                parts.size == 2 && parts[0] == "dir" -> onDir(parts[1], raw)
                parts.size == 3 && parts[0] == "s" && parts[2] == "meta" -> onMeta(parts[1], raw)
                parts.size == 4 && parts[0] == "s" && parts[2] == "m" -> onMember(parts[1], parts[3], raw)
                parts.size == 4 && parts[0] == "s" && parts[2] == "rsvp" -> onRsvp(parts[1], parts[3], raw)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "abs $topic: ${t.message}")
        }
    }

    @Synchronized
    private fun onDir(sid: String, raw: String) {
        if (raw.isBlank()) dir.remove(sid) else AbsCard.fromJson(JSONObject(raw))?.let { if (it.id == sid) dir[sid] = it }
        _directory.value = dir.values.sortedWith(compareByDescending<AbsCard> { it.members }.thenByDescending { it.updatedAt })
    }

    private fun onMeta(sid: String, raw: String) {
        if (raw.isBlank()) return
        val incoming = Absolution.fromJson(JSONObject(raw))?.takeIf { it.id == sid } ?: return
        val me = engine?.me.orEmpty()
        var joinedNow: Absolution? = null
        var removed: String? = null
        synchronized(this) {
            val cur = joined[sid]
            val wasPending = pending.remove(sid) != null
            if (cur == null && !wasPending) return
            if (cur != null) {
                if (incoming.updatedAt <= cur.updatedAt) return
                // Only the owner or a mod (as of the version I have) may edit.
                val editor = incoming.editedBy.ifBlank { incoming.ownerId }
                if (editor != cur.ownerId && editor !in cur.mods) return
                if (incoming.ownerId != cur.ownerId && editor != cur.ownerId) return
            }
            _pendingJoins.value = pending.keys.toSet()
            when {
                incoming.deleted -> {
                    if (cur != null || wasPending) removed = if (cur != null) "“${incoming.name}” was deleted by its owner" else "That Absolution no longer exists"
                    cur?.let { dropLocal(it) }
                }
                me.isNotBlank() && me in incoming.banned -> {
                    removed = "You were removed from “${incoming.name}”"
                    dropLocal(cur ?: incoming)
                }
                else -> {
                    joined[sid] = incoming
                    if (sid !in order) order.add(sid)
                    if (cur == null) joinedNow = incoming
                    save()
                }
            }
            emit()
        }
        removed?.let { _toasts.tryEmit(it) }
        val j = joinedNow
        if (j != null) {
            publishMemberCard(sid)
            _toasts.tryEmit("Joined ${j.icon} ${j.name}")
        }
        joined[sid]?.let { joinChambers(it) }
    }

    @Synchronized
    private fun onMember(sid: String, uid: String, raw: String) {
        val map = membersMap.getOrPut(sid) { LinkedHashMap() }
        if (raw.isBlank()) map.remove(uid) else {
            val o = JSONObject(raw)
            map[uid] = AbsMember(uid, o.optString("name").ifBlank { uid }.take(40), o.optString("badge").takeIf { it.isNotBlank() }, o.optLong("joinedAt"))
        }
        _members.value = membersMap.mapValues { (_, v) -> v.values.sortedBy { it.joinedAt } }
        // The owner keeps the public directory's member count fresh (debounced).
        val s = joined[sid] ?: return
        if (s.public && s.ownerId == engine?.me) {
            dirCardJob?.cancel()
            dirCardJob = scope.launch { delay(4000); publishDirCard(s) }
        }
    }

    @Synchronized
    private fun onRsvp(sid: String, uid: String, raw: String) {
        val going: Set<String> = if (raw.isBlank()) emptySet() else {
            val a = JSONObject(raw).optJSONArray("going") ?: JSONArray()
            (0 until a.length()).map { a.optString(it) }.toSet()
        }
        val perEvent = rsvpMap.getOrPut(sid) { HashMap() }
        perEvent.keys.toList().forEach { ev -> perEvent[ev] = perEvent[ev].orEmpty() - uid }
        going.forEach { ev -> perEvent[ev] = perEvent[ev].orEmpty() + uid }
        _rsvps.value = rsvpMap.mapValues { (_, v) -> v.toMap() }
    }

    // ================================================================== actions

    fun newCode(): String {
        val r = SecureRandom()
        return String(CharArray(8) { CODE_CHARS[r.nextInt(CODE_CHARS.size)] })
    }

    /** Pulls the 8-char code out of a pasted code or invite link. */
    fun parseCode(raw: String): String? {
        val up = raw.trim().uppercase()
        return Regex("\\b([A-Z0-9]{8})\\b").findAll(up).map { it.groupValues[1] }
            .filter { c -> c.all { ch -> ch in CODE_CHARS } }
            .lastOrNull()
    }

    fun inviteText(s: Absolution): String =
        "⚔️ Join my Absolution “${s.name}” ${s.icon} on Absolution chat!\nCode: ${s.id}\nabsolution://join/${s.id}"

    fun create(name: String, icon: String, color: Long, banner: String, isPublic: Boolean, description: String, templateId: String): Absolution {
        val e = engine ?: error("hub not started")
        val sid = newCode()
        val t = AbsTemplates.ALL.firstOrNull { it.id == templateId } ?: AbsTemplates.ALL.first()
        val cats = t.cats.mapIndexed { i, (emoji, cname, chs) ->
            AbsCategory("c$i", cname, emoji, chs.mapIndexed { j, (che, chn, kind) ->
                val cid = "k${i}x$j"
                Chamber(cid, chn, che, kind = kind, room = "abs.${sid.lowercase()}.$cid")
            })
        }
        val s = Absolution(
            id = sid, name = name.trim().take(40).ifBlank { "My Absolution" }, icon = icon, color = color, banner = banner,
            description = description.trim().take(200), ownerId = e.me, ownerName = e.meName, public = isPublic,
            categories = cats, rules = t.rules,
            events = emptyList(), updatedAt = System.currentTimeMillis(), editedBy = e.me
        )
        synchronized(this) {
            joined[sid] = s; order.add(sid); save(); emit()
        }
        e.subscribeExtra(mapOf("$ROOT/s/$sid/#" to 1))
        pub("$ROOT/s/$sid/meta", s.toJson().toString(), true)
        if (isPublic) publishDirCard(s)
        publishMemberCard(sid)
        joinChambers(s)
        return s
    }

    /** Owner / mod edit: applies [change] to the latest copy, bumps the version and syncs. */
    fun edit(sid: String, change: (Absolution) -> Absolution): Boolean {
        val e = engine ?: return false
        val updated: Absolution
        val oldRooms: Set<String>
        synchronized(this) {
            val cur = joined[sid] ?: return false
            if (!cur.canManage(e.me)) { _toasts.tryEmit("Only the owner or mods can change this"); return false }
            oldRooms = cur.allChambers.map { it.room }.toSet()
            updated = change(cur).copy(id = cur.id, ownerId = cur.ownerId, updatedAt = maxOf(System.currentTimeMillis(), cur.updatedAt + 1), editedBy = e.me)
            joined[sid] = updated; save(); emit()
        }
        pub("$ROOT/s/$sid/meta", updated.toJson().toString(), true)
        if (updated.public) publishDirCard(updated) else pub("$ROOT/dir/$sid", "", true)
        val gone = oldRooms - updated.allChambers.map { it.room }.toSet()
        if (gone.isNotEmpty()) e.leaveChambers(gone.toList())
        joinChambers(updated)
        return true
    }

    /** Owner only: deletes the Absolution for EVERY member (retained tombstone). */
    fun delete(sid: String) {
        val e = engine ?: return
        val cur = synchronized(this) { joined[sid] } ?: return
        if (cur.ownerId != e.me) { _toasts.tryEmit("Only the owner can delete an Absolution"); return }
        val tomb = cur.copy(deleted = true, categories = emptyList(), events = emptyList(), rules = emptyList(),
            updatedAt = maxOf(System.currentTimeMillis(), cur.updatedAt + 1), editedBy = e.me)
        pub("$ROOT/s/$sid/meta", tomb.toJson().toString(), true)
        pub("$ROOT/dir/$sid", "", true)
        pub("$ROOT/s/$sid/m/${e.me}", "", true)
        synchronized(this) { dropLocal(cur); emit() }
        _toasts.tryEmit("🗑️ “${cur.name}” deleted")
    }

    fun leave(sid: String) {
        val e = engine ?: return
        val cur = synchronized(this) { joined[sid] } ?: return
        if (cur.ownerId == e.me) { _toasts.tryEmit("You own this. Delete it instead, or make someone else owner first"); return }
        pub("$ROOT/s/$sid/m/${e.me}", "", true)
        pub("$ROOT/s/$sid/rsvp/${e.me}", "", true)
        synchronized(this) { dropLocal(cur); emit() }
        _toasts.tryEmit("Left “${cur.name}”")
    }

    fun join(codeRaw: String): Boolean {
        val e = engine ?: return false
        val sid = parseCode(codeRaw) ?: run { _toasts.tryEmit("That doesn't look like an invite code (8 letters/numbers)"); return false }
        synchronized(this) {
            if (joined.containsKey(sid)) { _toasts.tryEmit("You're already in “${joined[sid]?.name}”"); return true }
            pending[sid] = System.currentTimeMillis(); _pendingJoins.value = pending.keys.toSet()
        }
        e.subscribeExtra(mapOf("$ROOT/s/$sid/#" to 1))
        scope.launch {
            delay(12_000)
            val stillPending = synchronized(this@AbsolutionHub) {
                val was = pending.remove(sid) != null
                _pendingJoins.value = pending.keys.toSet()
                was
            }
            if (stillPending) {
                if (!joined.containsKey(sid)) {
                    e.unsubscribeExtra(listOf("$ROOT/s/$sid/#"))
                    _toasts.tryEmit(if (e.connectionState.value == MqttConnectionState.CONNECTED) "No Absolution found for code $sid" else "You're offline. Try the code again when connected")
                }
            }
        }
        return true
    }

    /** Owner: promote / demote a mod. */
    fun setMod(sid: String, uid: String, on: Boolean) {
        val me = engine?.me ?: return
        val cur = joined[sid] ?: return
        if (cur.ownerId != me) { _toasts.tryEmit("Only the owner can change roles"); return }
        edit(sid) { it.copy(mods = if (on) it.mods + uid else it.mods - uid) }
    }

    /** Owner / mod: removes a member (mods can't kick the owner or other mods). */
    fun kick(sid: String, uid: String) {
        val me = engine?.me ?: return
        val cur = joined[sid] ?: return
        if (uid == cur.ownerId || (uid in cur.mods && me != cur.ownerId)) { _toasts.tryEmit("You can't remove them"); return }
        if (edit(sid) { it.copy(banned = it.banned + uid, mods = it.mods - uid) }) {
            pub("$ROOT/s/$sid/m/$uid", "", true)
            _toasts.tryEmit("Removed from ${cur.name}")
        }
    }

    fun unban(sid: String, uid: String) { edit(sid) { it.copy(banned = it.banned - uid) } }

    fun toggleRsvp(sid: String, eventId: String) {
        val me = engine?.me ?: return
        if (me.isBlank()) return
        val mine = rsvpMap[sid].orEmpty().filter { (_, v) -> me in v }.keys.toMutableSet()
        if (!mine.add(eventId)) mine.remove(eventId)
        pub("$ROOT/s/$sid/rsvp/$me", JSONObject().put("going", JSONArray(mine.toList())).toString(), true)
        onRsvp(sid, me, JSONObject().put("going", JSONArray(mine.toList())).toString())
    }

    @Synchronized
    fun move(sid: String, delta: Int) {
        val i = order.indexOf(sid); val j = i + delta
        if (i < 0 || j !in order.indices) return
        order.removeAt(i); order.add(j, sid); save(); emit()
    }

    fun server(sid: String): Absolution? = _servers.value.firstOrNull { it.id == sid }

    /** Which server + chamber a room conversation belongs to (for headers and post locks). */
    fun locate(room: String): Pair<Absolution, Chamber>? {
        for (s in _servers.value) s.allChambers.firstOrNull { it.room == room }?.let { return s to it }
        _servers.value.firstOrNull { it.feedRoom == room }?.let { s -> return s to Chamber("feed", "feed", "📰", "Posts from the whole Absolution", ChamberKind.TEXT, s.feedRoom) }
        return null
    }

    /** The reason I can't post in [room], or null if I can. */
    fun postLock(room: String): String? {
        val (s, ch) = locate(room) ?: return null
        val me = engine?.me.orEmpty()
        return if (ch.kind == ChamberKind.ANNOUNCE && !s.canManage(me)) "📣 Only the owner and mods can post in ${ch.name}" else null
    }

    fun openChamber(s: Absolution, ch: Chamber): String =
        engine!!.joinChamber(ch.room, "${ch.emoji} ${ch.name}".trim() + if (s.builtIn) "" else " · ${s.name}")

    fun openFeed(s: Absolution): String = engine!!.joinChamber(s.feedRoom, "📰 Feed · ${s.name}")

    // ================================================================== internals

    private fun joinChambers(s: Absolution) {
        val e = engine ?: return
        if (s.builtIn) return
        s.allChambers.forEach { ch -> e.joinChamber(ch.room, "${ch.emoji} ${ch.name} · ${s.name}", beat = false) }
    }

    private fun publishMemberCard(sid: String) {
        val e = engine ?: return
        if (e.me.isBlank()) return
        val o = JSONObject().put("name", e.meName).put("joinedAt", membersMap[sid]?.get(e.me)?.joinedAt?.takeIf { it > 0 } ?: System.currentTimeMillis())
        e.meBadge?.let { o.put("badge", it) }
        pub("$ROOT/s/$sid/m/${e.me}", o.toString(), true)
    }

    private fun publishDirCard(s: Absolution) {
        if (!s.public || s.deleted) return
        val count = (membersMap[s.id]?.size ?: 0).coerceAtLeast(1)
        pub("$ROOT/dir/${s.id}", AbsCard(s.id, s.name, s.icon, s.color, s.iconUrl, s.description, count, s.ownerName, s.updatedAt).toJson().toString(), true)
    }

    /** Caller holds the lock. */
    private fun dropLocal(s: Absolution) {
        joined.remove(s.id); order.remove(s.id); pending.remove(s.id)
        membersMap.remove(s.id); rsvpMap.remove(s.id)
        _pendingJoins.value = pending.keys.toSet()
        engine?.unsubscribeExtra(listOf("$ROOT/s/${s.id}/#"))
        engine?.leaveChambers(s.allChambers.map { it.room } + s.feedRoom)
        save()
    }

    /** Caller holds the lock. */
    private fun emit() {
        val mine = order.mapNotNull { joined[it] }
        _servers.value = listOf(hq()) + mine
    }

    private fun hq(): Absolution {
        val community = _hqCommunityOrEmpty()
        val cats = mutableListOf(
            AbsCategory("start", "Start Here", "📌", listOf(
                Chamber("welcome", "welcome", "👋", "Say hi to everyone in Absolution", ChamberKind.TEXT, "hq.welcome"),
                Chamber("faq", "faq", "❓", "Questions about the app", ChamberKind.TEXT, "hq.faq"),
                Chamber("ideas", "ideas", "💡", "Ideas for MAGIN-X and the app", ChamberKind.TEXT, "hq.ideas")
            )),
            AbsCategory("hang", "Hangout", "💬", listOf(
                Chamber("general", "general", "💬", "Hang out with everyone in Absolution 👋", ChamberKind.TEXT, "general"),
                Chamber("anime", "anime", "🌸", "Anime talk, recs & hot takes", ChamberKind.TEXT, "anime"),
                Chamber("gaming", "gaming", "🎮", "Squad up · Fortnite, FIFA & more", ChamberKind.TEXT, "gaming"),
                Chamber("memes", "memes", "😂", "Post your best memes", ChamberKind.TEXT, "memes")
            )),
            AbsCategory("bugs", "Bug Reports", "🐛", listOf(
                Chamber("android-bugs", "android-bugs", "🤖", "Something broke? Tell us here", ChamberKind.TEXT, "hq.android-bugs")
            ))
        )
        if (community.isNotEmpty()) cats += AbsCategory("community", "Community Rooms", "🌐", community.map { (id, topic) -> Chamber(id, id, "#", topic, ChamberKind.TEXT, id) })
        return Absolution(
            id = HQ_ID, name = "Absolution HQ", icon = "🛡️", color = 0xFF7C4DFF, banner = "aurora",
            description = "The official home of everyone on Absolution chat", ownerId = "system", ownerName = "Absolution",
            public = true, categories = cats, builtIn = true, updatedAt = 0L,
            rules = listOf("Be kind. No hate, harassment or bullying.", "No spam, scams or self-promo.", "Keep NSFW out of every chamber.",
                "Roast messages, never people (MAGIN-X is watching 👀).", "Report bugs in #android-bugs.")
        )
    }

    private fun _hqCommunityOrEmpty(): List<Pair<String, String>> = runCatching { _hqCommunity.value }.getOrNull().orEmpty()

    private fun save() {
        val c = ctx ?: return
        val arr = JSONArray()
        order.forEach { sid -> joined[sid]?.let { arr.put(it.toJson()) } }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("servers", arr.toString()).apply()
    }

    private fun load() {
        val c = ctx ?: return
        val raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("servers", null) ?: return
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val s = Absolution.fromJson(arr.getJSONObject(i)) ?: continue
                if (s.deleted) continue
                joined[s.id] = s; order.add(s.id)
            }
        }
    }

    // ---------------------------------------------------------------- local UI prefs (collapsed categories, rules read)

    fun collapsed(context: Context, sid: String): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("col_$sid", emptySet()).orEmpty()

    fun setCollapsed(context: Context, sid: String, catId: String, collapsed: Boolean) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cur = p.getStringSet("col_$sid", emptySet()).orEmpty().toMutableSet()
        if (collapsed) cur.add(catId) else cur.remove(catId)
        p.edit().putStringSet("col_$sid", cur).apply()
    }

    fun rulesAccepted(context: Context, s: Absolution): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("rules_${s.id}", -1) == s.rules.hashCode()

    fun acceptRules(context: Context, s: Absolution) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("rules_${s.id}", s.rules.hashCode()).apply()
    }

    fun lastServer(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("last", HQ_ID) ?: HQ_ID
    fun setLastServer(context: Context, sid: String) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last", sid).apply() }
}
