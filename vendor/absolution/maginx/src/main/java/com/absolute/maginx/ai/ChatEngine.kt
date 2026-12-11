package com.absolute.maginx.ai

import android.util.Log
import com.absolute.maginx.plugins.PJson
import com.absolute.maginx.plugins.ToolCall
import com.absolute.maginx.plugins.ToolText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** One OpenAI-compatible chat endpoint. [keyName] = BuildConfig / Settings key it needs (null = keyless). */
data class Gateway(
    val id: String,
    val label: String,
    val url: String,
    val keyName: String?,
    val models: List<String>,
    val deepModels: List<String> = emptyList(),
    val vision: List<String> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    /** Keyless gateways that still want *some* bearer. */
    val anonymousBearer: String? = null,
    /** OpenRouter-style `reasoning: {enabled:false}` for thinking models in fast mode. */
    val openRouterStyle: Boolean = false,
    val maxTokens: Int? = null,
    /** Extra values the gateway needs besides [keyName]; each may appear in [url] as {NAME} (e.g. an account id). */
    val needs: List<String> = emptyList()
)

/** The free fallback chain: GrexLabs → … → Pollinations (only engines that passed the 5 Dec test). */
object Gateways {
    // Tested 5 Dec 2026 (tools/engine_test.py, same calls as the app) and only the engines that answered are kept.
    // Removed then: Gemini (key rejected), Runcrate (key revoked), Cloudflare AI (free allowance used up, QwQ retired),
    // Hugging Face (needs paid credits), LLM7 (free allowance reached), Plugsky (no key), G4F proxies (need credits).
    val all: List<Gateway> = listOf(
        Gateway(
            id = "grexlabs", label = "GrexLabs",
            url = "https://api.grexlabs.in/v1/chat/completions",
            keyName = null, anonymousBearer = "anonymous",
            models = listOf("auto:free"),
            deepModels = listOf("nvidia/nemotron-3-ultra-550b-a55b:free", "auto:free"),
            vision = listOf("auto:free")
        ),
        Gateway(
            id = "groq", label = "Groq",
            url = "https://api.groq.com/openai/v1/chat/completions",
            keyName = "GROQ_API_KEY",
            models = listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b")
        ),
        Gateway(
            id = "openrouter", label = "OpenRouter",
            url = "https://openrouter.ai/api/v1/chat/completions",
            keyName = "OPENROUTER_API_KEY",
            models = listOf("nvidia/nemotron-3-ultra-550b-a55b:free", "google/gemma-4-31b-it:free"),
            openRouterStyle = true
        ),
        Gateway(
            id = "kilo", label = "Kilo",
            url = "https://api.kilo.ai/api/openrouter/chat/completions",
            keyName = null,
            models = listOf("kilo-auto/free", "nvidia/nemotron-3.5-lightning:free"),
            deepModels = listOf("nvidia/nemotron-3-ultra-550b-a55b:free", "kilo-auto/free"),
            vision = listOf("nvidia/nemotron-3.5-super-vl:free", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free"),
            headers = mapOf("HTTP-Referer" to "https://kilocode.ai", "X-Title" to "Kilo Code"),
            openRouterStyle = true
        ),
        // Kilo's newer free-pool gateway (no key, no card): a second door in case the path above is busy.
        Gateway(
            id = "kilogw", label = "Kilo Gateway",
            url = "https://api.kilo.ai/api/gateway/chat/completions",
            keyName = null,
            models = listOf("kilo-auto/free"),
            deepModels = listOf("kilo-auto/free"),
            headers = mapOf("HTTP-Referer" to "https://kilocode.ai", "X-Title" to "Kilo Code"),
            openRouterStyle = true
        ),
        // The owner's own 9Router (github.com/decolua/9router): an OpenAI-compatible router running on the phone
        // (Termux, 127.0.0.1:20128) or on a PC reached over Tailscale. Address, key and model are set in Connect.
        Gateway(
            id = "ninerouter", label = "9Router",
            url = "{NINEROUTER_URL}/chat/completions",
            keyName = "NINEROUTER_API_KEY",
            needs = listOf("NINEROUTER_URL", "NINEROUTER_MODEL"),
            models = listOf("{NINEROUTER_MODEL}"),
            vision = listOf("{NINEROUTER_MODEL}")
        ),
        Gateway(
            id = "pollinations", label = "Pollinations",
            url = "https://text.pollinations.ai/openai/chat/completions",
            keyName = null,
            models = listOf("openai-fast", "openai")
        )
    )

    fun byId(id: String): Gateway? = every().firstOrNull { it.id == id }

    /** Your own router (9Router) answers first in Auto once it is set up. */
    const val OWN_ROUTER = "ninerouter"

    /**
     * MAGIN X cloud: the owner's engines behind one endpoint (supabase/functions/maginx-llm), switched on from the Owner
     * Console. The phone only knows the public name "magin-x"; which engines answer is decided on the server.
     * Null until the remote config says the cloud is on (see MxViewModel.syncRemote).
     */
    const val CLOUD = "maginx"
    @Volatile var cloud: Gateway? = null

    fun cloudGateway(supabaseUrl: String, publishableKey: String, install: String, vision: Boolean): Gateway? {
        val base = supabaseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://") || publishableKey.isBlank()) return null
        return Gateway(
            id = CLOUD, label = "MAGIN X",
            url = "$base/functions/v1/maginx-llm/chat/completions",
            keyName = null,
            models = listOf("magin-x"),
            deepModels = listOf("magin-x-deep"),
            vision = if (vision) listOf("magin-x") else emptyList(),
            headers = mapOf("apikey" to publishableKey, "x-mx-install" to install)
        )
    }

    /** Every engine the phone may use right now: the cloud (when on) + the built-in chain. */
    fun every(): List<Gateway> = listOfNotNull(cloud) + all

    /** The engine names users may see: never a provider or model, only these. */
    fun publicLabel(id: String): String = when (id) {
        "auto" -> "Auto"
        CLOUD -> "MAGIN X cloud"
        OWN_ROUTER -> "Your router"
        else -> "Auto"
    }

    /**
     * Turns whatever the user pasted ("127.0.0.1:20128", "http://localhost:20128/v1/", ".../v1/chat/completions")
     * into an OpenAI base URL ending in /v1. Pure (unit-tested).
     */
    fun routerBase(raw: String): String {
        var u = raw.trim().trimEnd('/')
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) u = "http://$u"
        u = u.removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')
        if (!u.endsWith("/v1")) u += "/v1"
        return u
    }
}

class ChatEngine(private val keyOf: (String) -> String) {

    /**
     * One chat message. Plugin tool calling adds: [toolCalls] on an assistant turn, and role "tool" messages that carry
     * [toolCallId] / [toolName]. [gatewayId] = which engine wrote an assistant turn (provider extras such as Gemini's
     * thought signatures are only sent back to that same engine).
     */
    data class Msg(
        val role: String,
        val content: String,
        val imagesB64: List<String> = emptyList(),
        val toolCalls: List<ToolCall> = emptyList(),
        val toolCallId: String? = null,
        val toolName: String? = null,
        val gatewayId: String? = null
    )

    data class Result(
        val text: String,
        val reasoning: String,
        val via: String,
        val ms: Long,
        /** Non-empty = the model wants these plugin tools run before it answers. */
        val toolCalls: List<ToolCall> = emptyList(),
        val gatewayId: String = "",
        val model: String = "",
        /** True = the engine went quiet mid-answer and [text] is what arrived before it stopped. */
        val partial: Boolean = false
    )

    /** What one streamed attempt produced ([cut] = the stream stalled or broke after real text arrived). */
    private data class Out(val text: String, val thinking: String, val calls: List<ToolCall>, val cut: Boolean = false)

    /** Engines that answered "400" to a request with native tools: they get the <tool_call> text protocol instead. */
    private val noNativeTools: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val json = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val benchedUntil = ConcurrentHashMap<String, Long>()

    fun ready(g: Gateway): Boolean =
        (g.keyName == null || keyOf(g.keyName).isNotBlank()) && g.needs.all { keyOf(it).isNotBlank() }

    private fun urlOf(g: Gateway): String = g.needs.fold(g.url) { u, n ->
        u.replace("{$n}", if (n.endsWith("_URL")) Gateways.routerBase(keyOf(n)) else keyOf(n))
    }

    /** Model ids with {NAME} placeholders filled from settings (the router's model is the user's choice). */
    private fun resolve(models: List<String>): List<String> = models.map { m ->
        Regex("""\{([A-Z0-9_]+)\}""").replace(m) { r -> keyOf(r.groupValues[1]).trim() }
    }.filter { it.isNotBlank() && !it.contains('{') }

    /** The (gateway, model) pairs to try, first model of every gateway before any second model. */
    fun candidates(pinned: String, deep: Boolean, vision: Boolean, prefer: Pair<String, String>? = null): List<Pair<Gateway, String>> {
        // [prefer] = (gateway, model) that started a tool-calling turn: keep the follow-up rounds on it.
        val ready = Gateways.every().filter { ready(it) && (pinned == "auto" || it.id == pinned) }
            .sortedBy { if (it.id == prefer?.first) 0 else if (it.id == Gateways.OWN_ROUTER) 1 else if (it.id == Gateways.CLOUD) 2 else 3 }
        val now = System.currentTimeMillis()
        val fresh = ready.filter { (benchedUntil[it.id] ?: 0L) < now }
        val order = fresh + ready.filter { it !in fresh }
        val lists = order.map { g ->
            g to resolve(
                when {
                    vision -> g.vision
                    deep -> g.deepModels.ifEmpty { g.models }
                    else -> g.models
                }
            ).let { ms -> if (prefer != null && g.id == prefer.first && prefer.second in ms) listOf(prefer.second) + (ms - prefer.second) else ms }
        }.filter { it.second.isNotEmpty() }
        val out = mutableListOf<Pair<Gateway, String>>()
        val depth = lists.maxOfOrNull { it.second.size } ?: 0
        for (i in 0 until depth) lists.forEach { (g, ms) -> if (i < ms.size) out += g to ms[i] }
        return out
    }

    /**
     * Races the engines: starts the first one, and if it hasn't produced a token after [HEDGE_MS] (or fails),
     * starts the next one too. The first engine to stream a token wins; the others are cancelled.
     * Each attempt must produce its first token within [FIRST_TOKEN_MS]. [onDelta] gets (answer, thinking) so far.
     */
    suspend fun complete(
        messages: List<Msg>,
        temperature: Double,
        pinned: String,
        deep: Boolean,
        /** OpenAI "tools" entries from the installed plugins (empty = plain chat). */
        tools: List<Map<String, Any?>> = emptyList(),
        /** Tool list + <tool_call> format, added to the system prompt only for engines without native tool calling. */
        toolPrompt: String = "",
        prefer: Pair<String, String>? = null,
        /** Pace: start the next engine after this long without a first word (Pace.hedgeMs). */
        hedgeMs: Long = HEDGE_MS,
        /** "gatewayId/model" pairs to skip (e.g. an engine that just gave a canned refusal). */
        avoid: Set<String> = emptySet(),
        /** max_tokens override for this turn (a creative turn wants room for a long story). */
        tokens: Int? = null,
        onDelta: (String, String) -> Unit
    ): Result? {
        val vision = messages.any { it.imagesB64.isNotEmpty() }
        val cands = candidates(pinned, deep, vision, prefer).filter { (g, m) -> "${g.id}/$m" !in avoid }.take(14)
        if (cands.isEmpty()) return null
        val started = System.currentTimeMillis()
        // Remember everything shown so far: whatever happens next, text the user already saw is never thrown away.
        var seenText = ""
        var seenThinking = ""
        val first = withTimeoutOrNull(TOTAL_MS) {
            race(cands, messages, temperature, deep, tools, toolPrompt, hedgeMs, tokens) { a, t -> seenText = a; seenThinking = t; onDelta(a, t) }
        } ?: return seenText.takeIf { it.isNotBlank() }?.let {
            Result(it, seenThinking, "partial answer", System.currentTimeMillis() - started, partial = true)
        }
        // Tool rounds are short and re-planned by PluginAgent anyway; only a plain answer is continued.
        if (!first.partial || tools.isNotEmpty() || first.toolCalls.isNotEmpty()) return first
        // The engine went quiet mid-answer: other engines pick up from the exact cut and the pieces are stitched,
        // so the reply reads as one answer instead of freezing on half a word.
        var text = first.text
        var last = first
        val skip = avoid.toMutableSet()
        for (round in 0 until MAX_CONTINUES) {
            skip += "${last.gatewayId}/${last.model}"
            val more = candidates(pinned, deep, vision, null).filter { (g, m) -> "${g.id}/$m" !in skip }.take(10)
            if (more.isEmpty()) break
            val base = text
            var piece = ""
            val ask = messages + Msg("assistant", base) + Msg("user", CONTINUE_PROMPT)
            val next = withTimeoutOrNull(CONTINUE_MS) {
                race(more, ask, temperature, deep, emptyList(), "", hedgeMs, tokens) { a, t ->
                    piece = a
                    onDelta(stitchAnswer(base, a), t.ifBlank { first.reasoning })
                }
            }
            val got = next?.text ?: piece
            if (got.isBlank()) break
            text = stitchAnswer(base, got)
            if (next != null && !next.partial) {
                return Result(text, first.reasoning, "${first.via} → ${next.via}", System.currentTimeMillis() - started, emptyList(), next.gatewayId, next.model)
            }
            last = next ?: last
        }
        return first.copy(text = text, ms = System.currentTimeMillis() - started)
    }

    private suspend fun race(
        cands: List<Pair<Gateway, String>>,
        messages: List<Msg>,
        temperature: Double,
        deep: Boolean,
        tools: List<Map<String, Any?>>,
        toolPrompt: String,
        hedgeMs: Long,
        tokens: Int?,
        onDelta: (String, String) -> Unit
    ): Result? = coroutineScope {
        val winner = AtomicInteger(-1)
        val events = Channel<Int>(Channel.UNLIMITED)
        val outcome = CompletableDeferred<Result?>()
        val attempts = ArrayList<Job>()
        val firstTokenMs = if (deep) FIRST_TOKEN_DEEP_MS else FIRST_TOKEN_MS
        val driver = launch {
            // ChatGPT-instant: the two fastest lanes start AT THE SAME TIME - a dead first engine no longer
            // burns the whole hedge before engine 2 even begins (that was a 7 s "hello"). From the third
            // candidate on, the old cadence applies: next engine after hedgeMs or a failure.
            val headStart = if (deep) 1 else 2
            for ((i, c) in cands.withIndex()) {
                if (i >= headStart) {
                    // An engine is answering: wait. If it then fails (no text at all), the race goes on with the next ones
                    // instead of giving up with "All free AI engines are busy".
                    while (winner.get() >= 0 && !outcome.isCompleted) events.receive()
                    if (outcome.isCompleted) break
                    withTimeoutOrNull(hedgeMs) { events.receive() }
                }
                val (g, model) = c
                attempts += launch {
                    val started = System.currentTimeMillis()
                    val signal = CompletableDeferred<Unit>()
                    val work = async {
                        try {
                            stream(g, model, messages, temperature, deep, tools, toolPrompt, tokens) { a, t, calling ->
                                // In fast mode (!deep), internal chain-of-thought alone must NEVER lock `winner` and
                                // cancel an engine that starts streaming visible words 200ms later (prevents 18s–98s think stalls).
                                if (a.isNotEmpty() || calling || (deep && t.isNotEmpty())) {
                                    winner.compareAndSet(-1, i)
                                    signal.complete(Unit)
                                } else if (t.isNotEmpty()) {
                                    signal.complete(Unit)
                                }
                                val w = winner.get()
                                if (w == i) onDelta(a, t)
                                else if (w >= 0) throw CancellationException("another engine answered first")
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.d(TAG, "${g.id}/$model failed: ${e.message}")
                            null
                        } finally {
                            signal.complete(Unit)
                        }
                    }
                    val inTime = withTimeoutOrNull(firstTokenMs) { signal.await(); true } ?: false
                    if (!inTime) work.cancel()
                    val out = if (inTime) work.await() else null
                    if (out != null && (out.text.isNotBlank() || out.calls.isNotEmpty()) && winner.get() == i) {
                        outcome.complete(Result(out.text, out.thinking, "${g.label} · $model", System.currentTimeMillis() - started, out.calls, g.id, model, partial = out.cut))
                        if (out.cut) benchedUntil[g.id] = System.currentTimeMillis() + 45_000L
                    } else {
                        winner.compareAndSet(i, -1)
                        benchedUntil[g.id] = System.currentTimeMillis() + 45_000L
                        events.trySend(i)
                    }
                }
                withTimeoutOrNull(hedgeMs) { events.receive() }
            }
            attempts.joinAll()
            outcome.complete(null)
        }
        val r = outcome.await()
        driver.cancel()
        attempts.forEach { it.cancel() }
        r
    }

    /** Quick health check for the Engine Status screen: (ok, milliseconds). */
    suspend fun ping(g: Gateway): Pair<Boolean, Long> {
        val model = resolve(g.models).firstOrNull() ?: return false to 0L
        val started = System.currentTimeMillis()
        val out = withTimeoutOrNull(25_000L) {
            runCatching {
                stream(g, model, listOf(Msg("system", "Reply with the single word OK."), Msg("user", "ping")), 0.0, false, emptyList(), "") { _, _, _ -> }
            }.getOrNull()
        }
        val ok = out != null && (out.text.isNotBlank() || out.thinking.isNotBlank())
        return ok to (System.currentTimeMillis() - started)
    }

    /** Model ids a router offers (GET /v1/models), or an error message. For the 9Router setup dialog. */
    suspend fun listModels(rawUrl: String, key: String): Pair<List<String>, String?> = withContext(Dispatchers.IO) {
        val base = Gateways.routerBase(rawUrl)
        if (base.isEmpty()) return@withContext emptyList<String>() to "Enter the router address first."
        runCatching {
            val rb = Request.Builder().url("$base/models").header("User-Agent", "MAGIN-X/1.3 (Android)")
            if (key.isNotBlank()) rb.header("Authorization", "Bearer ${key.trim()}")
            client.newCall(rb.build()).execute().use { r ->
                val body = r.body?.string().orEmpty()
                when {
                    r.code == 401 || r.code == 403 -> emptyList<String>() to "The router rejected the API key (HTTP ${r.code})."
                    !r.isSuccessful -> emptyList<String>() to "The router answered HTTP ${r.code}."
                    else -> {
                        val arr = JSONObject(body).optJSONArray("data") ?: JSONArray()
                        val ids = (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() } }
                        ids to (if (ids.isEmpty()) "Connected, but the router lists no models. Connect a provider in its dashboard." else null)
                    }
                }
            }
        }.getOrElse { e ->
            emptyList<String>() to when (e) {
                is java.net.ConnectException -> "Can't reach $base. Is 9Router running? (On the phone: start it in Termux.)"
                is java.net.UnknownHostException -> "Unknown host in $base."
                else -> "Couldn't connect: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    /**
     * Native mode: tool calls go out as `tool_calls` + role "tool" messages. Plain mode (engine can't do tools, or the
     * calls came from the <tool_call> text protocol): the same turns are written as text so any model can follow them.
     */
    private fun wireMessages(messages: List<Msg>, g: Gateway, plain: Boolean, toolPrompt: String): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        val pendingResults = StringBuilder()
        fun flushResults() {
            if (pendingResults.isNotEmpty()) {
                out += JSONObject().put("role", "user").put("content", pendingResults.toString().trim() + "\n\nUse these results to continue.")
                pendingResults.setLength(0)
            }
        }
        val textCallIds = messages.flatMap { m -> m.toolCalls.filter { !it.native || plain }.map { it.id } }.toSet()
        for (m in messages) {
            if (m.role == "tool") {
                if (plain || m.toolCallId in textCallIds) {
                    pendingResults.append("<tool_result name=\"").append(m.toolName.orEmpty()).append("\">\n").append(m.content).append("\n</tool_result>\n")
                } else {
                    out += JSONObject().put("role", "tool").put("tool_call_id", m.toolCallId.orEmpty()).put("content", m.content)
                }
                continue
            }
            flushResults()
            if (m.role == "assistant" && m.toolCalls.isNotEmpty()) {
                val asText = plain || m.toolCalls.any { !it.native }
                if (asText) {
                    val blocks = m.toolCalls.joinToString("\n") { c ->
                        "<tool_call>" + PJson.str(mapOf("name" to c.name, "arguments" to (PJson.parseOrNull(c.arguments) ?: emptyMap<String, Any?>()))) + "</tool_call>"
                    }
                    out += JSONObject().put("role", "assistant").put("content", (m.content.trim() + "\n" + blocks).trim())
                } else {
                    out += JSONObject().put("role", "assistant").put("content", m.content).put("tool_calls", JSONArray().apply {
                        m.toolCalls.forEach { c ->
                            val o = JSONObject().put("id", c.id).put("type", "function")
                                .put("function", JSONObject().put("name", c.name).put("arguments", c.arguments.ifBlank { "{}" }))
                            if (c.extra != null && m.gatewayId == g.id) runCatching { o.put("extra_content", JSONObject(c.extra)) }
                            put(o)
                        }
                    })
                }
                continue
            }
            val o = JSONObject().put("role", m.role)
            val text = if (m.role == "system" && plain && toolPrompt.isNotBlank()) m.content + "\n\n" + toolPrompt else m.content
            if (m.imagesB64.isEmpty()) {
                o.put("content", text)
            } else {
                o.put("content", JSONArray().apply {
                    put(JSONObject().put("type", "text").put("text", text))
                    m.imagesB64.forEach { b64 ->
                        put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
                    }
                })
            }
            out += o
        }
        flushResults()
        return out
    }

    private fun payload(
        model: String, messages: List<Msg>, temperature: Double, g: Gateway, deep: Boolean,
        tools: List<Map<String, Any?>> = emptyList(), plain: Boolean = false, toolPrompt: String = "",
        maxTokens: Int? = null
    ): String =
        JSONObject().apply {
            put("model", model)
            if (tools.isNotEmpty() || plain || messages.any { it.toolCalls.isNotEmpty() || it.role == "tool" }) {
                put("messages", JSONArray().apply { wireMessages(messages, g, plain, toolPrompt).forEach { put(it) } })
                if (tools.isNotEmpty() && !plain) {
                    put("tools", JSONArray(PJson.str(tools)))
                    put("tool_choice", "auto")
                }
            } else put("messages", JSONArray().apply {
                messages.forEach { m ->
                    val o = JSONObject().put("role", m.role)
                    if (m.imagesB64.isEmpty()) {
                        o.put("content", m.content)
                    } else {
                        o.put("content", JSONArray().apply {
                            put(JSONObject().put("type", "text").put("text", m.content))
                            m.imagesB64.forEach { b64 ->
                                put(
                                    JSONObject().put("type", "image_url")
                                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
                                )
                            }
                        })
                    }
                    put(o)
                }
            })
            put("temperature", temperature)
            put("stream", true)
            (maxTokens ?: g.maxTokens)?.let { put("max_tokens", it) }
            if (g.openRouterStyle && !deep) put("reasoning", JSONObject().put("enabled", false))
            if (g.id == "groq" && !deep && model.startsWith("openai/gpt-oss")) put("reasoning_effort", "low")
        }.toString()

    private suspend fun stream(
        g: Gateway,
        model: String,
        messages: List<Msg>,
        temperature: Double,
        deep: Boolean,
        tools: List<Map<String, Any?>>,
        toolPrompt: String,
        maxTokens: Int? = null,
        onDelta: (String, String, Boolean) -> Unit
    ): Out? = withContext(Dispatchers.IO) {
        val known = tools.mapNotNull { (it["function"] as? Map<*, *>)?.get("name") as? String }.toSet()
        // A tool-calling attempt that the engine rejects (HTTP 400/422) is retried once with the text protocol.
        for (attempt in 0..1) {
            val native = tools.isNotEmpty() && g.id !in noNativeTools
            val plain = tools.isNotEmpty() && !native
            val body = payload(model, messages, temperature, g, deep, if (native) tools else emptyList(), plain, toolPrompt, maxTokens)
            val key = g.keyName?.let { keyOf(it) }.orEmpty()
            val rb = Request.Builder()
                .url(urlOf(g))
                .header("User-Agent", "MAGIN-X/1.0 (Android)")
                .header("Accept", "text/event-stream, application/json")
                .post(body.toRequestBody(json))
            g.headers.forEach { (k, v) -> rb.header(k, v) }
            when {
                key.isNotBlank() -> rb.header("Authorization", "Bearer $key")
                g.anonymousBearer != null -> rb.header("Authorization", "Bearer ${g.anonymousBearer}")
            }
            val call = client.newCall(rb.build())
            val handle = currentCoroutineContext().job.invokeOnCompletion { runCatching { call.cancel() } }
            // Stall watchdog: once words are flowing, a stream that goes silent for [STALL_MS] is closed, and the
            // words so far are kept (the caller continues them on another engine) instead of waiting 30 s for
            // the socket to time out and then losing everything.
            val lastLine = java.util.concurrent.atomic.AtomicLong(0L)
            val stallMs = if (deep) STALL_DEEP_MS else STALL_MS
            val dog = launch {
                while (isActive) {
                    delay(1_000L)
                    val seen = lastLine.get()
                    if (seen > 0L && System.currentTimeMillis() - seen > stallMs) {
                        Log.d(TAG, "${g.id}/$model stalled for ${stallMs / 1000}s mid-answer")
                        runCatching { call.cancel() }
                        break
                    }
                }
            }
            try {
                call.execute().use { r ->
                    if (!r.isSuccessful) {
                        Log.d(TAG, "${g.id}/$model HTTP ${r.code}")
                        if (native && attempt == 0 && r.code in setOf(400, 422)) {
                            noNativeTools += g.id
                            return@use null
                        }
                        return@withContext null
                    }
                    val source = r.body?.source() ?: return@withContext null
                    val type = r.header("Content-Type").orEmpty()
                    if (!type.contains("event-stream")) {
                        val raw = source.readUtf8()
                        val msg = runCatching {
                            JSONObject(raw).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                        }.getOrNull()
                        val content = msg?.optString("content")?.takeIf { it != "null" }.orEmpty()
                        val reasoning = msg?.optString("reasoning_content")?.takeIf { it != "null" }.orEmpty()
                        val calls = ArrayList<ToolCall>()
                        msg?.optJSONArray("tool_calls")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                val c = arr.optJSONObject(i) ?: continue
                                val f = c.optJSONObject("function") ?: continue
                                val name = f.optString("name").takeIf { it.isNotBlank() } ?: continue
                                calls += ToolCall(
                                    c.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: "call_${i + 1}_${System.nanoTime() % 100000}",
                                    name, f.optString("arguments").takeIf { it != "null" }.orEmpty(), c.optJSONObject("extra_content")?.toString()
                                )
                            }
                        }
                        return@withContext finish(content, reasoning, calls, known, onDelta)
                    }
                    val answer = StringBuilder()
                    val thinking = StringBuilder()
                    // Streamed tool calls arrive in pieces, keyed by index: id + name first, then argument fragments.
                    val ids = HashMap<Int, String>()
                    val names = HashMap<Int, String>()
                    val argsOf = HashMap<Int, StringBuilder>()
                    val extras = HashMap<Int, String>()
                    var lastEmit = 0L
                    var cut = false
                    while (true) {
                        val line = try {
                            source.readUtf8Line()
                        } catch (e: IOException) {
                            // Stalled (watchdog) or the connection dropped: keep the words that already arrived.
                            if (!currentCoroutineContext().isActive || names.isNotEmpty() || visible(PromptBuilder.splitThink(answer.toString()).first).isBlank()) throw e
                            cut = true
                            null
                        } ?: break
                        if (thinking.isNotEmpty() || answer.isNotEmpty()) lastLine.set(System.currentTimeMillis())
                        val t = line.trim()
                        if (!t.startsWith("data:")) continue
                        val data = t.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        if (data.isEmpty()) continue
                        val delta = runCatching {
                            JSONObject(data).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                        }.getOrNull() ?: continue
                        delta.optString("content").takeIf { it.isNotEmpty() && it != "null" }?.let { answer.append(it) }
                        (delta.optString("reasoning_content").takeIf { it.isNotEmpty() && it != "null" }
                            ?: delta.optString("reasoning").takeIf { it.isNotEmpty() && it != "null" })
                            ?.let { thinking.append(it) }
                        var newCall = false
                        delta.optJSONArray("tool_calls")?.let { arr ->
                            for (k in 0 until arr.length()) {
                                val c = arr.optJSONObject(k) ?: continue
                                val idx = if (c.has("index")) c.optInt("index", k) else names.size + k
                                c.optString("id").takeIf { it.isNotBlank() && it != "null" }?.let { ids[idx] = it }
                                c.optJSONObject("extra_content")?.let { extras[idx] = it.toString() }
                                val f = c.optJSONObject("function") ?: continue
                                f.optString("name").takeIf { it.isNotBlank() && it != "null" }?.let { if (names.put(idx, it) == null) newCall = true }
                                f.optString("arguments").takeIf { it.isNotEmpty() && it != "null" }?.let { argsOf.getOrPut(idx) { StringBuilder() }.append(it) }
                            }
                        }
                        val now = System.currentTimeMillis()
                        if (lastLine.get() == 0L && (thinking.isNotEmpty() || answer.isNotEmpty())) lastLine.set(now)
                        if (newCall || now - lastEmit > 40) {
                            lastEmit = now
                            val split = PromptBuilder.splitThink(answer.toString())
                            val th = (thinking.toString() + split.second).trim()
                            withContext(Dispatchers.Main) { onDelta(visible(split.first), th, names.isNotEmpty()) }
                        }
                    }
                    val calls = names.keys.sorted().map { idx ->
                        ToolCall(ids[idx] ?: "call_${idx + 1}_${System.nanoTime() % 100000}", names[idx]!!, argsOf[idx]?.toString().orEmpty(), extras[idx])
                    }
                    val split = PromptBuilder.splitThink(answer.toString())
                    val th = (thinking.toString() + split.second).trim()
                    finish(split.first, th, calls, known, onDelta).let { if (cut) it.copy(text = visible(it.text), cut = true) else it }
                }?.let { return@withContext it }
            } finally {
                dog.cancel()
                handle.dispose()
            }
        }
        null
    }

    /** Hides a <tool_call> block while it streams in (it's for the app, not the user). */
    private fun visible(text: String): String = text.substringBefore("<tool_call>").substringBefore("```tool_call")

    /** Final emit; also picks up <tool_call> text-protocol calls when the engine didn't make native ones. */
    private suspend fun finish(
        text: String, thinking: String, calls: List<ToolCall>, known: Set<String>, onDelta: (String, String, Boolean) -> Unit
    ): Out {
        var answer = text
        var all = calls
        if (all.isEmpty() && known.isNotEmpty() && (text.contains("<tool_call>") || text.contains("```tool_call"))) {
            val (clean, parsed) = ToolText.parse(text, known)
            if (parsed.isNotEmpty()) { answer = clean; all = parsed }
        }
        withContext(Dispatchers.Main) { onDelta(visible(answer), thinking, all.isNotEmpty()) }
        return Out(answer, thinking, all)
    }

    private companion object {
        const val TAG = "MaginX"
        const val HEDGE_MS = 3_000L
        const val FIRST_TOKEN_MS = 25_000L
        const val FIRST_TOKEN_DEEP_MS = 60_000L
        const val TOTAL_MS = 150_000L
        /** Silence mid-answer before the stream is treated as stalled (deep/thinking models get longer). */
        const val STALL_MS = 6_500L
        const val STALL_DEEP_MS = 18_000L
        /** How many times a cut-off answer may be continued on another engine, and how long each try may take. */
        const val MAX_CONTINUES = 2
        const val CONTINUE_MS = 90_000L
        const val CONTINUE_PROMPT = "Your previous message was cut off mid-way by a network error. Continue it EXACTLY from " +
            "the last character, as if nothing happened: no greeting, no recap, no apology, do not repeat what is already written, " +
            "keep the same language, format and tone. If it stopped mid-word, finish that word first."
    }
}

/**
 * Joins an answer that was cut off with its continuation. Engines often repeat the last few words before going
 * on; that overlap (12+ characters) is dropped so nothing appears twice.
 */
internal fun stitchAnswer(base: String, more: String): String {
    if (more.isEmpty()) return base
    val tail = base.takeLast(240)
    var cut = 0
    for (k in minOf(tail.length, more.length) downTo 12) {
        if (tail.endsWith(more.substring(0, k))) { cut = k; break }
    }
    return base + more.substring(cut)
}
