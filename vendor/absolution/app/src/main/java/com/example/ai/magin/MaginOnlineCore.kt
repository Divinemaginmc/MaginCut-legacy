package com.example.ai.magin

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** One OpenAI-compatible chat message. [images] = base64 JPEGs attached to this turn. */
data class MaginMsg(val role: String, val content: String, val images: List<String> = emptyList())

/**
 * What kind of thinking a request needs — "the right model for the right thing":
 *  FAST   chit-chat, roasts, referee verdicts, reply chips → tiny low-latency models.
 *  DEEP   hard questions, maths, code, decisions, long writing → the big models.
 *  VISION anything with an image / GIF / video attached → multimodal models.
 */
enum class MaginTier { FAST, DEEP, VISION }

/** A keyless OpenAI-compatible endpoint with per-tier model lists. */
data class OnlineProvider(
    val id: String,
    val label: String,
    val url: String,
    val fast: List<String>,
    val deep: List<String>,
    val vision: List<String> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    /** Sent only if the endpoint answers 401/403 without auth (some gateways want any non-empty key). */
    val retryAuthHeader: String? = null,
    /** Hedge: how long this racer waits before joining (keeps rate-limited hosts as backup). */
    val startDelayMs: Long = 0L,
    /** How to switch off hidden "thinking" so reasoning models answer immediately. */
    val reasoningOff: ReasoningOff = ReasoningOff.NONE
) {
    fun models(tier: MaginTier): List<String> = when (tier) {
        MaginTier.FAST -> fast
        MaginTier.DEEP -> deep
        MaginTier.VISION -> vision
    }
}

enum class ReasoningOff { NONE, OPENROUTER, NIM }

/** A competitor in a race: streams accumulated text into [onText]; returns the final text or null. */
class MaginRacer(
    val id: String,
    val label: String,
    val startDelayMs: Long,
    val exec: suspend (onText: suspend (String) -> Unit) -> String?
)

/**
 * TURBO cloud core. Instead of trying providers one after another (each with a 30 s timeout),
 * every request is a RACE: all healthy keyless providers (+ NVIDIA as a hedged racer) start at
 * once with streaming on; the first one to produce a token wins, the rest are cancelled
 * instantly. Typical first token: a few hundred ms. A provider that fails is benched briefly so
 * the next race skips it.
 */
object MaginOnlineCore {
    private const val TAG = "MaginOnlineCore"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AbsolutionMaginX/2.0"
    private val JSON = "application/json; charset=utf-8".toMediaType()

    // Live-probed Dec 2026 from CI (status + time-to-first-token):
    //  • g4f.space: every route now answers 402 "No cake credits" → removed.
    //  • LLM7: only the `fast` / `default` aliases still answer anonymously (~0.6–1.2 s); the named
    //    models need a funded key. Vision on `default` is often "temporarily busy".
    //  • Kilo free gateway (no auth header): kilo-auto/free text ~1 s, and the free Nemotron VL /
    //    Omni models SEE images (~1.4 s) once reasoning is switched off.
    //  • Pollinations: openai-fast only, 1 reply / 45 s per IP → late hedge.
    //  • NVIDIA NIM (keyed) joins every race from MaginX — Nemotron Bolt answers in ~0.4 s.
    val providers: List<OnlineProvider> = listOf(
        OnlineProvider(
            id = "kilo",
            label = "Kilo · Free",
            // Kilo Gateway answers its free models without an Authorization header.
            url = "https://api.kilo.ai/api/openrouter/chat/completions",
            fast = listOf("kilo-auto/free", "nvidia/nemotron-3.5-lightning:free"),
            deep = listOf("kilo-auto/free", "nvidia/nemotron-3-ultra-550b-a55b:free"),
            vision = listOf("nvidia/nemotron-3.5-super-vl:free", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free"),
            headers = mapOf("HTTP-Referer" to "https://kilocode.ai", "X-Title" to "Kilo Code"),
            reasoningOff = ReasoningOff.OPENROUTER
        ),
        OnlineProvider(
            id = "kilo-lite",
            label = "Kilo · Lightning",
            url = "https://api.kilo.ai/api/openrouter/chat/completions",
            fast = listOf("nvidia/nemotron-3.5-lightning:free"),
            deep = listOf("nvidia/nemotron-3-ultra-550b-a55b:free"),
            headers = mapOf("HTTP-Referer" to "https://kilocode.ai", "X-Title" to "Kilo Code"),
            reasoningOff = ReasoningOff.OPENROUTER,
            startDelayMs = 250L
        ),
        OnlineProvider(
            id = "llm7",
            label = "LLM7",
            url = "https://api.llm7.io/v1/chat/completions",
            fast = listOf("fast", "default"),
            deep = listOf("default", "fast"),
            vision = listOf("default"),
            // Anonymous access still needs *a* bearer — send it up-front (no 401 round-trip).
            headers = mapOf("Authorization" to "Bearer unused")
        ),
        OnlineProvider(
            id = "pollinations",
            label = "Pollinations",
            url = "https://text.pollinations.ai/openai/chat/completions",
            fast = listOf("openai-fast"),
            deep = listOf("openai-fast"),
            startDelayMs = 1_500L // ~1 req / 45 s anonymously → last-resort hedge only
        )
    )

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply { maxRequests = 48; maxRequestsPerHost = 12 })
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** First-token deadline per tier (OkHttp read timeout = max silence between bytes). */
    private fun clientFor(tier: MaginTier): OkHttpClient = when (tier) {
        MaginTier.FAST -> fastClient
        MaginTier.DEEP -> deepClient
        MaginTier.VISION -> visionClient
    }
    private val fastClient by lazy { baseClient.newBuilder().readTimeout(6, TimeUnit.SECONDS).build() }
    private val deepClient by lazy { baseClient.newBuilder().readTimeout(22, TimeUnit.SECONDS).build() }
    private val visionClient by lazy { baseClient.newBuilder().readTimeout(12, TimeUnit.SECONDS).build() }

    private val benchedUntil = ConcurrentHashMap<String, Long>()
    /** provider:tier → model that answered last. */
    private val workingModel = ConcurrentHashMap<String, String>()
    /** Rolling average first-token latency per provider (ms) — faster providers start first. */
    private val latency = ConcurrentHashMap<String, Long>()

    fun unbenchAll() = benchedUntil.clear()

    data class OnlineResult(val provider: OnlineProvider?, val label: String, val model: String, val text: String)

    // ------------------------------------------------------------------ warm-up

    /** Opens TLS connections to every host ahead of time so the first race skips the handshakes. */
    suspend fun warmUp() = withContext(Dispatchers.IO) {
        providers.map { it.url.substringBefore("/api/").substringBefore("/v1/").substringBefore("/openai/") }.distinct().forEach { base ->
            launch {
                runCatching {
                    baseClient.newCall(Request.Builder().url(base).head().header("User-Agent", UA).build()).execute().close()
                }
            }
        }
    }

    // ------------------------------------------------------------------ public API

    /** Compatibility wrapper: a non-streaming race. */
    suspend fun complete(
        messages: List<MaginMsg>,
        temperature: Double = 0.85,
        maxTokens: Int? = null,
        timeoutMs: Long = 20_000L,
        tier: MaginTier = MaginTier.FAST
    ): OnlineResult? = race(messages, tier, temperature, maxTokens, timeoutMs, onPartial = null)

    /**
     * One specific provider + model, no race. Returns null on failure / bench.
     */
    suspend fun direct(
        providerId: String,
        model: String,
        messages: List<MaginMsg>,
        temperature: Double = 0.9,
        maxTokens: Int? = 80,
        tier: MaginTier = MaginTier.FAST
    ): String? {
        val p = providers.firstOrNull { it.id == providerId } ?: return null
        if ((benchedUntil[p.id] ?: 0L) > System.currentTimeMillis()) return null
        return runCatching { stream(p, tier, model, messages, temperature, maxTokens) { } }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** Racers for every healthy keyless provider that can serve [tier]. */
    fun keylessRacers(
        messages: List<MaginMsg>,
        tier: MaginTier,
        temperature: Double,
        maxTokens: Int?,
        only: Set<String>? = null
    ): List<MaginRacer> {
        val now = System.currentTimeMillis()
        val capable = providers.filter { it.models(tier).isNotEmpty() && (only == null || it.id in only) }
        val healthy = if (tier == MaginTier.VISION) capable
            else capable.filter { (benchedUntil[it.id] ?: 0L) < now }.ifEmpty { capable }
        // The historically fastest provider gets a 0 ms start; everyone else keeps its own hedge.
        val sorted = healthy.sortedBy { latency[it.id] ?: 1_500L }
        if (tier == MaginTier.VISION) {
            // Every multimodal model races on its own — no "try model A, then model B" chains.
            return sorted.flatMap { p ->
                p.vision.mapIndexed { i, model ->
                    val rid = if (i == 0) p.id else "${p.id}#$i"
                    MaginRacer(rid, p.label, p.startDelayMs + i * 120L) { onText ->
                        stream(p, tier, model, messages, temperature, maxTokens, onText)
                    }
                }
            }.let { all -> all.filter { (benchedUntil[it.id] ?: 0L) < now }.ifEmpty { all } }
        }
        return sorted.map { p ->
            MaginRacer(p.id, p.label, p.startDelayMs) { onText -> runProvider(p, tier, messages, temperature, maxTokens, onText) }
        }
    }

    /**
     * Starts every racer (respecting their hedge delays). The first racer to emit text owns the
     * stream; the others are cancelled immediately. Returns the winner's full answer, or null.
     */
    suspend fun race(
        messages: List<MaginMsg>,
        tier: MaginTier,
        temperature: Double,
        maxTokens: Int?,
        totalTimeoutMs: Long,
        onPartial: (suspend (String) -> Unit)?,
        extraRacers: List<MaginRacer> = emptyList(),
        only: Set<String>? = null
    ): OnlineResult? {
        val racers = (keylessRacers(messages, tier, temperature, maxTokens, only) + extraRacers)
        if (racers.isEmpty()) return null
        return runRace(racers, totalTimeoutMs, onPartial)
    }

    suspend fun runRace(
        racers: List<MaginRacer>,
        totalTimeoutMs: Long,
        onPartial: (suspend (String) -> Unit)?
    ): OnlineResult? = coroutineScope {
        val owner = AtomicReference<String?>(null)
        val done = CompletableDeferred<OnlineResult?>()
        val jobs = ConcurrentHashMap<String, Job>()
        val left = AtomicInteger(racers.size)
        val startedAt = System.currentTimeMillis()
        // When every keyless racer has already failed, hedged racers shouldn't keep waiting.
        val failedFast = AtomicInteger(0)

        fun cancelOthers(winner: String) = jobs.forEach { (id, j) -> if (id != winner) j.cancel() }

        for (r in racers) {
            jobs[r.id] = launch(Dispatchers.IO) {
                try {
                    if (r.startDelayMs > 0) {
                        var waited = 0L
                        while (waited < r.startDelayMs && failedFast.get() < racers.size - 1) {
                            delay(50L); waited += 50L
                        }
                    }
                    if (owner.get() != null || done.isCompleted) return@launch
                    var last = ""
                    val text = r.exec { full ->
                        val visible = cleanPartial(full)
                        if (visible.isBlank()) return@exec
                        if (owner.get() == null && owner.compareAndSet(null, r.id)) {
                            latency[r.id] = ((latency[r.id] ?: 1_500L) + (System.currentTimeMillis() - startedAt)) / 2
                            cancelOthers(r.id)
                        }
                        if (owner.get() != r.id) throw CancellationException("lost race")
                        last = visible
                        onPartial?.invoke(visible)
                    }
                    val clean = text?.let { cleanReasoning(it) }.orEmpty()
                    if (clean.isNotBlank() && (owner.get() == null || owner.get() == r.id)) {
                        owner.compareAndSet(null, r.id)
                        if (owner.get() == r.id) {
                            benchedUntil.remove(r.id)
                            done.complete(OnlineResult(providers.firstOrNull { it.id == r.id }, r.label, r.id, clean))
                            cancelOthers(r.id)
                        }
                    } else if (owner.get() == r.id) {
                        // Won the first token but died mid-stream: keep what we have if it's usable.
                        if (last.length > 40) done.complete(OnlineResult(providers.firstOrNull { it.id == r.id }, r.label, r.id, last))
                        else done.complete(null)
                    } else {
                        benchedUntil[r.id] = System.currentTimeMillis() + 60_000L
                        failedFast.incrementAndGet()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "${r.id} failed: ${e.message}")
                    benchedUntil[r.id] = System.currentTimeMillis() + 60_000L
                    failedFast.incrementAndGet()
                } finally {
                    if (left.decrementAndGet() == 0) done.complete(null)
                }
            }
        }
        val result = withTimeoutOrNull(totalTimeoutMs) { done.await() }
        jobs.values.forEach { it.cancel() }
        result
    }

    /**
     * Deliberation mode: lets every racer FINISH (no cancelling) and collects up to [want]
     * complete answers within [timeoutMs]. Used by the deep-thinking path to grade candidates.
     */
    suspend fun gather(racers: List<MaginRacer>, timeoutMs: Long, want: Int): List<OnlineResult> = coroutineScope {
        val results = java.util.Collections.synchronizedList(mutableListOf<OnlineResult>())
        val enough = CompletableDeferred<Unit>()
        val left = AtomicInteger(racers.size)
        val jobs = racers.map { r ->
            launch(Dispatchers.IO) {
                try {
                    if (r.startDelayMs > 0) delay(r.startDelayMs)
                    if (enough.isCompleted) return@launch
                    val text = r.exec { }?.let { cleanReasoning(it) }.orEmpty()
                    if (text.isNotBlank()) {
                        results.add(OnlineResult(providers.firstOrNull { it.id == r.id }, r.label, r.id, text))
                        if (results.size >= want) enough.complete(Unit)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "gather ${r.id} failed: ${e.message}")
                } finally {
                    if (left.decrementAndGet() == 0) enough.complete(Unit)
                }
            }
        }
        withTimeoutOrNull(timeoutMs) { enough.await() }
        jobs.forEach { it.cancel() }
        synchronized(results) { results.toList() }
    }

    // ------------------------------------------------------------------ one provider

    private suspend fun runProvider(
        provider: OnlineProvider,
        tier: MaginTier,
        messages: List<MaginMsg>,
        temperature: Double,
        maxTokens: Int?,
        onText: suspend (String) -> Unit
    ): String? {
        val key = "${provider.id}:${tier.name}"
        val models = buildList {
            workingModel[key]?.let { add(it) }
            addAll(provider.models(tier))
        }.distinct().take(2)
        for (model in models) {
            val text = stream(provider, tier, model, messages, temperature, maxTokens, onText)
            if (!text.isNullOrBlank()) {
                workingModel[key] = model
                return text
            }
        }
        return null
    }

    private fun payload(
        model: String,
        messages: List<MaginMsg>,
        temperature: Double,
        maxTokens: Int?,
        stream: Boolean,
        reasoningOff: ReasoningOff = ReasoningOff.NONE
    ): String =
        JSONObject().apply {
            put("model", model)
            val thinker = model.contains("nemotron") || model.contains("omni") || model.contains("reason")
            when {
                !thinker -> Unit
                reasoningOff == ReasoningOff.OPENROUTER -> put("reasoning", JSONObject().put("enabled", false))
                reasoningOff == ReasoningOff.NIM -> put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            }
            put("messages", JSONArray().apply {
                messages.forEach { m ->
                    val o = JSONObject().put("role", m.role)
                    if (m.images.isEmpty()) {
                        o.put("content", m.content)
                    } else {
                        o.put("content", JSONArray().apply {
                            put(JSONObject().put("type", "text").put("text", m.content))
                            m.images.forEach { b64 ->
                                put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
                            }
                        })
                    }
                    put(o)
                }
            })
            put("temperature", temperature)
            put("top_p", 0.95)
            maxTokens?.let { put("max_tokens", it) }
            put("stream", stream)
        }.toString()

    /**
     * POST with `stream: true`, reading Server-Sent Events as they arrive. Gateways that ignore
     * streaming and answer plain JSON are handled too. Returns the full text or null.
     */
    private suspend fun stream(
        provider: OnlineProvider,
        tier: MaginTier,
        model: String,
        messages: List<MaginMsg>,
        temperature: Double,
        maxTokens: Int?,
        onText: suspend (String) -> Unit
    ): String? = withContext(Dispatchers.IO) {
        val body = payload(model, messages, temperature, maxTokens, stream = true, reasoningOff = provider.reasoningOff)
        val client = clientFor(tier)

        fun request(auth: String?): Request {
            val b = Request.Builder()
                .url(provider.url)
                .header("User-Agent", UA)
                .header("Accept", "text/event-stream, application/json")
                .post(body.toRequestBody(JSON))
            provider.headers.forEach { (k, v) -> b.header(k, v) }
            if (auth != null) b.header("Authorization", auth)
            return b.build()
        }

        var call = client.newCall(request(null))
        val job = currentCoroutineContext().job
        val handle = job.invokeOnCompletion { runCatching { call.cancel() } }
        try {
            var response = call.execute()
            if ((response.code == 401 || response.code == 403) && provider.retryAuthHeader != null) {
                response.close()
                call = client.newCall(request(provider.retryAuthHeader))
                response = call.execute()
            }
            response.use { r ->
                if (!r.isSuccessful) {
                    Log.d(TAG, "${provider.id}/$model → HTTP ${r.code}")
                    return@withContext null
                }
                val source = r.body?.source() ?: return@withContext null
                val contentType = r.header("Content-Type").orEmpty()
                if (!contentType.contains("event-stream")) {
                    val raw = source.readUtf8()
                    val text = extractText(raw) ?: return@withContext null
                    onText(text)
                    return@withContext text
                }
                val sb = StringBuilder()
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    val t = line.trim()
                    if (!t.startsWith("data:")) continue
                    val data = t.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isEmpty()) continue
                    val piece = runCatching {
                        val choice = JSONObject(data).optJSONArray("choices")?.optJSONObject(0)
                        val delta = choice?.optJSONObject("delta")
                        (delta?.optString("content")?.takeIf { it != "null" }
                            ?: choice?.optJSONObject("message")?.optString("content")?.takeIf { it != "null" }).orEmpty()
                    }.getOrDefault("")
                    if (piece.isNotEmpty()) {
                        sb.append(piece)
                        onText(sb.toString())
                    }
                }
                sb.toString().takeIf { it.isNotBlank() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "${provider.id}/$model stream error: ${e.message}")
            null
        } finally {
            handle.dispose()
        }
    }

    /** OpenAI-style `choices[0].message.content`, minus any `<think>` reasoning block. */
    fun extractText(body: String): String? = runCatching {
        val trimmed = body.trim()
        if (!trimmed.startsWith("{")) {
            if (trimmed.startsWith("data:")) return@runCatching parseSse(trimmed)
            return@runCatching null
        }
        val root = JSONObject(trimmed)
        val choice = root.optJSONArray("choices")?.optJSONObject(0) ?: return@runCatching null
        val content = choice.optJSONObject("message")?.optString("content")?.takeIf { it.isNotBlank() && it != "null" }
            ?: choice.optString("text").takeIf { it.isNotBlank() && it != "null" }
            ?: return@runCatching null
        cleanReasoning(content)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun parseSse(raw: String): String? {
        val sb = StringBuilder()
        raw.lineSequence().forEach { line ->
            val data = line.trim().removePrefix("data:").trim()
            if (data.isEmpty() || data == "[DONE]") return@forEach
            val choice = runCatching { JSONObject(data).optJSONArray("choices")?.optJSONObject(0) }.getOrNull() ?: return@forEach
            val piece = choice.optJSONObject("delta")?.optString("content").orEmpty()
                .ifEmpty { choice.optJSONObject("message")?.optString("content").orEmpty() }
            if (piece != "null") sb.append(piece)
        }
        return cleanReasoning(sb.toString()).takeIf { it.isNotBlank() }
    }

    fun cleanReasoning(text: String): String =
        text.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("(?s)^.*?</think>"), "").trim()

    /** Visible part of a partial stream: hides an unfinished `<think>` block. */
    fun cleanPartial(text: String): String {
        val closed = text.replace(Regex("(?s)<think>.*?</think>"), "")
        val open = closed.indexOf("<think>")
        return (if (open >= 0) closed.substring(0, open) else closed).trimStart()
    }
}
