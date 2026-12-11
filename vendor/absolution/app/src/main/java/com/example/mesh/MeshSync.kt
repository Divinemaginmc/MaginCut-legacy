package com.example.mesh

import android.content.Context
import android.util.Log
import com.example.ai.magin.MaginMemoryCore
import com.example.chat.AccountHash
import com.example.chat.ChatEngine
import com.example.chat.ChatKind
import com.example.chat.ChatMessage
import com.example.chat.ChatProtocol
import com.example.chat.Conversation
import com.example.social.VaultItem
import com.example.social.VaultStore
import com.example.social.XpLedger
import com.example.ui.chat.AuraLedger
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Account-bound sync over the Gun.js mesh ([GunMesh]).
 *
 *  • Account: the signed-in Google account is mapped to a `gun.user()` (alias + password derived
 *    from the account) — sign in on any phone and the same encrypted user graph opens.
 *  • Profile (abs_id, username, avatar_url, aura_points, xp), MAGIN-X memory, the chat list, the
 *    Vault and the MAGIN-X DM live in that graph (private parts SEA-encrypted).
 *  • DMs + Public Rooms: `absolution_rooms/<roomId>/<msgId>` with `.map().on()` live subscriptions.
 *    DM payloads are end-to-end encrypted (ECDH between the two users' SEA keys).
 *
 * MQTT stays the instant transport; everything is de-duplicated by message id.
 */
object MeshSync : ChatEngine.CloudSink {
    private const val TAG = "MeshSync"
    private const val PREFS = "absolution_mesh"

    enum class Status { OFF, GUEST, CONNECTING, SIGNED_IN, OFFLINE }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var app: Context? = null
    @Volatile private var engine: ChatEngine? = null
    @Volatile private var started = false
    @Volatile private var authed = false
    @Volatile private var restored = false
    @Volatile private var loginUid: String? = null
    @Volatile private var cloudAbs: String? = null
    private val sessionStart = System.currentTimeMillis()

    private val _status = MutableStateFlow(Status.OFF)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _restoredAbsId = MutableStateFlow<String?>(null)
    /** abs_id stored in the account — the ViewModel adopts it so DMs follow the account to a new phone. */
    val restoredAbsId: StateFlow<String?> = _restoredAbsId.asStateFlow()

    private val _restoredName = MutableStateFlow<String?>(null)
    val restoredName: StateFlow<String?> = _restoredName.asStateFlow()

    private val _lastSync = MutableStateFlow(0L)
    val lastSync: StateFlow<Long> = _lastSync.asStateFlow()

    val peers: StateFlow<Int> get() = GunMesh.peers

    private val subscribed = ConcurrentHashMap<String, Pair<String, ChatKind>>() // mesh room → (conversation, kind)
    private val remoteVault = ConcurrentHashMap.newKeySet<String>()
    private val pushedVault = ConcurrentHashMap.newKeySet<String>()
    private val vaultTombstones = ConcurrentHashMap.newKeySet<String>()
    private val levelReqs = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    private val reqSeq = AtomicInteger(1)
    private val debounce = ConcurrentHashMap<String, Job>()
    private var retryJob: Job? = null

    // ------------------------------------------------------------------ lifecycle

    fun start(context: Context) {
        synchronized(this) {
            if (started) return
            started = true
        }
        val c = context.applicationContext
        app = c
        val eng = ChatEngine.get(c)
        engine = eng
        eng.cloudSink = this
        GunMesh.start(c)
        scope.launch { GunMesh.events.collect { o -> runCatching { handle(o) }.onFailure { Log.w(TAG, "event: ${it.message}") } } }
        scope.launch { GunMesh.running.collect { up -> if (up) onMeshUp(force = true) } }
        scope.launch {
            eng.conversations.collect { list ->
                syncSubscriptions(list)
                if (authed && restored) later("convs", 2_500) { pushConversations() }
            }
        }
        runCatching {
            FirebaseAuth.getInstance().addAuthStateListener { scope.launch { onMeshUp(force = false) } }
        }
        scope.launch { XpLedger.xp.drop(1).collect { later("profile", 4_000) { pushProfile() } } }
        scope.launch { AuraLedger.version.drop(1).collect { later("profile", 4_000) { pushProfile() } } }
        scope.launch { MaginMemoryCore.facts.drop(1).collect { later("memory", 2_000) { pushMemory() } } }
        scope.launch { VaultStore.items.collect { items -> if (authed && restored) later("vault", 800) { syncVault(items) } } }
    }

    private fun later(key: String, ms: Long, block: suspend () -> Unit) {
        debounce[key]?.cancel()
        debounce[key] = scope.launch {
            delay(ms)
            runCatching { block() }
        }
    }

    private fun onMeshUp(force: Boolean) {
        if (!GunMesh.running.value) return
        if (force) subscribed.clear()
        engine?.conversations?.value?.let { syncSubscriptions(it) }
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        if (user == null || user.isAnonymous) {
            if (authed) GunMesh.cmd("logout")
            authed = false
            restored = false
            loginUid = null
            _status.value = Status.GUEST
            return
        }
        if (!force && loginUid == user.uid && (authed || _status.value == Status.CONNECTING)) return
        if (force) { authed = false; restored = false }
        loginUid = user.uid
        _status.value = Status.CONNECTING
        val (alias, pass) = credentials(user.uid, user.email.orEmpty())
        GunMesh.cmd("login", JSONObject().put("alias", alias).put("pass", pass))
    }

    /**
     * Google account → gun.user() credentials. Same account = same alias/password on every phone,
     * so logging in anywhere opens the same SEA key pair (and therefore the same encrypted data).
     */
    private fun credentials(uid: String, email: String): Pair<String, String> {
        val alias = "abx_" + sha256("absolution-mesh-alias:$uid").take(40)
        val pass = sha256("absolution-mesh-pass-v1:$uid:${email.trim().lowercase()}")
        return alias to pass
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    // ------------------------------------------------------------------ events from mesh.js

    private fun handle(o: JSONObject) {
        when (o.optString("ev")) {
            "auth" -> onAuth(o)
            "restore" -> onRestore(o)
            "msg" -> onMessage(o.optString("room"), o.optJSONObject("m") ?: return)
            "react" -> {
                val (conv, _) = subscribed[o.optString("room")] ?: return
                engine?.applyMeshReaction(conv, o.optString("mid"), o.optString("abs"), o.optString("n"), o.optString("e"))
            }
            "del" -> {
                val (conv, _) = subscribed[o.optString("room")] ?: return
                engine?.deleteMeshMessage(conv, o.optString("id"))
            }
            "magin" -> onMaginMessage(o.optJSONObject("m") ?: return)
            "vault" -> onRemoteVault(o.optString("id"), o.optJSONObject("item"))
            "vaultDel" -> onRemoteVaultDelete(o.optString("id"))
            "levels" -> levelReqs.remove(o.optInt("req"))?.complete(o.optJSONObject("map") ?: JSONObject())
        }
    }

    private fun onAuth(o: JSONObject) {
        if (o.optBoolean("ok")) {
            authed = true
            retryJob?.cancel()
            _status.value = Status.SIGNED_IN
            if (!restored) GunMesh.cmd("restore")
            return
        }
        authed = false
        restored = false
        if (o.optString("err") == "signed out") return
        _status.value = Status.OFFLINE
        Log.w(TAG, "mesh login: ${o.optString("err")}")
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(45_000)
            loginUid = null
            onMeshUp(force = false)
        }
    }

    private fun onRestore(o: JSONObject) {
        val c = app ?: return
        val eng = engine ?: return
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val linkKey = "linked_" + (loginUid ?: "")
        val firstLink = !prefs.getBoolean(linkKey, false)

        val p = o.optJSONObject("profile")
        val cloudAbsId = p?.optString("abs_id").orEmpty().takeIf { it.isNotBlank() }
        cloudAbs = cloudAbsId ?: eng.currentUserId.takeIf { it.isNotBlank() }
        if (p != null) {
            if (cloudAbsId != null && cloudAbsId != eng.currentUserId) _restoredAbsId.value = cloudAbsId
            p.optString("username").takeIf { it.isNotBlank() }?.let { _restoredName.value = it }
            XpLedger.restoreAtLeast(p.optInt("xp"))
            cloudAbs?.let { AuraLedger.restoreLifetimeAtLeast(c, it, p.optInt("aura_points")) }
        }
        val priv = o.optJSONObject("priv")
        priv?.optJSONArray("magin_memory")?.let { MaginMemoryCore.mergeRemote(it, replace = !firstLink) }
        priv?.optJSONArray("conversations")?.let { restoreConversations(it) }

        restored = true
        prefs.edit().putBoolean(linkKey, true).apply()
        _lastSync.value = System.currentTimeMillis()

        scope.launch {
            pushProfile()
            pushMemory()
            pushConversations()
            syncVault(VaultStore.items.value)
            // Let the ViewModel adopt the account's abs_ id first, so DM rooms get the right keys.
            delay(6_000)
            val me = engine?.currentUserId.orEmpty()
            if (me.isNotBlank() && me == (cloudAbs ?: me) && !prefs.getBoolean("history_" + (loginUid ?: ""), false)) {
                uploadHistory()
                prefs.edit().putBoolean("history_" + (loginUid ?: ""), true).apply()
            }
        }
    }

    private fun restoreConversations(arr: JSONArray) {
        val eng = engine ?: return
        val have = eng.conversations.value.map { it.id }.toSet()
        for (i in 0 until arr.length().coerceAtMost(80)) {
            val c = arr.optJSONObject(i) ?: continue
            val id = c.optString("id")
            if (id.isBlank() || id in have || id == ChatEngine.MAGIN_CONVERSATION_ID) continue
            val target = c.optString("target")
            if (target.isBlank()) continue
            when (c.optString("kind")) {
                ChatKind.ROOM.name -> eng.joinRoom(target)
                ChatKind.DM.name -> eng.startDm(target, c.optString("title").takeIf { it.isNotBlank() })
            }
        }
    }

    private fun onMessage(room: String, m: JSONObject) {
        val (conv, kind) = subscribed[room] ?: return
        val eng = engine ?: return
        val msg = ChatEngine.MeshMessage(
            id = m.optString("id"),
            senderId = m.optString("s"),
            senderName = m.optString("n").ifBlank { m.optString("s") },
            text = m.optString("t"),
            timestampMillis = m.optLong("ts"),
            badge = m.optNullable("b"),
            replyToId = m.optNullable("rid"),
            replyToName = m.optNullable("rn"),
            replyToText = m.optNullable("rt"),
            via = m.optNullable("v")
        )
        if (msg.id.isBlank() || msg.senderId.isBlank()) return
        val target = conv.substringAfter(':')
        eng.importMesh(conv, kind, target, msg, live = msg.timestampMillis > sessionStart - 90_000L)
    }

    private fun onMaginMessage(m: JSONObject) {
        val eng = engine ?: return
        val msg = ChatEngine.MeshMessage(
            id = m.optString("id"),
            senderId = m.optString("s"),
            senderName = m.optString("n").ifBlank { if (m.optString("s") == ChatEngine.MAGIN_ID) ChatEngine.MAGIN_NAME else "You" },
            text = m.optString("t"),
            timestampMillis = m.optLong("ts"),
            badge = m.optNullable("b"),
            replyToId = m.optNullable("rid"),
            replyToName = m.optNullable("rn"),
            replyToText = m.optNullable("rt"),
            outgoingHint = m.optBoolean("o")
        )
        eng.importMesh(ChatEngine.MAGIN_CONVERSATION_ID, ChatKind.DM, ChatEngine.MAGIN_ID, msg, live = false)
    }

    private fun JSONObject.optNullable(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

    // ------------------------------------------------------------------ rooms

    private fun meshRoom(conversation: Conversation, me: String): String? = when {
        conversation.id == ChatEngine.MAGIN_CONVERSATION_ID -> null
        conversation.kind == ChatKind.ROOM -> ChatProtocol.normalizeId(conversation.targetId).takeIf { it.isNotBlank() }
        conversation.kind == ChatKind.DM && me.isNotBlank() && conversation.targetId.isNotBlank() && conversation.targetId != ChatEngine.MAGIN_ID ->
            "dm:" + ChatProtocol.dmKey(me, conversation.targetId)
        else -> null
    }

    private fun syncSubscriptions(list: List<Conversation>) {
        if (!GunMesh.running.value) return
        val me = engine?.currentUserId.orEmpty()
        val want = HashMap<String, Pair<String, ChatKind>>()
        list.take(120).forEach { c -> meshRoom(c, me)?.let { want[it] = c.id to c.kind } }
        subscribed.keys.filter { it !in want }.forEach { room ->
            subscribed.remove(room)
            GunMesh.cmd("unsub", JSONObject().put("room", room))
        }
        want.forEach { (room, v) ->
            if (subscribed.put(room, v) == null) {
                GunMesh.cmd("sub", JSONObject().put("room", room).put("dm", v.second == ChatKind.DM))
            }
        }
    }

    // ------------------------------------------------------------------ ChatEngine.CloudSink

    override fun onSent(message: ChatMessage, conversation: Conversation) {
        val eng = engine ?: return
        if (conversation.id == ChatEngine.MAGIN_CONVERSATION_ID) {
            if (authed) GunMesh.cmd("maginPut", JSONObject().put("m", maginJson(message)))
            return
        }
        val room = meshRoom(conversation, eng.currentUserId) ?: return
        val via = if (message.senderId == ChatEngine.MAGIN_ID) eng.currentUserId.ifBlank { "magin" } else null
        sendToMesh(room, conversation, message, via)
    }

    override fun onReact(conversation: Conversation, messageId: String, actorId: String, actorName: String, emoji: String) {
        val room = meshRoom(conversation, engine?.currentUserId.orEmpty()) ?: return
        GunMesh.cmd(
            "react",
            JSONObject().put("room", room).put("mid", messageId).put("abs", actorId).put("e", emoji).put("n", actorName)
        )
    }

    override fun onUnsend(conversation: Conversation, messageId: String) {
        val room = meshRoom(conversation, engine?.currentUserId.orEmpty()) ?: return
        GunMesh.cmd("del", JSONObject().put("room", room).put("id", messageId))
    }

    override fun onMaginCleared() {
        if (authed) GunMesh.cmd("maginClear")
    }

    private fun sendToMesh(room: String, conversation: Conversation, message: ChatMessage, via: String?) {
        val m = JSONObject()
            .put("id", message.id)
            .put("s", message.senderId)
            .put("n", message.senderName)
            .put("t", message.text)
            .put("ts", message.timestampMillis)
        message.senderBadge?.let { m.put("b", it) }
        message.replyToId?.let { m.put("rid", it) }
        message.replyToName?.let { m.put("rn", it) }
        message.replyToText?.let { m.put("rt", it) }
        via?.let { m.put("v", it) }
        val cmd = JSONObject().put("room", room).put("m", m)
        if (conversation.kind == ChatKind.DM) cmd.put("dm", JSONObject().put("peer", conversation.targetId))
        GunMesh.cmd("send", cmd)
    }

    private fun maginJson(message: ChatMessage): JSONObject = JSONObject()
        .put("id", message.id)
        .put("s", message.senderId)
        .put("n", message.senderName)
        .put("t", message.text)
        .put("ts", message.timestampMillis)
        .put("o", message.outgoing)
        .apply {
            message.senderBadge?.let { put("b", it) }
            message.replyToId?.let { put("rid", it) }
            message.replyToName?.let { put("rn", it) }
            message.replyToText?.let { put("rt", it) }
        }

    /** First link on a phone: copy the local chat history into the mesh (idempotent by message id). */
    private suspend fun uploadHistory() {
        val eng = engine ?: return
        val me = eng.currentUserId
        eng.conversations.value.take(40).forEach { c ->
            val msgs = eng.recentMessages(c.id, if (c.id == ChatEngine.MAGIN_CONVERSATION_ID) 300 else 150)
            if (c.id == ChatEngine.MAGIN_CONVERSATION_ID) {
                msgs.forEach { GunMesh.cmd("maginPut", JSONObject().put("m", maginJson(it))); delay(12) }
            } else {
                val room = meshRoom(c, me) ?: return@forEach
                msgs.forEach { msg ->
                    val via = if (msg.senderId == ChatEngine.MAGIN_ID) "magin" else null
                    sendToMesh(room, c, msg, via)
                    delay(12)
                }
            }
        }
    }

    // ------------------------------------------------------------------ account graph pushes

    private fun pushProfile() {
        if (!authed || !restored) return
        val c = app ?: return
        val eng = engine ?: return
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return
        val abs = cloudAbs?.takeIf { it.isNotBlank() } ?: eng.currentUserId.takeIf { it.isNotBlank() } ?: return
        if (eng.currentUserId == abs) cloudAbs = abs
        val name = eng.currentUserName.takeIf { it.isNotBlank() && it != "Shadow_01" }
            ?: _restoredName.value ?: user.displayName.orEmpty()
        val profile = JSONObject()
            .put("abs_id", abs)
            .put("username", name)
            .put("avatar_url", user.photoUrl?.toString().orEmpty())
            .put("aura_points", AuraLedger.lifetime(c, abs))
            .put("xp", XpLedger.xp.value)
            .put("badge", eng.badge().orEmpty())
        GunMesh.cmd("profilePut", JSONObject().put("profile", profile).put("acct", AccountHash.of(user.uid)))
        _lastSync.value = System.currentTimeMillis()
    }

    private fun pushMemory() {
        if (!authed || !restored) return
        GunMesh.cmd("privPut", JSONObject().put("key", "magin_memory").put("value", MaginMemoryCore.exportJson()))
    }

    private fun pushConversations() {
        if (!authed || !restored) return
        val eng = engine ?: return
        val arr = JSONArray()
        eng.conversations.value.filter { it.id != ChatEngine.MAGIN_CONVERSATION_ID }.take(80).forEach { c ->
            arr.put(JSONObject().put("id", c.id).put("kind", c.kind.name).put("target", c.targetId).put("title", c.title))
        }
        GunMesh.cmd("privPut", JSONObject().put("key", "conversations").put("value", arr))
    }

    // ------------------------------------------------------------------ vault

    private fun syncVault(items: List<VaultItem>) {
        if (!authed || !restored) return
        val ids = items.map { it.id }.toSet()
        items.forEach { item ->
            if (item.id in remoteVault || item.id in pushedVault) return@forEach
            if (item.id in vaultTombstones) return@forEach
            pushedVault.add(item.id)
            GunMesh.cmd("vaultPut", JSONObject().put("id", item.id).put("item", item.toJson()))
        }
        (remoteVault + pushedVault).filter { it !in ids }.forEach { gone ->
            remoteVault.remove(gone)
            pushedVault.remove(gone)
            vaultTombstones.add(gone)
            GunMesh.cmd("vaultDel", JSONObject().put("id", gone))
        }
    }

    private fun onRemoteVault(id: String, item: JSONObject?) {
        val c = app ?: return
        if (id.isBlank() || item == null || id in vaultTombstones) return
        remoteVault.add(id)
        VaultItem.fromJson(item)?.let { VaultStore.mergeRemote(c, it) }
    }

    private fun onRemoteVaultDelete(id: String) {
        val c = app ?: return
        if (id.isBlank()) return
        vaultTombstones.add(id)
        remoteVault.remove(id)
        pushedVault.remove(id)
        VaultStore.removeRemote(c, id)
    }

    // ------------------------------------------------------------------ Discover XP bars

    /** account uid → (xp, aura) for Discover Users. */
    suspend fun levels(accountUids: List<String>): Map<String, Pair<Int, Int>> {
        if (!GunMesh.running.value || accountUids.isEmpty()) return emptyMap()
        val byHash = accountUids.distinct().take(200).associateBy { AccountHash.of(it) }
        val req = reqSeq.getAndIncrement()
        val d = CompletableDeferred<JSONObject>()
        levelReqs[req] = d
        GunMesh.cmd("levels", JSONObject().put("req", req).put("hashes", JSONArray(byHash.keys.toList())))
        val res = withTimeoutOrNull(5_000) { d.await() }
        levelReqs.remove(req)
        if (res == null) return emptyMap()
        val out = HashMap<String, Pair<Int, Int>>()
        res.keys().forEach { h ->
            val uid = byHash[h] ?: return@forEach
            val v = res.optJSONObject(h) ?: return@forEach
            out[uid] = v.optInt("xp") to v.optInt("aura")
        }
        return out
    }
}
