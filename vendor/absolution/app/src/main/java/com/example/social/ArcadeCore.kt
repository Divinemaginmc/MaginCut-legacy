package com.example.social

import android.content.Context
import com.example.ai.magin.MaginMsg
import com.example.ai.magin.MaginPersona
import com.example.ai.magin.MaginTier
import com.example.ai.magin.MaginX
import com.example.chat.ChatEngine
import com.example.ui.chat.AuraLedger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

// =====================================================================================  catalog

data class ArcadeGame(
    val id: String,
    val title: String,
    val emoji: String,
    val minPlayers: Int,
    val maxPlayers: Int,
    val blurb: String,
    /** Can be played on one phone by two people (split screen / alternating turns). */
    val passAndPlay: Boolean
)

object ArcadeGames {
    val ALL = listOf(
        ArcadeGame("reflex", "Void Reflex Duel", "👁️", 2, 8, "Wait for the Void Eye… fastest tap wins. Best of 3.", false),
        ArcadeGame("ttt", "Neon Tic-Tac-Toe", "❌", 2, 2, "Glowing pink X vs cyan O. Real-time turns.", true),
        ArcadeGame("trivia", "Room Speed Trivia", "🧠", 2, 8, "MAGIN-X asks, first correct answer scores. 5 rounds.", false),
        ArcadeGame("hockey", "Neon Cyber Air Hockey", "🏒", 2, 2, "Split-screen paddles, neon trails. First to 5.", true),
        ArcadeGame("arena", "Thrum Arena Survival", "🌀", 2, 8, "Dodge Sonic Booms + Rattles arrows. Last one standing.", false),
        ArcadeGame("flappy", "Flappy Race", "🐉", 2, 6, "Tap to fly through obsidian towers. Furthest wins.", false),
        ArcadeGame("beam", "Beam Clash Tug-of-War", "⚡", 2, 2, "Rapid-tap Void Purple vs Thrum Cyan.", true)
    )

    fun byId(id: String?): ArcadeGame? = ALL.firstOrNull { it.id == id }
}

// =====================================================================================  transport

/**
 * One relay for every live side-channel message (arcade + lounge): published on the chat's MQTT
 * side topic AND on a Supabase Realtime Broadcast channel; received from both and de-duplicated.
 */
object ArcadeNet {
    data class Msg(val conversationId: String, val channel: String, val data: JSONObject, val retained: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val seen = object : LinkedHashMap<String, Boolean>(512, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 3000
    }
    private val keyToConv = ConcurrentHashMap<String, String>()
    private val openCount = ConcurrentHashMap<String, Int>()
    private val _inbox = MutableSharedFlow<Msg>(extraBufferCapacity = 512)
    val inbox: SharedFlow<Msg> = _inbox.asSharedFlow()
    @Volatile private var attached = false
    @Volatile private var app: Context? = null

    fun attach(context: Context) {
        if (attached) return
        attached = true
        app = context.applicationContext
        val engine = ChatEngine.get(context)
        scope.launch {
            engine.sideSignals.collect { s ->
                val o = runCatching { JSONObject(s.json) }.getOrNull() ?: return@collect
                deliver(s.conversationId, s.channel, o, s.retained)
            }
        }
        scope.launch {
            RealtimeRelay.incoming.collect { m ->
                val conv = keyToConv[m.channelKey] ?: return@collect
                deliver(conv, m.event, m.payload, false)
            }
        }
    }

    private fun deliver(conv: String, channel: String, o: JSONObject, retained: Boolean) {
        val mid = o.optString("mid")
        val me = app?.let { Identity.chatId(it) }.orEmpty()
        if (!retained && me.isNotBlank() && o.optString("from") == me) return // my own echo
        if (mid.isNotBlank()) {
            synchronized(seen) {
                if (seen.containsKey(mid) && !retained) return
                seen[mid] = true
            }
        }
        _inbox.tryEmit(Msg(conv, channel, o, retained))
    }

    /** A chat thread with live features is on screen: join its Realtime channel. */
    fun open(context: Context, conversationId: String) {
        attach(context)
        val topic = ChatEngine.get(context).sharedTopic(conversationId) ?: return
        val key = RealtimeRelay.keyFor(topic)
        keyToConv[key] = conversationId
        openCount.merge(conversationId, 1, Int::plus)
        RealtimeRelay.join(key)
    }

    fun close(context: Context, conversationId: String) {
        val topic = ChatEngine.get(context).sharedTopic(conversationId) ?: return
        val left = openCount.computeIfPresent(conversationId) { _, n -> if (n <= 1) null else n - 1 }
        RealtimeRelay.leave(RealtimeRelay.keyFor(topic))
        if (left == null) Unit
    }

    fun send(context: Context, conversationId: String, channel: String, data: JSONObject, retain: Boolean = false, reliable: Boolean = false) {
        val engine = ChatEngine.get(context)
        val mid = UUID.randomUUID().toString().take(12)
        data.put("mid", mid).put("from", engine.currentUserId).put("at", System.currentTimeMillis())
        synchronized(seen) { seen[mid] = true }
        val json = data.toString()
        engine.publishSide(conversationId, channel, json, retain = retain, qos = if (reliable || retain) 1 else 0)
        engine.sharedTopic(conversationId)?.let { RealtimeRelay.broadcast(RealtimeRelay.keyFor(it), channel, JSONObject(json)) }
    }
}

// =====================================================================================  hub

/**
 * Live lobbies, match launches and the automatic Aura payout.
 *
 * The lobby creator is the HOST (referee): it owns the roster, starts the match with a shared
 * seed, runs authoritative physics for the 1v1 action games and announces the result. Every phone
 * in the room applies the same `res` message to its per-chat Aura board (deduped per match), so
 * the 👑 leaderboard converges for everyone.
 */
object ArcadeHub {
    enum class Mode { LIVE, BOT, LOCAL }

    data class Player(val id: String, val name: String)

    data class Lobby(
        val matchId: String,
        val conversationId: String,
        val gameId: String,
        val stake: Int,
        val hostId: String,
        val hostName: String,
        val players: List<Player>,
        val state: String = "open", // open | live | done
        val winnerName: String? = null,
        val payout: Int = 0,
        val createdAt: Long = System.currentTimeMillis()
    ) {
        val game: ArcadeGame? get() = ArcadeGames.byId(gameId)
    }

    data class Launch(
        val conversationId: String,
        val matchId: String,
        val gameId: String,
        val mode: Mode,
        val players: List<Player>,
        val hostId: String,
        val meId: String,
        val meName: String,
        val seed: Long,
        val stake: Int,
        val startDelayMs: Long
    ) {
        val isHost: Boolean get() = meId == hostId
    }

    data class Victory(
        val conversationId: String,
        val matchId: String,
        val gameId: String,
        val winnerId: String,
        val winnerName: String,
        val payout: Int,
        val iWon: Boolean,
        val iPlayed: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var app: Context? = null
    @Volatile private var started = false

    private val _lobbies = MutableStateFlow<Map<String, Lobby>>(emptyMap())
    val lobbies: StateFlow<Map<String, Lobby>> = _lobbies.asStateFlow()

    private val _launch = MutableStateFlow<Launch?>(null)
    val launch: StateFlow<Launch?> = _launch.asStateFlow()

    private val _gameInbox = MutableSharedFlow<JSONObject>(extraBufferCapacity = 512)
    /** In-game traffic for the running match (already filtered to its matchId). */
    val gameInbox: SharedFlow<JSONObject> = _gameInbox.asSharedFlow()

    private val _victories = MutableSharedFlow<Victory>(extraBufferCapacity = 8)
    val victories: SharedFlow<Victory> = _victories.asSharedFlow()

    private val applied = ConcurrentHashMap.newKeySet<String>()

    data class XpBurst(val conversationId: String, val userId: String, val userName: String, val amount: Int, val mine: Boolean, val why: String)
    private val _xpBursts = MutableSharedFlow<XpBurst>(extraBufferCapacity = 8)
    /** Someone in the chat earned XP from a chat game (trivia…) — UI fires the XP-orb burst. */
    val xpBursts: SharedFlow<XpBurst> = _xpBursts.asSharedFlow()

    /** Awards chat-game XP to [userId] on every phone (the winner's phone credits its own ledger). */
    fun awardXp(context: Context, conversationId: String, userId: String, userName: String, amount: Int, why: String) {
        start(context)
        val key = "xp_" + UUID.randomUUID().toString().take(10)
        val o = JSONObject().put("t", "xp").put("m", key).put("u", userId).put("n", userName).put("x", amount).put("why", why)
        ArcadeNet.send(context, conversationId, "arcade", JSONObject(o.toString()), reliable = true)
        applyXp(conversationId, o)
    }

    private fun applyXp(conv: String, o: JSONObject) {
        val c = ctx() ?: return
        val key = o.optString("m").ifBlank { return }
        if (!applied.add(key)) return
        val u = o.optString("u")
        val amount = o.optInt("x").coerceIn(0, 500)
        val mine = u == Identity.chatId(c)
        if (mine && amount > 0) XpLedger.add(amount, o.optString("why", "chat_game"))
        _xpBursts.tryEmit(XpBurst(conv, u, o.optString("n", "Player"), amount, mine, o.optString("why")))
    }

    /**
     * Result of a chat game refereed outside the WebView (roast battle): same `res` path as the
     * arcade, so the 👑 board, Aura, XP and victory FX converge on every phone.
     */
    fun publishResult(context: Context, conversationId: String, gameId: String, winnerId: String, winnerName: String, payout: Int, players: List<Player>, detail: String) {
        start(context)
        val matchId = gameId.take(6) + "_" + UUID.randomUUID().toString().replace("-", "").take(10)
        val res = JSONObject()
            .put("t", "res").put("m", matchId).put("g", gameId)
            .put("w", winnerId).put("wn", winnerName).put("pay", payout).put("s", 0)
            .put("r", JSONArray(listOf(winnerId) + players.map { it.id }.filter { it != winnerId }))
            .put("detail", detail.take(140))
            .put("p", JSONArray().apply { players.forEach { put(JSONObject().put("u", it.id).put("n", it.name)) } })
        ArcadeNet.send(context, conversationId, "arcade", JSONObject(res.toString()), reliable = true)
        scope.launch {
            delay(1_500)
            ArcadeNet.send(context, conversationId, "arcade", JSONObject(res.toString()), reliable = true)
        }
        applyResult(conversationId, res)
    }

    fun titleFor(gameId: String?): String = when (gameId) {
        "roastbattle" -> "Roast Battle"
        else -> ArcadeGames.byId(gameId)?.title ?: "Arcade"
    }

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        ArcadeNet.attach(context)
        scope.launch {
            ArcadeNet.inbox.collect { m -> if (m.channel == "arcade") runCatching { handle(m.conversationId, m.data) } }
        }
    }

    private fun ctx(): Context? = app
    private fun me(): Player? {
        val c = ctx() ?: return null
        val id = Identity.chatId(c)
        if (id.isBlank()) return null
        return Player(id, Identity.displayName(c))
    }

    // ------------------------------------------------------------------ lobby lifecycle

    /** Posts a joinable ⚔️ GAME LOBBY card into the chat and registers me as host + first player. */
    fun createLobby(context: Context, conversationId: String, gameId: String, stake: Int): String? {
        start(context)
        val game = ArcadeGames.byId(gameId) ?: return null
        val host = me() ?: return null
        val matchId = UUID.randomUUID().toString().replace("-", "").take(14)
        val lobby = Lobby(matchId, conversationId, gameId, stake.coerceIn(0, 1000), host.id, host.name, listOf(host))
        _lobbies.update { it + (matchId to lobby) }
        val card = JSONObject()
            .put("m", matchId).put("g", game.id).put("s", lobby.stake)
            .put("h", host.id).put("hn", host.name)
            .put("min", game.minPlayers).put("max", game.maxPlayers)
        ChatEngine.get(context).send(conversationId, SocialTokens.encode("lobby", card))
        broadcastRoster(lobby)
        return matchId
    }

    /** A lobby card scrolled into view: make sure we know its live roster. */
    fun ensureKnown(context: Context, conversationId: String, card: JSONObject) {
        start(context)
        val matchId = card.optString("m").ifBlank { return }
        if (_lobbies.value.containsKey(matchId)) return
        val hostId = card.optString("h")
        val lobby = Lobby(
            matchId, conversationId, card.optString("g"), card.optInt("s"),
            hostId, card.optString("hn", "Host"), listOf(Player(hostId, card.optString("hn", "Host")))
        )
        _lobbies.update { if (it.containsKey(matchId)) it else it + (matchId to lobby) }
        ArcadeNet.send(context, conversationId, "arcade", JSONObject().put("t", "hello").put("m", matchId))
    }

    fun join(context: Context, matchId: String) {
        val lobby = _lobbies.value[matchId] ?: return
        val p = me() ?: return
        if (lobby.players.any { it.id == p.id }) return
        if (lobby.hostId == p.id) return
        // Optimistic: show me in the roster right away; the host's roster confirms.
        _lobbies.update { it + (matchId to lobby.copy(players = lobby.players + p)) }
        ArcadeNet.send(context, lobby.conversationId, "arcade", JSONObject().put("t", "join").put("m", matchId).put("u", p.id).put("n", p.name), reliable = true)
    }

    fun leave(context: Context, matchId: String) {
        val lobby = _lobbies.value[matchId] ?: return
        val p = me() ?: return
        _lobbies.update { it + (matchId to lobby.copy(players = lobby.players.filterNot { pl -> pl.id == p.id })) }
        ArcadeNet.send(context, lobby.conversationId, "arcade", JSONObject().put("t", "leave").put("m", matchId).put("u", p.id), reliable = true)
    }

    /** Host only: lock the roster and start everyone's game with one shared seed. */
    fun startMatch(context: Context, matchId: String) {
        val lobby = _lobbies.value[matchId] ?: return
        val p = me() ?: return
        if (lobby.hostId != p.id || lobby.state != "open") return
        val game = lobby.game ?: return
        if (lobby.players.size < game.minPlayers) return
        val seed = (System.nanoTime() xor matchId.hashCode().toLong()) and 0x7FFFFFFF
        val live = lobby.copy(state = "live")
        _lobbies.update { it + (matchId to live) }
        val players = JSONArray().apply { live.players.forEach { put(JSONObject().put("u", it.id).put("n", it.name)) } }
        ArcadeNet.send(context, lobby.conversationId, "arcade", JSONObject().put("t", "start").put("m", matchId).put("seed", seed).put("p", players).put("g", lobby.gameId).put("s", lobby.stake), reliable = true)
        broadcastRoster(live)
        _launch.value = Launch(lobby.conversationId, matchId, lobby.gameId, Mode.LIVE, live.players, lobby.hostId, p.id, p.name, seed, lobby.stake, 3_400L)
    }

    /** Solo vs MAGIN-X bot or pass-and-play on one phone (no network, no Aura — XP only). */
    fun launchOffline(context: Context, conversationId: String, gameId: String, mode: Mode) {
        start(context)
        val p = me() ?: Player("me", Identity.displayName(context))
        val game = ArcadeGames.byId(gameId) ?: return
        val others = when (mode) {
            Mode.LOCAL -> listOf(Player("p2", "Player 2"))
            else -> (1 until (if (game.maxPlayers >= 4) 4 else 2)).map { Player("bot$it", if (it == 1) "MAGIN-X Bot" else "Bot-$it") }
        }
        _launch.value = Launch(
            conversationId, "off_" + UUID.randomUUID().toString().take(8), gameId, mode,
            listOf(p) + others, p.id, p.id, p.name, (System.nanoTime() and 0x7FFFFFFF), 0, 2_600L
        )
    }

    fun closeGame() { _launch.value = null }

    fun gameSend(context: Context, launch: Launch, payload: JSONObject) {
        if (launch.mode != Mode.LIVE) return
        ArcadeNet.send(context, launch.conversationId, "arcade", JSONObject().put("t", "g").put("m", launch.matchId).put("d", payload))
    }

    /**
     * The game decided a winner (host for live matches, or the local device for offline modes).
     * [ranking] = player ids best → worst.
     */
    fun reportResult(context: Context, launch: Launch, winnerId: String, ranking: List<String>, detail: String) {
        if (launch.mode != Mode.LIVE) {
            val iWon = winnerId == launch.meId
            XpLedger.add(if (iWon) 40 else 10, "arcade_offline")
            val wn = launch.players.firstOrNull { it.id == winnerId }?.name ?: "?"
            _victories.tryEmit(Victory(launch.conversationId, launch.matchId, launch.gameId, winnerId, wn, 0, iWon, true))
            return
        }
        if (!launch.isHost) return
        val lobby = _lobbies.value[launch.matchId]
        val players = lobby?.players ?: launch.players
        val bonus = 100 + (launch.seed % 151).toInt()
        val payout = bonus + launch.stake * (players.size - 1).coerceAtLeast(0)
        val winnerName = players.firstOrNull { it.id == winnerId }?.name ?: "Player"
        val res = JSONObject()
            .put("t", "res").put("m", launch.matchId).put("g", launch.gameId)
            .put("w", winnerId).put("wn", winnerName).put("pay", payout).put("s", launch.stake)
            .put("r", JSONArray(ranking)).put("detail", detail.take(140))
            .put("p", JSONArray().apply { players.forEach { put(JSONObject().put("u", it.id).put("n", it.name)) } })
        // Send it a few times (QoS 1 + Realtime + a retry) — a result must never get lost.
        ArcadeNet.send(context, launch.conversationId, "arcade", JSONObject(res.toString()), reliable = true)
        scope.launch {
            delay(1_500)
            ArcadeNet.send(context, launch.conversationId, "arcade", JSONObject(res.toString()), reliable = true)
        }
        applyResult(launch.conversationId, res)
        crownInChat(context, launch.conversationId, launch.gameId, winnerName, players.filterNot { it.id == winnerId }.map { it.name }, payout, detail)
    }

    // ------------------------------------------------------------------ incoming

    private fun handle(conv: String, o: JSONObject) {
        val c = ctx() ?: return
        val matchId = o.optString("m").ifBlank { return }
        val myId = Identity.chatId(c)
        when (o.optString("t")) {
            "hello" -> {
                val lobby = _lobbies.value[matchId] ?: return
                if (lobby.hostId == myId) broadcastRoster(lobby)
            }
            "join" -> {
                val lobby = _lobbies.value[matchId] ?: return
                if (lobby.hostId != myId || lobby.state != "open") return
                val u = o.optString("u").ifBlank { return }
                if (lobby.players.any { it.id == u }) { broadcastRoster(lobby); return }
                if (lobby.players.size >= (lobby.game?.maxPlayers ?: 8)) { broadcastRoster(lobby); return }
                val next = lobby.copy(players = lobby.players + Player(u, o.optString("n", "Player").take(24)))
                _lobbies.update { it + (matchId to next) }
                broadcastRoster(next)
            }
            "leave" -> {
                val lobby = _lobbies.value[matchId] ?: return
                if (lobby.hostId != myId || lobby.state != "open") return
                val next = lobby.copy(players = lobby.players.filterNot { it.id == o.optString("u") })
                _lobbies.update { it + (matchId to next) }
                broadcastRoster(next)
            }
            "roster" -> {
                val players = parsePlayers(o.optJSONArray("p"))
                val prev = _lobbies.value[matchId]
                val lobby = Lobby(
                    matchId, conv, o.optString("g", prev?.gameId ?: "reflex"), o.optInt("s", prev?.stake ?: 0),
                    o.optString("h", prev?.hostId ?: ""), o.optString("hn", prev?.hostName ?: "Host"),
                    players, o.optString("st", "open"),
                    o.optString("wn").ifBlank { null } ?: prev?.winnerName, o.optInt("pay", prev?.payout ?: 0),
                    prev?.createdAt ?: System.currentTimeMillis()
                )
                // Never let a stale roster resurrect a finished match.
                if (prev?.state == "done" && lobby.state != "done") return
                _lobbies.update { it + (matchId to lobby) }
            }
            "start" -> {
                val players = parsePlayers(o.optJSONArray("p"))
                val prev = _lobbies.value[matchId]
                val hostId = o.optString("from")
                val lobby = (prev ?: Lobby(matchId, conv, o.optString("g"), o.optInt("s"), hostId, "Host", players))
                    .copy(players = players, state = "live")
                _lobbies.update { it + (matchId to lobby) }
                val mine = players.firstOrNull { it.id == myId } ?: return
                if (_launch.value?.matchId == matchId) return
                _launch.value = Launch(
                    conv, matchId, o.optString("g", lobby.gameId), Mode.LIVE, players, lobby.hostId.ifBlank { hostId },
                    mine.id, mine.name, o.optLong("seed"), o.optInt("s", lobby.stake), 3_000L
                )
            }
            "g" -> {
                if (_launch.value?.matchId != matchId) return
                val d = o.optJSONObject("d") ?: return
                d.put("_from", o.optString("from"))
                _gameInbox.tryEmit(d)
            }
            "res" -> applyResult(conv, o)
            "xp" -> applyXp(conv, o)
        }
    }

    private fun parsePlayers(a: JSONArray?): List<Player> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { Player(it.optString("u"), it.optString("n", "Player")) }?.takeIf { it.id.isNotBlank() }
        }
    }

    private fun broadcastRoster(lobby: Lobby) {
        val c = ctx() ?: return
        val o = JSONObject()
            .put("t", "roster").put("m", lobby.matchId).put("g", lobby.gameId).put("s", lobby.stake)
            .put("h", lobby.hostId).put("hn", lobby.hostName).put("st", lobby.state)
            .put("p", JSONArray().apply { lobby.players.forEach { put(JSONObject().put("u", it.id).put("n", it.name)) } })
        lobby.winnerName?.let { o.put("wn", it) }
        if (lobby.payout > 0) o.put("pay", lobby.payout)
        ArcadeNet.send(c, lobby.conversationId, "arcade", o, reliable = true)
    }

    /** Same result on every phone → same leaderboard. Idempotent per match. */
    private fun applyResult(conv: String, res: JSONObject) {
        val c = ctx() ?: return
        val matchId = res.optString("m").ifBlank { return }
        if (!applied.add(matchId)) return
        val winner = res.optString("w")
        val winnerName = res.optString("wn", "Player")
        val payout = res.optInt("pay")
        val stake = res.optInt("s")
        val players = parsePlayers(res.optJSONArray("p"))
        val myId = Identity.chatId(c)
        if (winner.isNotBlank() && payout > 0) {
            AuraLedger.add(c, conv, winner, winnerName, payout, "arcade_${matchId}_w")
        }
        if (stake > 0) players.filter { it.id != winner }.forEach { p ->
            AuraLedger.add(c, conv, p.id, p.name, -stake, "arcade_${matchId}_l_${p.id}")
        }
        val iPlayed = players.any { it.id == myId }
        val iWon = winner == myId
        if (iWon) {
            XpLedger.add(120, "arcade_win")
        } else if (iPlayed) XpLedger.add(30, "arcade_play")
        _lobbies.value[matchId]?.let { l ->
            val done = l.copy(state = "done", winnerName = winnerName, payout = payout)
            _lobbies.update { it + (matchId to done) }
            if (l.hostId == myId) broadcastRoster(done)
        }
        _victories.tryEmit(Victory(conv, matchId, res.optString("g"), winner, winnerName, payout, iWon, iPlayed))
    }

    // ------------------------------------------------------------------ MAGIN-X crown

    private val crownLines = listOf(
        "👑 %W just took the crown in %G (+%P Aura). %L, that was less a match and more a tutorial.",
        "👑 %W wins %G. +%P Aura. %L, I've seen loading screens with better reflexes.",
        "👑 Bow down: %W owns %G (+%P Aura). %L, uninstall your thumbs.",
        "👑 %W cleared %G like a speedrun. +%P Aura. %L played like the lag was personal.",
        "👑 Certified: %W is the %G champion (+%P Aura). %L, Thrum heard your gameplay and left."
    )

    private fun crownInChat(context: Context, conv: String, gameId: String, winner: String, losers: List<String>, payout: Int, detail: String) {
        val game = ArcadeGames.byId(gameId)?.title ?: "the Arcade"
        val runnerUp = losers.firstOrNull() ?: "everyone else"
        val template = crownLines.random()
            .replace("%W", winner).replace("%G", game).replace("%P", payout.toString()).replace("%L", runnerUp)
        scope.launch {
            val ai = withTimeoutOrNull(6_500) {
                runCatching {
                    MaginX.askFast(
                        listOf(
                            MaginMsg("system", MaginPersona.SYSTEM_PROMPT + "\nWrite ONE line (max 30 words). No action tags, no hashtags."),
                            MaginMsg("user", "Arcade result: $winner won $game ($detail) and takes +$payout Aura. Runner-up: $runnerUp. Crown the winner and playfully roast the runner-up.")
                        ),
                        maxTokens = 90, temperature = 0.9, timeoutMs = 6_000L, tier = MaginTier.FAST, background = true
                    )
                }.getOrNull()
            }
            val clean = ai?.replace(Regex("\\[ACTION:[^\\]]*\\]"), "")?.replace(Regex("\\s+"), " ")?.trim()?.take(260)
            val line = if (clean.isNullOrBlank() || clean.length < 12) template else "👑 " + clean.removePrefix("👑").trim() + "  (+$payout Aura)"
            ChatEngine.get(context).sendAsMagin(conv, line)
        }
    }
}
