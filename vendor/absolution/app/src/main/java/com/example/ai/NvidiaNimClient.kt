package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val NVIDIA_TAG = "NvidiaNimClient"
private const val DEFAULT_NVIDIA_BASE_URL = "https://integrate.api.nvidia.com/v1"
private const val MODEL_CACHE_TTL_MS = 10 * 60_000L
private const val FAILED_MODEL_COOLDOWN_MS = 2 * 60_000L
private const val MAX_MODEL_ATTEMPTS = 5
private const val VERIFIED_TTL_MS = 3 * 60 * 60_000L

data class NvidiaChatMessage(
    val role: String,
    val text: String,
    val imageBase64Jpeg: String? = null
)

data class NvidiaChatResult(
    val modelId: String,
    val content: String
)

/**
 * OpenAI-compatible NVIDIA NIM client (`https://integrate.api.nvidia.com/v1`).
 *
 * Dynamically discovers available models from `GET /models`, prioritizes strong
 * instruct/vision models, remembers the last working model, and transparently
 * switches to the next available model on errors without throwing to the UI.
 */
class NvidiaNimClient(
    private val baseUrl: String = DEFAULT_NVIDIA_BASE_URL,
    private val apiKeyProvider: () -> String = { AiKeyStore.effectiveNvidiaKey(BuildConfig.NVIDIA_API_KEY) }
) {
    @Volatile
    var activeModelId: String? = null
        private set

    @Volatile
    private var cachedModels: List<String> = emptyList()

    @Volatile
    private var cachedModelsFetchedAtMs: Long = 0L

    private val failedModels = ConcurrentHashMap<String, Long>()

    /** modelId → time it last passed the tiny probe ("always confirm a model works before using the key"). */
    private val verifiedModels = ConcurrentHashMap<String, Long>()

    private enum class Probe { OK, FAILED, UNAUTHORIZED }

    /**
     * Confirms [modelId] really answers before the real request is spent on it: a 1-token
     * "ping" completion. Results are remembered for [VERIFIED_TTL_MS].
     */
    private suspend fun ensureVerified(apiKey: String, modelId: String): Probe {
        val at = verifiedModels[modelId]
        if (at != null && System.currentTimeMillis() - at < VERIFIED_TTL_MS) return Probe.OK
        val outcome = singleHttpRequest(
            apiKey = apiKey,
            modelId = modelId,
            messages = listOf(NvidiaChatMessage(role = "user", text = "ping")),
            includeImages = false,
            temperature = 0.0,
            maxTokens = 4,
            stream = false,
            onPartialText = {}
        )
        return when {
            outcome.unauthorized -> Probe.UNAUTHORIZED
            outcome.content != null || outcome.errorSummary.startsWith("Empty") -> {
                verifiedModels[modelId] = System.currentTimeMillis()
                Probe.OK
            }
            else -> {
                verifiedModels.remove(modelId)
                Log.w(NVIDIA_TAG, "NVIDIA probe failed for '$modelId' (${outcome.errorSummary}); switching model")
                Probe.FAILED
            }
        }
    }

    /** Finds (and remembers) the first NVIDIA model that passes the probe. Null when none work. */
    suspend fun findWorkingModel(requiresVision: Boolean = false, fast: Boolean = false): String? = withContext(Dispatchers.IO) {
        if (!hasConfiguredKey()) return@withContext null
        val key = apiKeyProvider().trim()
        for (modelId in resolveCandidateModels(requiresVision, fast).take(MAX_MODEL_ATTEMPTS)) {
            when (ensureVerified(key, modelId)) {
                Probe.OK -> { remember(modelId, requiresVision, fast); return@withContext modelId }
                Probe.UNAUTHORIZED -> return@withContext null
                Probe.FAILED -> markModelFailed(modelId)
            }
        }
        null
    }

    /** Verifies the best FAST, DEEP and VISION models in the background so real requests skip the probe. */
    suspend fun warmUp() {
        if (!hasConfiguredKey()) return
        runCatching { fetchAvailableModels() }
        runCatching { findWorkingModel(requiresVision = false, fast = true) }
        runCatching { findWorkingModel(requiresVision = false, fast = false) }
        runCatching { findWorkingModel(requiresVision = true, fast = false) }
    }

    private val stickyByMode = ConcurrentHashMap<String, String>()
    private fun modeKey(vision: Boolean, fast: Boolean) = if (vision) "vision" else if (fast) "fast" else "deep"
    private fun remember(modelId: String, vision: Boolean, fast: Boolean) {
        activeModelId = modelId
        stickyByMode[modeKey(vision, fast)] = modelId
    }

    fun hasConfiguredKey(): Boolean {
        val key = apiKeyProvider().trim()
        return key.isNotBlank() &&
            !key.equals("NVIDIA_API_KEY_DEFAULT_VALUE", ignoreCase = true) &&
            !key.startsWith("YOUR_", ignoreCase = true)
    }

    suspend fun fetchAvailableModels(forceRefresh: Boolean = false): List<String> =
        withContext(Dispatchers.IO) {
            if (!hasConfiguredKey()) return@withContext emptyList()
            val now = System.currentTimeMillis()
            if (!forceRefresh && cachedModels.isNotEmpty() && (now - cachedModelsFetchedAtMs) < MODEL_CACHE_TTL_MS) {
                return@withContext cachedModels
            }

            val key = apiKeyProvider().trim()
            val discovered = runCatching {
                val url = URL("${baseUrl.trimEnd('/')}/models")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "AbsoluteMaginAndroid/1.0")
                }
                try {
                    if (conn.responseCode !in 200..299) {
                        return@runCatching emptyList<String>()
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                    buildList {
                        for (i in 0 until data.length()) {
                            val id = data.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                            if (id.isNotBlank()) add(id)
                        }
                    }.distinct()
                } finally {
                    conn.disconnect()
                }
            }.getOrElse { emptyList() }

            if (discovered.isNotEmpty()) {
                cachedModels = discovered
                cachedModelsFetchedAtMs = now
            }
            cachedModels
        }

    suspend fun streamChatCompletion(
        messages: List<NvidiaChatMessage>,
        requiresVision: Boolean = false,
        temperature: Double = 0.6,
        maxTokens: Int = 1024,
        fast: Boolean = false,
        /** False = never touch the giant (expensive) models — Ultra is for hard tasks only. */
        allowBig: Boolean = true,
        onPartialText: suspend (String) -> Unit
    ): NvidiaChatResult? = withContext(Dispatchers.IO) {
        if (!hasConfiguredKey()) return@withContext null

        val key = apiKeyProvider().trim()
        val candidates = resolveCandidateModels(requiresVision = requiresVision, fast = fast)
            .filter { allowBig && !fast || !isBigModel(it) }
            .ifEmpty { return@withContext null }
        var attempts = 0

        for (modelId in candidates) {
            currentCoroutineContext().ensureActive()
            if (attempts >= MAX_MODEL_ATTEMPTS) break
            attempts++

            when (ensureVerified(key, modelId)) {
                Probe.UNAUTHORIZED -> {
                    Log.w(NVIDIA_TAG, "NVIDIA API key rejected during probe")
                    return@withContext null
                }
                Probe.FAILED -> {
                    markModelFailed(modelId)
                    continue
                }
                Probe.OK -> Unit
            }

            val attempt = executeChatAttempt(
                apiKey = key,
                modelId = modelId,
                messages = messages,
                allowImagePayload = requiresVision,
                temperature = temperature,
                maxTokens = maxTokens,
                preferStreaming = true,
                onPartialText = onPartialText
            )

            when {
                attempt.unauthorized -> {
                    Log.w(NVIDIA_TAG, "NVIDIA API key rejected (HTTP 401/403)")
                    return@withContext null
                }
                attempt.content != null -> {
                    failedModels.remove(modelId)
                    remember(modelId, requiresVision, fast)
                    return@withContext NvidiaChatResult(modelId = modelId, content = attempt.content)
                }
                else -> {
                    markModelFailed(modelId)
                    Log.w(NVIDIA_TAG, "NVIDIA model '$modelId' unavailable (${attempt.errorSummary}), switching...")
                }
            }
        }
        null
    }

    /**
     * One request to one specific model ([preferred] first if the live catalog has it, else the
     * client's own fast ranking). Used by the brain router for MAGIN-X — rate limited there.
     */
    suspend fun chatWithModel(
        preferred: List<String>,
        messages: List<NvidiaChatMessage>,
        temperature: Double = 0.8,
        maxTokens: Int = 120
    ): NvidiaChatResult? = withContext(Dispatchers.IO) {
        if (!hasConfiguredKey()) return@withContext null
        val key = apiKeyProvider().trim()
        val catalog = runCatching { fetchAvailableModels() }.getOrDefault(emptyList())
        val picks = (preferred.filter { it in catalog } + resolveCandidateModels(requiresVision = false, fast = true))
            .distinct().take(3)
        for (modelId in picks) {
            currentCoroutineContext().ensureActive()
            when (ensureVerified(key, modelId)) {
                Probe.UNAUTHORIZED -> return@withContext null
                Probe.FAILED -> { markModelFailed(modelId); continue }
                Probe.OK -> Unit
            }
            val attempt = executeChatAttempt(key, modelId, messages, false, temperature, maxTokens, preferStreaming = false, onPartialText = {})
            if (attempt.unauthorized) return@withContext null
            if (attempt.content != null) return@withContext NvidiaChatResult(modelId, attempt.content)
            markModelFailed(modelId)
        }
        null
    }

    suspend fun completeJson(
        systemPrompt: String,
        userPrompt: String
    ): NvidiaChatResult? = withContext(Dispatchers.IO) {
        if (!hasConfiguredKey()) return@withContext null

        val key = apiKeyProvider().trim()
        val candidates = resolveCandidateModels(requiresVision = false)
        val messages = listOf(
            NvidiaChatMessage(role = "system", text = systemPrompt),
            NvidiaChatMessage(role = "user", text = userPrompt)
        )
        var attempts = 0

        for (modelId in candidates) {
            currentCoroutineContext().ensureActive()
            if (attempts >= MAX_MODEL_ATTEMPTS) break
            attempts++

            when (ensureVerified(key, modelId)) {
                Probe.UNAUTHORIZED -> return@withContext null
                Probe.FAILED -> {
                    markModelFailed(modelId)
                    continue
                }
                Probe.OK -> Unit
            }

            val attempt = executeChatAttempt(
                apiKey = key,
                modelId = modelId,
                messages = messages,
                allowImagePayload = false,
                temperature = 0.25,
                maxTokens = 512,
                preferStreaming = false,
                onPartialText = {}
            )

            when {
                attempt.unauthorized -> return@withContext null
                attempt.content != null -> {
                    failedModels.remove(modelId)
                    activeModelId = modelId
                    return@withContext NvidiaChatResult(modelId = modelId, content = attempt.content)
                }
                else -> markModelFailed(modelId)
            }
        }
        null
    }

    /**
     * Candidate order for a request. Only general-purpose chat / vision models are ever used —
     * specialised NIMs (calibration, safety, retrieval, biology, OCR, …) are filtered out, and the
     * live catalog is ranked by [modelScore] instead of catalog order, so a random niche model can
     * never become MAGIN-X's brain again.
     */
    private suspend fun resolveCandidateModels(requiresVision: Boolean, fast: Boolean = false): List<String> {
        val now = System.currentTimeMillis()
        val liveAll = fetchAvailableModels()
        val liveChat = liveAll.filter { isGeneralChatModel(it) }
        val priority = when {
            requiresVision -> PREFERRED_VISION_MODELS
            fast -> PREFERRED_FAST_MODELS
            else -> PREFERRED_CHAT_MODELS
        }
        val ordered = linkedSetOf<String>()

        // 1. Sticky verified model for this mode (only if it is still a sane choice)
        val sticky = stickyByMode[modeKey(requiresVision, fast)]
        if (!sticky.isNullOrBlank() && isGeneralChatModel(sticky) &&
            (!requiresVision || isLikelyVisionModel(sticky)) &&
            (liveAll.isEmpty() || liveAll.contains(sticky))
        ) ordered.add(sticky)

        // 2. Curated priority list (filtered by the live catalog when we have one)
        priority.forEach { if (liveAll.isEmpty() || liveAll.contains(it)) ordered.add(it) }

        // 3. Everything else in the live catalog that qualifies, best first
        liveChat
            .filter { !requiresVision || isLikelyVisionModel(it) }
            .filter { !fast || !isSlowReasoner(it) }
            .sortedByDescending { modelScore(it, requiresVision, fast) }
            .forEach { ordered.add(it) }

        val nonFailed = ordered.filter { id ->
            val failedAt = failedModels[id]
            failedAt == null || (now - failedAt) > FAILED_MODEL_COOLDOWN_MS
        }
        return if (nonFailed.isNotEmpty()) nonFailed else {
            failedModels.clear()
            ordered.toList()
        }
    }

    private data class AttemptOutcome(
        val content: String? = null,
        val unauthorized: Boolean = false,
        val errorSummary: String = ""
    )

    private suspend fun executeChatAttempt(
        apiKey: String,
        modelId: String,
        messages: List<NvidiaChatMessage>,
        allowImagePayload: Boolean,
        temperature: Double,
        maxTokens: Int,
        preferStreaming: Boolean,
        onPartialText: suspend (String) -> Unit
    ): AttemptOutcome {
        val firstTry = singleHttpRequest(
            apiKey = apiKey,
            modelId = modelId,
            messages = messages,
            includeImages = allowImagePayload && isLikelyVisionModel(modelId),
            temperature = temperature,
            maxTokens = maxTokens,
            stream = preferStreaming,
            onPartialText = onPartialText
        )
        if (firstTry.content != null || firstTry.unauthorized) return firstTry

        // Some NIM models disallow `stream = true`; retry once non-streaming before switching model
        if (preferStreaming && firstTry.errorSummary.startsWith("HTTP 400")) {
            return singleHttpRequest(
                apiKey = apiKey,
                modelId = modelId,
                messages = messages,
                includeImages = allowImagePayload && isLikelyVisionModel(modelId),
                temperature = temperature,
                maxTokens = maxTokens,
                stream = false,
                onPartialText = onPartialText
            )
        }
        return firstTry
    }

    private suspend fun singleHttpRequest(
        apiKey: String,
        modelId: String,
        messages: List<NvidiaChatMessage>,
        includeImages: Boolean,
        temperature: Double,
        maxTokens: Int,
        stream: Boolean,
        onPartialText: suspend (String) -> Unit
    ): AttemptOutcome {
        var conn: HttpURLConnection? = null
        return try {
            val payload = JSONObject().apply {
                put("model", modelId)
                put("temperature", temperature)
                put("max_tokens", maxTokens)
                put("stream", stream)
                // Nemotron 3.x / Omni think silently before answering (content stays null until the
                // reasoning is done). MAGIN-X wants the answer NOW → switch the thinking off.
                if (usesHiddenReasoning(modelId)) {
                    put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
                }
                put("messages", JSONArray().apply {
                    messages.forEach { msg ->
                        put(JSONObject().apply {
                            put("role", msg.role)
                            if (includeImages && !msg.imageBase64Jpeg.isNullOrBlank()) {
                                put("content", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("type", "text")
                                        put("text", msg.text)
                                    })
                                    put(JSONObject().apply {
                                        put("type", "image_url")
                                        put("image_url", JSONObject().apply {
                                            put("url", "data:image/jpeg;base64,${msg.imageBase64Jpeg}")
                                        })
                                    })
                                })
                            } else {
                                put("content", msg.text)
                            }
                        })
                    }
                })
            }

            val url = URL("${baseUrl.trimEnd('/')}/chat/completions")
            // v-2:2 Core Net: per-API budget (NVIDIA). The base URL is user-configurable, so no host block here.
            com.example.core.net.NetGuard.apiFor(url.host)?.let { api ->
                if (!com.example.core.net.NetGuard.take(api)) return AttemptOutcome(errorSummary = "Budget for ${api.wire} is spent for now")
            }
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6_000
                readTimeout = if (maxTokens <= 8) 8_000 else 22_000
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty(
                    "Accept",
                    if (stream) "text/event-stream, application/json" else "application/json"
                )
                setRequestProperty("User-Agent", "AbsoluteMaginAndroid/1.0")
            }

            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            if (code == 401 || code == 403) {
                return AttemptOutcome(unauthorized = true, errorSummary = "HTTP $code")
            }
            if (code !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull().orEmpty().take(180)
                return AttemptOutcome(errorSummary = "HTTP $code $errBody".trim())
            }

            val contentType = conn.contentType.orEmpty().lowercase(Locale.US)
            if (stream && (contentType.contains("event-stream") || contentType.isBlank())) {
                val accumulated = StringBuilder()
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty() || !trimmed.startsWith("data:")) continue
                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") break

                        val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val choices = json.optJSONArray("choices") ?: continue
                        val first = choices.optJSONObject(0) ?: continue
                        val deltaText = first.optJSONObject("delta")?.optString("content").orEmpty()
                        val msgText = first.optJSONObject("message")?.optString("content").orEmpty()
                        val piece = deltaText.ifEmpty { msgText }
                        if (piece.isNotEmpty()) {
                            accumulated.append(piece)
                            onPartialText(accumulated.toString())
                        }
                    }
                }
                val final = accumulated.toString().trim()
                if (final.isNotBlank()) {
                    AttemptOutcome(content = final)
                } else {
                    AttemptOutcome(errorSummary = "Empty stream response")
                }
            } else {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val text = extractCompletionText(body)
                if (!text.isNullOrBlank()) {
                    onPartialText(text)
                    AttemptOutcome(content = text)
                } else {
                    AttemptOutcome(errorSummary = "Empty JSON completion")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AttemptOutcome(errorSummary = e.javaClass.simpleName + ": " + (e.message ?: "error"))
        } finally {
            conn?.disconnect()
        }
    }

    private fun markModelFailed(modelId: String) {
        failedModels[modelId] = System.currentTimeMillis()
        verifiedModels.remove(modelId)
        if (activeModelId == modelId) {
            activeModelId = null
        }
    }

    companion object {
        // Verified live on integrate.api.nvidia.com (Dec 2026). The old Llama 3.x / 4, Gemma 3 27B,
        // Kimi K2, Phi-4 and Nemotron-nano-VL NIMs are end-of-life (HTTP 410) — never ask for them first.

        /** Big, smart models — hard questions, long answers (default order). */
        private val PREFERRED_CHAT_MODELS = listOf(
            "nvidia/nemotron-3-ultra-550b-a55b",     // ~0.5 s first token, answers directly
            "mistralai/mistral-large-4-1t-a52b",
            "z-ai/glm-5.3-flash",
            "minimaxai/minimax-m3.1-flash",
            "stepfun-ai/step-5-preview",
            "nvidia/nemotron-3.5-lightning-30b-a3b",
            "nvidia/nemotron-3.5-bolt-e4b",
            "moonshotai/kimi-k3.1-pro"
        )

        /** Low-latency models — chit-chat, roasts, referee, reply chips. (Never Ultra: it costs.) */
        private val PREFERRED_FAST_MODELS = listOf(
            "nvidia/nemotron-3.5-bolt-e4b",          // ~0.36 s first token, ~0.5 s total
            "z-ai/glm-5.3-flash",
            "minimaxai/minimax-m3.1-flash",
            "nvidia/nemotron-3.5-lightning-30b-a3b"
        )

        /** Multimodal models — images, GIF frame strips, video key frames. */
        private val PREFERRED_VISION_MODELS = listOf(
            "nvidia/nemotron-3.5-super-vl-120b-a12b",
            "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning",
            "mistralai/mistral-large-4-1t-a52b"
        )

        private val EXCLUDED_MODEL_KEYWORDS = listOf(
            "embed", "rerank", "reward", "guard", "shield", "whisper", "tts", "asr",
            "riva", "bge-", "e5-", "deplot", "kosmos", "usdcode", "genmol",
            "corrdiff", "fourcastnet", "alphafold", "esmfold", "diffdock", "nemoretriever",
            "parse", "ocr", "streampetr", "grounding-dino", "clip", "siglip",
            // specialised NIMs that must never act as the chat brain
            "ising", "calibration", "quantum", "cosmos", "safety", "nemoguard", "topic-control",
            "jailbreak", "pii", "translate", "chem", "biolog", "medic", "clinical", "retriever", "audio", "speech",
            "voice", "vista", "maisi", "sdxl", "flux", "diffusion", "molmim", "protein", "evo2",
            "cuopt", "weather", "climate", "earth-2", "detector", "deepfake", "synthetic",
            "changenet", "ocdrnet", "retail", "coder", "starcoder", "codellama", "codegemma",
            "codestral", "-code-", "granite-guardian", "llemma", "mathstral", "solar-"
        )

        /** Families that are real general-purpose assistants. */
        private val GENERAL_FAMILIES = listOf(
            "llama", "qwen", "mistral", "mixtral", "deepseek", "gemma", "phi-", "nemotron", "kimi",
            "gpt-oss", "glm", "minimax", "granite", "yi-", "jamba", "command", "dbrx", "seed-oss", "step-"
        )

        fun isChatCapableModel(modelId: String): Boolean {
            val lower = modelId.lowercase(Locale.US)
            return EXCLUDED_MODEL_KEYWORDS.none { lower.contains(it) }
        }

        /** Chat-capable AND from a known general-assistant family. */
        fun isGeneralChatModel(modelId: String): Boolean {
            val lower = modelId.lowercase(Locale.US)
            return isChatCapableModel(lower) && GENERAL_FAMILIES.any { lower.contains(it) }
        }

        /** Giant, expensive models — only for genuinely hard tasks, within the daily budget. */
        fun isBigModel(modelId: String): Boolean {
            val l = modelId.lowercase(Locale.US)
            if (l.contains("ultra") || l.contains("large") || l.endsWith("-pro") || l.contains("step-5") || l.contains("1t-")) return true
            val size = Regex("(\\d+)b").findAll(l).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 0
            return size >= 200
        }

        private fun isSlowReasoner(modelId: String): Boolean {
            val l = modelId.lowercase(Locale.US)
            return l.contains("-r1") || l.contains("thinking") || l.contains("reason") || l.contains("gpt-oss") ||
                l.contains("qwq") || l.contains("405b") || l.endsWith("-pro")
        }

        /** Heuristic quality/speed score for ranking live-catalog models not in the curated lists. */
        fun modelScore(modelId: String, vision: Boolean, fast: Boolean): Int {
            val l = modelId.lowercase(Locale.US)
            var score = 0
            if (l.contains("instruct") || l.endsWith("-it") || l.contains("chat")) score += 20
            val size = Regex("(\\d+)b").findAll(l).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 20
            score += if (fast) (60 - size.coerceAtMost(60)) else size.coerceAtMost(120) / 2
            if (l.contains("llama-4") || l.contains("llama-3.3") || l.contains("kimi") || l.contains("deepseek-v3")) score += 25
            if (vision && isLikelyVisionModel(l)) score += 40
            if (isSlowReasoner(l)) score -= if (fast) 80 else 5
            if (l.contains("base") && !l.contains("instruct")) score -= 50
            return score
        }

        fun usesHiddenReasoning(modelId: String): Boolean {
            val l = modelId.lowercase(Locale.US)
            return l.contains("nemotron-3") || l.contains("omni") || l.contains("reasoning")
        }

        fun isLikelyVisionModel(modelId: String): Boolean {
            val lower = modelId.lowercase(Locale.US)
            return lower.contains("vision") ||
                lower.contains("omni") ||
                lower.contains("vlm") ||
                lower.contains("-vl") ||
                lower.contains("multimodal") ||
                lower.contains("llama-4") ||
                lower.contains("gemma-3-") && !lower.contains("gemma-3-1b") ||
                lower.contains("mistral-medium-3") ||
                lower.contains("pixtral") ||
                lower.contains("neva") ||
                lower.contains("vila") ||
                lower.contains("paligemma")
        }

        fun extractCompletionText(rawJson: String): String? {
            return runCatching {
                val root = JSONObject(rawJson)
                val choices = root.optJSONArray("choices") ?: return null
                val first = choices.optJSONObject(0) ?: return null
                first.optJSONObject("message")?.optString("content")?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: first.optString("text").trim().takeIf { it.isNotBlank() }
            }.getOrNull()
        }

        fun encodeBitmapToBase64Jpeg(bitmap: Bitmap, quality: Int = 80): String? {
            return runCatching {
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                }
            }.getOrNull()
        }

        fun formatModelLabel(modelId: String): String {
            val short = modelId.substringAfterLast('/').ifBlank { modelId }
            return short
                .replace("-instruct", "", ignoreCase = true)
                .replace('-', ' ')
                .split(' ')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part ->
                    part.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
                    }
                }
                .take(32)
        }
    }
}
