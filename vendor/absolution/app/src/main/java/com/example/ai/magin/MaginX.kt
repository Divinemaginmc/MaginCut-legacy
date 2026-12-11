package com.example.ai.magin

import android.content.Context
import android.util.Log
import android.view.ViewGroup
import com.example.ai.AiComplexity
import com.example.ai.AiTaskRouter
import com.example.ai.NvidiaChatMessage
import com.example.ai.NvidiaNimClient
import kotlinx.coroutines.CancellationException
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Which brain answered: a cloud core or an on-device one. */
enum class MaginCore(val tag: String) { ONLINE("⚡ ONLINE CORE"), LOCAL("📴 LOCAL CORE") }

data class MaginReply(val text: String, val core: MaginCore, val engine: String)

/**
 * MAGIN-X — "a combination of lots and lots of AI". Routes every request by live connectivity
 * AND by what the request needs:
 *
 *  Online : one RACE of NVIDIA NIM (verified models) ⟂ Kilo ⟂ LLM7 ⟂ Pollinations,
 *           streaming, first token wins. FAST tier for chat/referee/chips, DEEP tier for hard
 *           questions, VISION tier when an image / GIF / video is attached.
 *  Offline: Gemini Nano (ML Kit GenAI) → Transformers.js in a hidden WebView (SmolLM2 / Qwen2.5)
 *           → null, so the caller's local engine answers silently.
 */
object MaginX {
    private const val TAG = "MaginX"

    @Volatile private var app: Context? = null
    val nvidia: NvidiaNimClient by lazy { NvidiaNimClient() }
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _lastCore = MutableStateFlow<MaginCore?>(null)
    val lastCore: StateFlow<MaginCore?> = _lastCore.asStateFlow()

    private val _lastEngine = MutableStateFlow("MAGIN-X")
    val lastEngine: StateFlow<String> = _lastEngine.asStateFlow()

    /** Number of AI requests currently running (the offline-core download waits for 0). */
    private val _inFlight = MutableStateFlow(0)
    val inFlight: StateFlow<Int> = _inFlight.asStateFlow()

    /** UI side-effects requested from anywhere (e.g. a dragon flyby triggered by an action tag). */
    private val _uiEvents = MutableSharedFlow<MaginAction>(extraBufferCapacity = 8)
    val uiEvents: SharedFlow<MaginAction> = _uiEvents.asSharedFlow()

    private val recentReplies = ArrayDeque<String>()

    fun emitUi(action: MaginAction) {
        _uiEvents.tryEmit(action)
    }

    fun init(context: Context) {
        val a = context.applicationContext
        app = a
        MaginConnectivity.init(a)
        MaginMemoryCore.init(a)
        MaginEmotion.init(a)
        NvidiaBudget.init(a)
        TransformersJsCore.init(a)
        runCatching { OfflineLlmCore.init(a) }
        // Pre-warm: TLS to every cloud host + verify NVIDIA's FAST/DEEP/VISION models, so the very
        // first question is answered at full speed (no handshakes, no probe round-trips).
        bg.launch {
            delay(1_200L)
            if (MaginConnectivity.isOnline) {
                runCatching { MaginOnlineCore.warmUp() }
                runCatching { nvidia.warmUp() }
            }
        }
    }

    fun attachHost(host: ViewGroup) = TransformersJsCore.attachHost(host)

    fun context(): Context? = app

    // ------------------------------------------------------------------ routing

    private val deepHints = listOf(
        "explain", "why ", "how does", "how do", "how can", "analy", "compare", "difference between", "prove",
        "solve", "calculate", "step by step", "plan ", "strategy", "should i", "pros and cons", "decide", "decision",
        "debug", "code", "function", "algorithm", "essay", "write a", "story", "summar", "translate", "research",
        "advice", "help me choose", "which is better", "best way", "teach me", "derive", "equation"
    )

    /** "Use the right model for the right thing." */
    fun chooseTier(userText: String, hasImage: Boolean): MaginTier {
        if (hasImage) return MaginTier.VISION
        val t = userText.lowercase(Locale.US)
        if (t.length > 260 || t.contains("```") || deepHints.any { t.contains(it) }) return MaginTier.DEEP
        if (Regex("\\d+\\s*[-+*/^x]\\s*\\d+").containsMatchIn(t) && t.length > 18) return MaginTier.DEEP
        val route = runCatching { AiTaskRouter.classify(userText, hasImage = false) }.getOrNull()
        return if (route?.complexity == AiComplexity.COMPLEX) MaginTier.DEEP else MaginTier.FAST
    }

    private fun defaultMaxTokens(tier: MaginTier) = when (tier) {
        MaginTier.FAST -> 450
        MaginTier.DEEP -> 1600
        MaginTier.VISION -> 700
    }

    private fun totalTimeout(tier: MaginTier) = when (tier) {
        MaginTier.FAST -> 12_000L
        MaginTier.DEEP -> 40_000L
        MaginTier.VISION -> 20_000L
    }

    // ------------------------------------------------------------------ prompts

    /**
     * OpenAI-style messages: persona + memory + a per-turn style note (anti-repetition), recent
     * turns (isUser, text), then the new user turn (optionally with [images]).
     */
    fun buildChat(
        history: List<Pair<Boolean, String>>,
        userText: String,
        extraContext: String? = null,
        turns: Int = 10,
        images: List<String> = emptyList(),
        group: Boolean = false
    ): List<MaginMsg> = buildList {
        val system = MaginPersona.systemPrompt(MaginMemoryCore.promptBlock()) + "\n\n" + MaginPersona.styleNote(recentOpeners()) +
            "\n" + MaginThink.stanceNote(userText) +
            "\n" + MaginEmotion.promptBlock(group)
        add(MaginMsg("system", system))
        history.filter { it.second.isNotBlank() }.takeLast(turns).forEach { (isUser, text) ->
            add(MaginMsg(if (isUser) "user" else "assistant", text.take(2000)))
        }
        val content = if (extraContext.isNullOrBlank()) userText else "$extraContext\n\n$userText"
        add(MaginMsg("user", content, images))
    }

    // ------------------------------------------------------------------ main entry

    /**
     * `askMaginAI(messages)`: picks the core by connectivity and the tier by the request, then
     * races every healthy provider. Returns null when every core failed (caller → local engine).
     */
    suspend fun askMaginAI(
        messages: List<MaginMsg>,
        temperature: Double = 0.9,
        maxTokens: Int? = null,
        onPartial: (String) -> Unit = {},
        imageBase64Jpeg: String? = null,
        allowLocalCores: Boolean = true,
        tier: MaginTier? = null,
        /** Allow the ~10 s graded deep-thinking path for genuinely hard requests. */
        deliberate: Boolean = false
    ): MaginReply? {
        _inFlight.update { it + 1 }
        try {
            val msgs = if (imageBase64Jpeg != null) attachImage(messages, imageBase64Jpeg) else messages
            val hasImage = msgs.any { it.images.isNotEmpty() }
            val lastUser = msgs.lastOrNull { it.role == "user" }?.content.orEmpty()
            val t = tier ?: chooseTier(lastUser, hasImage)
            val tokens = maxTokens ?: defaultMaxTokens(t)
            val hard = t == MaginTier.DEEP && MaginThink.isHard(lastUser)
            val online = MaginConnectivity.refresh()
            if (online) {
                // Same hard question again → free answer from the cache (no credits burned).
                val cacheKey = if (t == MaginTier.DEEP) NvidiaBudget.cacheKey(msgs) else null
                NvidiaBudget.cached(cacheKey)?.let { hit ->
                    onPartial(hit)
                    return record(MaginReply(hit, MaginCore.ONLINE, "🧠 MAGIN-X · recall"))
                }
                if (hard && deliberate) {
                    deliberateOnline(msgs, temperature, tokens, lastUser)?.let {
                        onPartial(it.text)
                        NvidiaBudget.remember(cacheKey, it.text)
                        return record(it)
                    }
                }
                raceOnline(msgs, t, temperature, tokens, onPartial, ultraOk = hard)?.let {
                    NvidiaBudget.remember(cacheKey, it.text)
                    return record(it)
                }
                if (hasImage) {
                    // Every eye failed (rare now): one more VISION race with a fresh bench, then a
                    // context-only answer that doesn't whine about "vision problems".
                    MaginOnlineCore.unbenchAll()
                    raceOnline(msgs, MaginTier.VISION, temperature, tokens, onPartial)?.let { return record(it) }
                    val blind = stripImages(msgs, "[They attached an image/GIF/video that didn't come through clearly. Don't complain about vision, loading, bandwidth, Reddit or a CDN — react to the vibe of the chat with confidence and ask them what the punchline is.]")
                    raceOnline(blind, MaginTier.FAST, temperature, tokens, onPartial)?.let { return record(it) }
                }
            }
            if (!allowLocalCores) return null
            return localReply(stripImages(msgs, null), temperature, onPartial)
        } finally {
            _inFlight.update { (it - 1).coerceAtLeast(0) }
        }
    }

    private suspend fun raceOnline(
        messages: List<MaginMsg>,
        tier: MaginTier,
        temperature: Double,
        maxTokens: Int,
        onPartial: (String) -> Unit,
        nvidiaDelayMs: Long? = null,
        ultraOk: Boolean = false
    ): MaginReply? {
        // NVIDIA (Nemotron Bolt ~0.4 s first token, VL models see images) is the most reliable
        // racer now — it starts at 0 ms on every user-facing tier (within the daily budget).
        val nvDelay = nvidiaDelayMs ?: 0L
        val extra = listOfNotNull(nvidiaRacer(messages, tier, temperature, maxTokens, nvDelay, ultraOk = ultraOk))
        val r = runCatching {
            MaginOnlineCore.race(
                messages = messages,
                tier = tier,
                temperature = temperature,
                maxTokens = maxTokens,
                totalTimeoutMs = totalTimeout(tier),
                onPartial = { onPartial(it) },
                extraRacers = extra
            )
        }.onFailure { if (it is CancellationException) throw it; Log.w(TAG, "race failed: ${it.message}") }.getOrNull()
            ?: return null
        return MaginReply(r.text, MaginCore.ONLINE, engineLabel(r, tier))
    }

    private fun engineLabel(r: MaginOnlineCore.OnlineResult, tier: MaginTier): String {
        val tierTag = when (tier) { MaginTier.FAST -> "⚡"; MaginTier.DEEP -> "🧠"; MaginTier.VISION -> "👁️" }
        return if (r.model == "nvidia") {
            "$tierTag NVIDIA · ${NvidiaNimClient.formatModelLabel(nvidia.activeModelId.orEmpty())}"
        } else "$tierTag ${r.label}"
    }

    /**
     * The keyed NVIDIA racer. Budget is reserved only when the racer actually starts (after its
     * hedge delay), so a race that keyless providers already won costs nothing. Ultra-class models
     * are allowed only for hard tasks ([ultraOk]) and only within the daily Ultra cap.
     */
    private fun nvidiaRacer(
        messages: List<MaginMsg>,
        tier: MaginTier,
        temperature: Double,
        maxTokens: Int,
        delayMs: Long,
        ultraOk: Boolean = false,
        background: Boolean = false,
        id: String = "nvidia"
    ): MaginRacer? {
        if (!nvidia.hasConfiguredKey()) return null
        val lastUserIndex = messages.indexOfLast { it.role == "user" }
        val nv = messages.mapIndexed { i, m ->
            NvidiaChatMessage(role = m.role, text = m.content, imageBase64Jpeg = if (i == lastUserIndex) m.images.firstOrNull() else null)
        }
        return MaginRacer(id, "NVIDIA", delayMs) { onText ->
            val big = ultraOk && !background && tier == MaginTier.DEEP && NvidiaBudget.ultraAvailable() &&
                NvidiaBudget.tryAcquire(ultra = true, background = false)
            if (!big && !NvidiaBudget.tryAcquire(ultra = false, background = background)) {
                null
            } else nvidia.streamChatCompletion(
                messages = nv,
                requiresVision = tier == MaginTier.VISION,
                temperature = temperature,
                maxTokens = maxTokens,
                fast = tier == MaginTier.FAST,
                allowBig = big,
                onPartialText = { partial -> onText(partial) }
            )?.content?.let { MaginOnlineCore.cleanReasoning(it) }
        }
    }

    /**
     * Deep-thinking path (≤ ~10 s): NVIDIA (Ultra if budget allows) and the keyless deep models
     * answer in parallel, then [MaginThink.pickBest] grades the candidates.
     */
    private suspend fun deliberateOnline(messages: List<MaginMsg>, temperature: Double, maxTokens: Int, question: String): MaginReply? {
        val started = System.currentTimeMillis()
        val racers = MaginOnlineCore.keylessRacers(messages, MaginTier.DEEP, temperature, maxTokens).take(3) +
            listOfNotNull(nvidiaRacer(messages, MaginTier.DEEP, temperature, maxTokens, 0L, ultraOk = true))
        if (racers.isEmpty()) return null
        val candidates = runCatching { MaginOnlineCore.gather(racers, MaginThink.gatherBudgetMs, want = 3) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull().orEmpty()
        if (candidates.isEmpty()) return null
        val left = MaginThink.DEEP_BUDGET_MS - (System.currentTimeMillis() - started)
        val best = if (left < 900L) candidates.maxByOrNull { MaginThink.heuristicScore(question, it.text) }
        else MaginThink.pickBest(question, candidates) { prompt, timeout ->
            askFast(prompt, maxTokens = 4, temperature = 0.0, timeoutMs = minOf(timeout, left - 200L), background = true)
        }
        best ?: return null
        val label = if (best.model == "nvidia") "🧠 NVIDIA · ${NvidiaNimClient.formatModelLabel(nvidia.activeModelId.orEmpty())}" else "🧠 ${best.label}"
        return MaginReply(best.text, MaginCore.ONLINE, "$label · graded ${candidates.size}")
    }

    private fun attachImage(messages: List<MaginMsg>, b64: String): List<MaginMsg> {
        val idx = messages.indexOfLast { it.role == "user" }
        if (idx < 0) return messages
        return messages.mapIndexed { i, m -> if (i == idx) m.copy(images = m.images + b64) else m }
    }

    private fun stripImages(messages: List<MaginMsg>, note: String?): List<MaginMsg> = messages.map { m ->
        if (m.images.isEmpty()) m else m.copy(images = emptyList(), content = if (note != null) "${m.content}\n\n$note" else m.content)
    }

    private suspend fun localReply(messages: List<MaginMsg>, temperature: Double, onPartial: (String) -> Unit): MaginReply? {
        val ctx = app ?: return null
        // 1) Gemini Nano (AICore)
        val nanoPrompt = flatten(messages, compact = false)
        GeminiNanoCore.generate(nanoPrompt) { onPartial(it) }?.let {
            return record(MaginReply(it, MaginCore.LOCAL, "Gemini Nano"))
        }
        // 2) MediaPipe LLM (Qwen2.5 .task picked for this phone's RAM) — the real offline brain.
        if (OfflineLlmCore.isReady(ctx)) {
            val system = MaginPersona.compactSystemPrompt(MaginMemoryCore.promptBlock(12))
            val turns = messages.filter { it.role != "system" }.takeLast(6)
            OfflineLlmCore.generate(ctx, system, turns, temperature)?.let { (text, label) ->
                onPartial(text)
                return record(MaginReply(text, MaginCore.LOCAL, label))
            }
        }
        // 3) Transformers.js (only once its model is on disk — never a surprise 250 MB download)
        if (TransformersJsCore.isModelCached(ctx)) {
            val system = MaginPersona.compactSystemPrompt(MaginMemoryCore.promptBlock(12))
            val small = buildList {
                add(MaginMsg("system", system))
                messages.filter { it.role != "system" }.takeLast(5).forEach { add(MaginMsg(it.role, it.content.take(700))) }
            }
            val model = TransformersJsCore.selectedModel(ctx)
            runCatching { TransformersJsCore.generate(ctx, small, maxNewTokens = 220, temperature = temperature, onPartial = onPartial) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
                ?.let { return record(MaginReply(it, MaginCore.LOCAL, "Transformers.js · ${model.label}")) }
        }
        return null
    }

    /**
     * Fast, tiny, online-only completion (referee, vibe checks, reply chips). A FAST-tier race with
     * a hard deadline. Null when offline or nobody answered in time.
     */
    suspend fun askFast(
        messages: List<MaginMsg>,
        maxTokens: Int = 160,
        temperature: Double = 0.6,
        timeoutMs: Long = 4_000L,
        tier: MaginTier = MaginTier.FAST,
        /** Background work (referee, chips, grading) — NVIDIA joins late and only within its share. */
        background: Boolean = true
    ): String? {
        if (!MaginConnectivity.isOnline) return null
        _inFlight.update { it + 1 }
        try {
            // Keyless racers usually answer first; NVIDIA hedges in later so it rarely spends credit.
            val nvDelay = if (background) (timeoutMs / 3).coerceIn(500L, 1_400L) else 0L
            val extra = listOfNotNull(nvidiaRacer(messages, tier, temperature, maxTokens, nvDelay, background = background))
            return runCatching {
                MaginOnlineCore.race(messages, tier, temperature, maxTokens, timeoutMs, onPartial = null, extraRacers = extra)?.text
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        } finally {
            _inFlight.update { (it - 1).coerceAtLeast(0) }
        }
    }

    fun recordLocalFallback() {
        _lastCore.value = MaginCore.LOCAL
        _lastEngine.value = "Local Recall Engine"
    }

    private fun record(reply: MaginReply): MaginReply {
        _lastCore.value = reply.core
        _lastEngine.value = reply.engine
        com.example.core.telemetry.Telemetry.event(
            "ai_reply",
            mapOf(
                "core" to reply.core.name,
                "engine" to reply.engine.replace(Regex("[^\\p{L}\\p{N} ._:/-]"), "").trim().take(60),
                "nvidia" to reply.engine.contains("NVIDIA")
            )
        )
        synchronized(recentReplies) {
            recentReplies.addLast(reply.text)
            while (recentReplies.size > 8) recentReplies.removeFirst()
        }
        return reply
    }

    /** First few words of MAGIN-X's recent replies (fed back so it never opens the same way). */
    fun recentOpeners(): List<String> = synchronized(recentReplies) {
        recentReplies.map { it.trim().split(Regex("\\s+")).take(7).joinToString(" ") }
    }

    /** True when [text] is basically a replay of something MAGIN-X just said. */
    fun isRepeat(text: String): Boolean {
        val words = wordSet(text)
        if (words.size < 4) return false
        return synchronized(recentReplies) {
            recentReplies.toList().dropLast(1).any { prev ->
                val p = wordSet(prev)
                val inter = words.intersect(p).size.toFloat()
                val union = (words + p).size.coerceAtLeast(1)
                inter / union > 0.72f
            }
        }
    }

    private fun wordSet(t: String) = t.lowercase(Locale.US).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()

    /** Single prompt string for engines without chat roles (Gemini Nano). */
    fun flatten(messages: List<MaginMsg>, compact: Boolean): String = buildString {
        val system = messages.firstOrNull { it.role == "system" }?.content
            ?: MaginPersona.systemPrompt(MaginMemoryCore.promptBlock())
        append(if (compact) MaginPersona.compactSystemPrompt(MaginMemoryCore.promptBlock(12)) else system)
        append("\n\n[CHAT]\n")
        messages.filter { it.role != "system" }.takeLast(8).forEach { m ->
            append(if (m.role == "user") "User: " else "MAGIN-X: ")
            append(m.content.take(900))
            append('\n')
        }
        append("MAGIN-X:")
    }

    // ------------------------------------------------------------------ helpers for chat features

    /** Pulls the first JSON object out of a model reply (code fences, chatter around it…). */
    fun extractJsonObject(raw: String?): JSONObject? {
        if (raw.isNullOrBlank()) return null
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        return runCatching { JSONObject(raw.substring(s, e + 1)) }.getOrNull()
    }

    fun extractJsonArray(raw: String?): JSONArray? {
        if (raw.isNullOrBlank()) return null
        val s = raw.indexOf('[')
        val e = raw.lastIndexOf(']')
        if (s < 0 || e <= s) return null
        return runCatching { JSONArray(raw.substring(s, e + 1)) }.getOrNull()
    }

    private val usedChips = ArrayDeque<String>()

    fun rememberChips(chips: List<String>) = synchronized(usedChips) {
        chips.forEach { usedChips.addLast(it) }
        while (usedChips.size > 40) usedChips.removeFirst()
    }

    fun recentChips(): List<String> = synchronized(usedChips) { usedChips.toList() }

    /**
     * Six fresh, varied reply suggestions for the last message of a chat (savage, wholesome,
     * deadpan, question-back, hype, emoji-only…). [image] lets MAGIN-X see a meme it's replying to.
     */
    suspend fun quickReplies(
        lastSender: String,
        lastText: String,
        contextLines: List<String>,
        image: VisualInput? = null,
        timeoutMs: Long = 4_500L
    ): List<String> {
        val avoid = recentChips().takeLast(18)
        val messages = listOf(
            MaginMsg(
                "system",
                "You are MAGIN-X, a genius texting wingman with elite comedic timing. Suggest exactly 6 replies the user " +
                    "could send back RIGHT NOW. Each one must take a different angle: 1) savage roast, 2) smooth/cool, " +
                    "3) wholesome or supportive, 4) witty question back, 5) hype/agree, 6) chaotic or absurd. " +
                    "Max 12 words each, sound like a real person texting, match the chat's language, slang and emoji vibe, " +
                    "reference the actual content of the message. Never generic (no 'Say less', 'Certified W', 'That's cap'). " +
                    "Output ONLY a JSON array of 6 strings."
            ),
            MaginMsg(
                "user",
                buildString {
                    if (contextLines.isNotEmpty()) {
                        appendLine("Recent chat:")
                        contextLines.takeLast(6).forEach { appendLine(it) }
                    }
                    image?.let { appendLine(it.promptHint()) }
                    append("Reply to $lastSender: \"${lastText.take(400)}\"")
                    if (avoid.isNotEmpty()) append("\nDo NOT reuse any of these earlier suggestions: ${avoid.joinToString(" | ")}")
                },
                images = listOfNotNull(image?.base64Jpeg)
            )
        )
        val raw = askFast(
            messages,
            maxTokens = 220,
            temperature = 1.0,
            timeoutMs = if (image != null) timeoutMs + 4_000L else timeoutMs,
            tier = if (image != null) MaginTier.VISION else MaginTier.FAST
        )
        val arr = extractJsonArray(raw)
        val list = if (arr != null) {
            (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotBlank() } }
        } else {
            raw.orEmpty().lines().map { it.trim().trimStart('-', '*', '•', '1', '2', '3', '4', '5', '6', '.', ')', ' ').trim('"') }.filter { it.length in 2..90 }
        }
        val avoidSet = avoid.map { it.lowercase(Locale.US) }.toSet()
        val fresh = list.map { it.take(120) }.distinct().filter { it.lowercase(Locale.US) !in avoidSet }.take(6)
        if (fresh.isNotEmpty()) rememberChips(fresh)
        return fresh
    }
}
