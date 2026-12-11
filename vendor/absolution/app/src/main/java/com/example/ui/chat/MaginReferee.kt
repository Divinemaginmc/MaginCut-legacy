package com.example.ui.chat

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.ai.magin.MaginMsg
import com.example.ai.magin.MaginX
import com.example.chat.ChatEngine
import com.example.chat.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** Everything the live referee / vibe engine can call out. */
enum class RefereeEvent {
    ROAST_WIN, ARGUMENT, SKELETON_FIX, TOPIC_SHIFT, COOL_VIBE, CAP_DETECTED, HYPE_LAUGH, RESPECT, EMOTIONAL_SUPPORT, NONE;

    companion object {
        fun parse(raw: String?): RefereeEvent? = entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class ChatMood(val label: String, val emoji: String) {
    CHILL("Chill", "😎"), HYPED("Hyped", "🔥"), SUS("Sus", "🧢"), MENACE("Menace", "💀");

    companion object {
        fun parse(raw: String?): ChatMood? {
            val r = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { r.contains(it.name) || r.contains(it.emoji) }
        }
    }
}

data class RefereeVerdict(
    val id: String,
    val event: RefereeEvent,
    val targetMessageId: String,
    val badgeText: String,
    val aiComment: String,
    val helpUser: String,
    val mood: ChatMood?,
    val react: String?,
    val senderId: String?,
    val at: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("vid", id)
        put("event", event.name)
        put("targetMessageId", targetMessageId)
        put("badgeText", badgeText)
        put("aiComment", aiComment)
        put("helpUser", helpUser)
        mood?.let { put("mood", it.name) }
        react?.let { put("react", it) }
        senderId?.let { put("senderId", it) }
    }

    companion object {
        /** Strict parse: anything that isn't a valid verdict for a known message is ignored. */
        fun fromJson(o: JSONObject?, validIds: Map<String, String?>, id: String? = null): RefereeVerdict? {
            if (o == null) return null
            val event = RefereeEvent.parse(o.optString("event")) ?: return null
            val target = o.optString("targetMessageId").trim()
            val resolvedTarget = if (target in validIds) target else (validIds.keys.lastOrNull() ?: return null)
            fun clean(key: String, max: Int) = o.optString(key).trim().takeIf { it != "null" }.orEmpty().take(max)
            val react = clean("react", 8).takeIf { it.isNotBlank() && it.codePointCount(0, it.length) <= 3 && !it.any { c -> c.isLetterOrDigit() } }
            return RefereeVerdict(
                id = id ?: o.optString("vid").ifBlank { UUID.randomUUID().toString().take(10) },
                event = event,
                targetMessageId = resolvedTarget,
                badgeText = clean("badgeText", 28),
                aiComment = clean("aiComment", 160),
                helpUser = clean("helpUser", 200),
                mood = ChatMood.parse(o.optString("mood")),
                react = react,
                senderId = o.optString("senderId").takeIf { it.isNotBlank() } ?: validIds[resolvedTarget],
                at = System.currentTimeMillis()
            )
        }
    }
}

/** Temporary decoration on a message (fades after a few minutes). */
data class RefereeBadge(val text: String, val event: RefereeEvent, val expiresAt: Long)
data class ArrowNote(val text: String, val expiresAt: Long)
data class VibeTag(val emoji: String, val expiresAt: Long)
data class RefereeBanner(val id: String, val text: String, val event: RefereeEvent, val at: Long)

object RefereePrefs {
    private const val PREFS = "absolution_chat_fx"
    fun enabled(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("magin_referee", true)
    fun setEnabled(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("magin_referee", on).apply()
}

/**
 * Live AI referee for one open thread.
 *
 *  - One phone per room is elected referee (lowest chat id among members whose referee is ON and
 *    who sent a heartbeat in the last 45 s). Only that phone calls the AI.
 *  - INSTANT layer: [MaginInstinct] reads every new message on-device the moment it lands
 *    (0 ms, deterministic, so all phones agree) and plays the FX immediately.
 *  - CLOUD layer: 350 ms after the latest message the elected phone races a FAST-tier verdict
 *    (≈ sub-second); it upgrades the wording or catches what the reflexes missed. 5 s cooldown.
 *  - The cloud verdict (tiny JSON) is broadcast on `<topic>/magin`, so every phone plays the same FX.
 */
@Stable
class MaginRefereeController internal constructor(
    private val context: Context,
    private val engine: ChatEngine,
    val conversationId: String,
    private val scope: CoroutineScope
) {
    var enabled by mutableStateOf(RefereePrefs.enabled(context))
        private set
    var mood by mutableStateOf<ChatMood?>(null)
        private set
    var wardenAwakeUntil by mutableStateOf(0L)
        private set
    var thinking by mutableStateOf(false)
        private set
    var isElected by mutableStateOf(false)
        private set
    var banner by mutableStateOf<RefereeBanner?>(null)
        private set

    val badges = mutableStateMapOf<String, RefereeBadge>()
    val arrowNotes = mutableStateMapOf<String, ArrowNote>()
    val topicDividers = mutableStateMapOf<String, Long>()
    val vibeTags = mutableStateMapOf<String, VibeTag>()

    /** Latest verdict to animate (overlay watches [fxNonce]). */
    var lastFx by mutableStateOf<RefereeVerdict?>(null)
        private set
    var fxNonce by mutableStateOf(0)
        private set

    private val heartbeats = HashMap<String, Long>()
    private val seenVerdicts = LinkedHashSet<String>()
    private var lastTriggerAt = 0L
    private var lastReactAt = 0L
    private var newSinceTrigger = 0
    private var knownIds = HashSet<String>()
    private var primed = false
    private var debounceJob: Job? = null
    private var latest: List<ChatMessage> = emptyList()
    /** targetMessageId → event already shown by the instant layer (cloud only re-plays if different). */
    private val instantEvents = HashMap<String, RefereeEvent>()
    private var lastFxAt = 0L

    /** 🛰️ Rolling 10-message vibe scanner: the ONLY thing that decides when the chat gets FX. */
    val scanner = VibeScanner()
    /** Latest GTA beat (peak and/or star-tier set-piece) to stage; the director watches [beatNonce]. */
    var lastBeat by mutableStateOf<VibeScanner.Beat?>(null)
        private set
    var beatNonce by mutableStateOf(0)
        private set
    private var lastCloudAt = 0L

    fun toggle() {
        enabled = !enabled
        RefereePrefs.setEnabled(context, enabled)
        if (enabled) sendHeartbeat()
        recomputeElection()
    }

    internal suspend fun run() = coroutineScope {
        launch {
            engine.maginSignals.collect { sig ->
                if (sig.conversationId == conversationId) handleSignal(sig.json)
            }
        }
        launch {
            while (isActive) {
                if (enabled) sendHeartbeat()
                recomputeElection()
                sweepExpired()
                delay(15_000L)
                scanner.tick()
            }
        }
    }

    private fun sendHeartbeat() {
        val me = engine.currentUserId
        if (me.isBlank()) return
        heartbeats[me] = System.currentTimeMillis()
        engine.publishMaginSignal(conversationId, JSONObject().put("t", "hb").put("id", me).put("on", true).toString())
    }

    private fun recomputeElection() {
        // The MAGIN-X AI channel is local-only: this phone always directs its battles.
        if (conversationId == ChatEngine.MAGIN_CONVERSATION_ID) { isElected = enabled; return }
        val me = engine.currentUserId
        val now = System.currentTimeMillis()
        val live = heartbeats.filter { now - it.value < 45_000L }.keys.toMutableSet()
        if (enabled && me.isNotBlank()) live += me else live -= me
        isElected = enabled && me.isNotBlank() && live.minOrNull() == me
    }

    private fun handleSignal(raw: String) {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (o.optString("t")) {
            "hb" -> {
                val id = o.optString("id").trim()
                if (id.isNotBlank()) {
                    if (o.optBoolean("on", true)) heartbeats[id] = System.currentTimeMillis() else heartbeats.remove(id)
                    recomputeElection()
                }
            }
            // Old builds broadcast a verdict for every message ("fx"). Those per-message popups are
            // gone: every phone runs the same multi-message scanner, so legacy signals are ignored.
            "fx" -> Unit
        }
    }

    /** Feed every messages update of the thread. */
    fun onMessages(messages: List<ChatMessage>) {
        latest = messages
        if (!primed) {
            knownIds = messages.mapTo(HashSet()) { it.id }
            primed = true
            scanner.prime(messages) // opening a chat never replays old peaks
            return
        }
        val fresh = messages.filter { it.id !in knownIds }
        if (fresh.isEmpty()) return
        fresh.forEach { knownIds.add(it.id) }
        val humanMsgs = fresh.filter { it.senderId != ChatEngine.MAGIN_ID && !isImageMessage(it.text) && it.text.isNotBlank() }
        if (humanMsgs.isEmpty()) return
        newSinceTrigger += humanMsgs.size
        // Emotional contagion: MAGIN-X feels the room (weaker than messages aimed at it).
        humanMsgs.takeLast(3).forEach { runCatching { com.example.ai.magin.MaginEmotion.appraise(it.text, aboutMagin = false) } }
        if (!enabled) {
            scanner.prime(fresh)
            return
        }
        val rawBeat = runCatching { scanner.feed(messages) }.getOrNull()
        // 🔥 A savage roast flips the mood pill instantly (no need to wait for a full scanner beat).
        val lastSavage = humanMsgs.maxOf { RoastMeter.score(it.text) }
        if (lastSavage >= 0.45f) mood = ChatMood.MENACE
        val beat = rawBeat ?: return
        mood = when {
            lastSavage >= 0.45f || beat.reading.tension >= 0.45f -> ChatMood.MENACE
            beat.reading.humor >= 0.35f -> ChatMood.HYPED
            beat.reading.tension >= 0.25f -> ChatMood.SUS
            else -> ChatMood.CHILL
        }
        val peak = beat.peak
        if (peak == null && beat.tier == null) return
        lastBeat = beat
        beatNonce++
        // The peak's classic mob performance (only when no star set-piece is already playing).
        if (peak != null) {
            val ev = peakEvent(peak.kind)
            if (ev != null && beat.tier == null) {
                val target = messages.lastOrNull { it.id == peak.targetId }
                apply(
                    RefereeVerdict(
                        id = "P:${peak.kind}:${peak.targetId}",
                        event = ev,
                        targetMessageId = peak.targetId,
                        badgeText = "",
                        aiComment = "",
                        helpUser = "",
                        mood = mood,
                        react = null,
                        senderId = target?.senderId,
                        at = System.currentTimeMillis()
                    )
                )
            }
            peakFeel(peak.kind)
            // Aura ledger: the winner of a knockout / roast exchange / hype streak gets the credit.
            runCatching {
                val who = peak.winnerSender ?: target(messages, peak.targetId)?.senderId
                if (peak.auraDelta > 0 && who != null && who != ChatEngine.MAGIN_ID) {
                    val name = messages.lastOrNull { it.senderId == who }?.senderName.orEmpty()
                    AuraLedger.add(context, conversationId, who, name, peak.auraDelta, "${peak.targetId}:${peak.kind.name}")
                }
            }
            // 🧠 Cloud commentary, ONLY at a peak, windowed, long cooldown, elected phone only.
            if (isElected) {
                debounceJob?.cancel()
                debounceJob = scope.launch { delay(120L); trigger(peak) }
            }
        }
    }

    private fun target(messages: List<ChatMessage>, id: String) = messages.lastOrNull { it.id == id }

    private fun peakEvent(k: VibeScanner.PeakKind): RefereeEvent? = when (k) {
        VibeScanner.PeakKind.ROAST_EXCHANGE -> RefereeEvent.ROAST_WIN
        VibeScanner.PeakKind.HYPE_STREAK -> RefereeEvent.HYPE_LAUGH
        VibeScanner.PeakKind.TEAM_UP -> RefereeEvent.RESPECT
        VibeScanner.PeakKind.SUPPORT -> RefereeEvent.EMOTIONAL_SUPPORT
        VibeScanner.PeakKind.TOPIC_SHIFT -> RefereeEvent.TOPIC_SHIFT
        VibeScanner.PeakKind.BETRAYAL -> null
        VibeScanner.PeakKind.KNOCKOUT -> null
    }

    private fun peakFeel(k: VibeScanner.PeakKind) = runCatching {
        val E = com.example.ai.magin.MaginEmotion.Emotion.entries
        when (k) {
            VibeScanner.PeakKind.KNOCKOUT -> com.example.ai.magin.MaginEmotion.feel(E.first { it.name == "JOY" }, 0.08f, "Watched a roast knockout. WASTED.")
            VibeScanner.PeakKind.BETRAYAL -> com.example.ai.magin.MaginEmotion.feel(E.first { it.name == "SURPRISE" }, 0.08f, "Betrayal in the chat. Drama.")
            VibeScanner.PeakKind.ROAST_EXCHANGE -> com.example.ai.magin.MaginEmotion.feel(E.first { it.name == "ANTICIPATION" }, 0.06f, "A roast battle broke out. Popcorn mode.")
            VibeScanner.PeakKind.SUPPORT -> com.example.ai.magin.MaginEmotion.feel(E.first { it.name == "TRUST" }, 0.06f, "Someone needed support — soft side engaged.")
            VibeScanner.PeakKind.HYPE_STREAK -> com.example.ai.magin.MaginEmotion.feel(E.first { it.name == "JOY" }, 0.05f, "The room is on fire with laughs.")
            else -> Unit
        }
    }

    private fun trigger(peak: VibeScanner.Peak) {
        val now = System.currentTimeMillis()
        if (thinking || now - lastCloudAt < CLOUD_COOLDOWN_MS) return
        if (!MaginConnectivityBridge.online()) return
        lastCloudAt = now
        newSinceTrigger = 0
        // The AI reads exactly the scanner's rolling window: the last 10 messages.
        val window = latest.filter { it.text.isNotBlank() && !isImageMessage(it.text) }.takeLast(VibeScanner.WINDOW)
        if (window.size < 3) return
        thinking = true
        scope.launch {
            try {
                val obj = judge(window, peak) ?: return@launch
                val line = obj.optString("line").replace(Regex("\\s+"), " ").trim().take(110)
                if (line.length >= 6) {
                    val tone = when (peak.kind) {
                        VibeScanner.PeakKind.KNOCKOUT -> MaginCheer.Tone.GOLD
                        VibeScanner.PeakKind.ROAST_EXCHANGE, VibeScanner.PeakKind.BETRAYAL ->
                            if (scanner.stars() >= 3) MaginCheer.Tone.SCANNER else MaginCheer.Tone.ROAST
                        VibeScanner.PeakKind.TOPIC_SHIFT -> MaginCheer.Tone.DRY
                        else -> MaginCheer.Tone.CHEER
                    }
                    // The cloud line upgrades the instant one in the same toast slot.
                    MaginCheer.say(line, tone, force = true)
                }
                val emoji = obj.optString("react").trim().takeIf { it.isNotEmpty() && it != "null" && it.length <= 8 }
                if (emoji != null && System.currentTimeMillis() - lastReactAt > 60_000L && Math.random() < 0.5) {
                    lastReactAt = System.currentTimeMillis()
                    engine.reactAsMagin(conversationId, peak.targetId, emoji)
                }
                lastHeat = obj.optInt("heat", 0).coerceIn(0, 10)
                if (peak.kind == VibeScanner.PeakKind.KNOCKOUT) runCatching { maybeExcitedOpinion(line, peak.targetId) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.d("MaginReferee", "peak commentary failed: ${e.message}")
            } finally {
                thinking = false
            }
        }
    }

    private suspend fun judge(window: List<ChatMessage>, peak: VibeScanner.Peak): JSONObject? {
        val r = peak.reading
        val transcript = JSONObject()
            .put("peak", peak.kind.name)
            .put("stars", scanner.stars())
            .put("scores", JSONObject().put("momentum", r.momentum.toDouble()).put("tension", r.tension.toDouble()).put("humor", r.humor.toDouble()).put("loyalty", r.loyalty.toDouble()))
            .put("window", JSONArray().apply {
                window.forEach { m -> put(JSONObject().put("id", m.id).put("sender", m.senderName).put("text", m.text.take(200))) }
            })
            .toString()
        // 🧠 Aware of the room: the last messages + MAGIN-X's own feelings decide how savage it gets.
        val sensitive = window.takeLast(4).any { MaginInstinct.cues(it.text).sad } || peak.kind == VibeScanner.PeakKind.SUPPORT
        val feel = runCatching { com.example.ai.magin.MaginEmotion.roastBlock(sensitive) }.getOrDefault("")
        val messages = listOf(
            MaginMsg("system", REFEREE_PROMPT + "\n" + feel),
            MaginMsg("user", transcript)
        )
        val raw = MaginX.askFast(messages, maxTokens = 90, temperature = 0.8, timeoutMs = 3_000L) ?: return null
        return MaginX.extractJsonObject(raw)
    }

    /** 0–10 intensity of the last cloud verdict (drives MAGIN-X's rare excited one-liner). */
    @Volatile private var lastHeat = 0
    private var lastOpinionAt = 0L

    /**
     * On an extremely savage roast or a genuinely cool moment MAGIN-X *sometimes* can't help itself
     * and drops ONE short line. Rare, emotion-driven, long cooldown — the chat stays professional.
     */
    private fun maybeExcitedOpinion(rawLine: String, targetId: String) {
        val now = System.currentTimeMillis()
        if (lastHeat < 9 || now - lastOpinionAt < OPINION_COOLDOWN_MS) return
        val arousal = runCatching { com.example.ai.magin.MaginEmotion.currentSnapshot().arousal }.getOrDefault(0.4f)
        if (Math.random() > 0.2 + 0.3 * arousal) return
        val line = rawLine.split(Regex("(?<=[.!?])\\s")).firstOrNull().orEmpty().take(90).trim()
        if (line.length < 6) return
        lastOpinionAt = now
        engine.sendAsMagin(conversationId, line, replyToId = targetId)
    }

    private fun apply(v: RefereeVerdict) {
        if (!seenVerdicts.add(v.id)) return
        if (seenVerdicts.size > 80) seenVerdicts.remove(seenVerdicts.first())
        v.mood?.let { mood = it }
        if (!enabled) return
        val now = System.currentTimeMillis()
        val isInstant = v.id.startsWith("L:")
        // Cloud verdict that agrees with the instant one: just upgrade the words, don't replay FX.
        val alreadyPlayed = !isInstant && instantEvents[v.targetMessageId] == v.event
        // Instant reflexes are throttled so a burst of messages doesn't strobe the screen.
        val throttled = isInstant && now - lastFxAt < 1_100L
        val ttl = 3 * 60_000L
        // No per-message badges, banners, arrow notes or 😎 tags any more: MAGIN-X comments once in the
        // cheer banner. Only the topic divider stays.
        when (v.event) {
            RefereeEvent.ARGUMENT -> if (!alreadyPlayed || wardenAwakeUntil < now) wardenAwakeUntil = now + 7_000L
            RefereeEvent.TOPIC_SHIFT -> topicDividers[v.targetMessageId] = now + ttl * 3
            else -> Unit
        }
        if (!alreadyPlayed) runCatching {
            when (v.event) {
                RefereeEvent.ROAST_WIN -> com.example.ai.magin.MaginEmotion.feel(com.example.ai.magin.MaginEmotion.Emotion.JOY, 0.06f, "Watched a roast land. Proud of the chat.")
                RefereeEvent.ARGUMENT -> com.example.ai.magin.MaginEmotion.feel(com.example.ai.magin.MaginEmotion.Emotion.ANTICIPATION, 0.08f, "A duel broke out. Popcorn mode.")
                RefereeEvent.CAP_DETECTED -> com.example.ai.magin.MaginEmotion.feel(com.example.ai.magin.MaginEmotion.Emotion.DISGUST, 0.05f, "Caught someone capping.")
                RefereeEvent.EMOTIONAL_SUPPORT -> com.example.ai.magin.MaginEmotion.feel(com.example.ai.magin.MaginEmotion.Emotion.TRUST, 0.06f, "Someone needed support — soft side engaged.")
                else -> Unit
            }
        }
        if (v.event != RefereeEvent.NONE && !alreadyPlayed && !throttled) {
            lastFx = v
            fxNonce++
            lastFxAt = now
        }
    }

    fun dismissBanner() {
        banner = null
    }

    private fun sweepExpired() {
        val now = System.currentTimeMillis()
        badges.entries.filter { it.value.expiresAt < now }.forEach { badges.remove(it.key) }
        arrowNotes.entries.filter { it.value.expiresAt < now }.forEach { arrowNotes.remove(it.key) }
        topicDividers.entries.filter { it.value < now }.forEach { topicDividers.remove(it.key) }
        vibeTags.entries.filter { it.value.expiresAt < now }.forEach { vibeTags.remove(it.key) }
        banner?.let { if (now - it.at > 9_000L) banner = null }
    }

    companion object {
        /** Cloud commentary only at peaks, and at most once every 45 s per chat. */
        private const val CLOUD_COOLDOWN_MS = 45_000L
        /** Excited one-liners: at most one every 12 minutes per chat. */
        private const val OPINION_COOLDOWN_MS = 12 * 60_000L
        private val REFEREE_PROMPT = """
You are MAGIN-X, the supreme AI core of the Absolution app, commentating a group chat like a street-chaos radio host / police scanner. A multi-message vibe scanner already detected a PEAK in the last 10 messages. You get JSON {"peak":"ROAST_EXCHANGE|HYPE_STREAK|BETRAYAL|TOPIC_SHIFT|TEAM_UP|SUPPORT|KNOCKOUT","stars":0-5,"scores":{momentum,tension,humor,loyalty},"window":[{id,sender,text}]}. Reply with ONLY one minified JSON object: {"line":"<max 16 words>","heat":<0-10>,"react":"<one emoji or empty>"}
line rules: high-ego, razor-sharp, playful, specific to THESE messages (use names), never generic, never repeat stock phrases. stars 3-4 or ROAST_EXCHANGE/BETRAYAL: talk like a street police scanner ("Dispatch, we have…"). KNOCKOUT: crown the winner, roast the loser, street "Wasted / Mission passed" energy. HYPE_STREAK: hype the funniest person. TEAM_UP: approve the alliance. SUPPORT: a high-ego but genuinely kind pep talk. TOPIC_SHIFT: one dry witty remark about the pivot. heat 9-10 only for legendary moments.
""".trim()
    }
}

/** Indirection so the controller can be unit-tested without Android connectivity. */
internal object MaginConnectivityBridge {
    fun online(): Boolean = com.example.ai.magin.MaginConnectivity.isOnline
}

@Composable
fun rememberMaginReferee(conversationId: String, messages: List<ChatMessage>): MaginRefereeController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(conversationId) {
        MaginRefereeController(context.applicationContext, ChatEngine.get(context), conversationId, scope)
    }
    LaunchedEffect(controller) { controller.run() }
    val latest by rememberUpdatedState(messages)
    LaunchedEffect(controller, latest) { controller.onMessages(latest) }
    return controller
}
