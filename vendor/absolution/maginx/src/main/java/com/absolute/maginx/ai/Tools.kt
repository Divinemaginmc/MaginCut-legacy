package com.absolute.maginx.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.absolute.maginx.data.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

/**
 * Free, keyless web search: live DuckDuckGo web results (the HTML endpoint), DuckDuckGo Instant Answers,
 * Wikipedia full-text search, Tavily (keyless mode) and Context.dev. If one refuses, the others still answer.
 */
object WebSearch {
    private val tagRx = Regex("<[^>]+>")
    private val resultRx = Regex(
        "<a[^>]+class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>.*?class=\"result__snippet\"[^>]*>(.*?)</(?:a|td|div)>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    private fun unhtml(s: String): String = s.replace(tagRx, "")
        .replace("&quot;", "\"").replace("&#x27;", "'").replace("&#39;", "'").replace("&amp;", "&")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()

    /** DuckDuckGo wraps links as //duckduckgo.com/l/?uddg=<real url>&rut=…; returns the real URL. */
    fun realUrl(href: String): String {
        val i = href.indexOf("uddg=")
        if (i < 0) return if (href.startsWith("//")) "https:$href" else href
        val raw = href.substring(i + 5).substringBefore('&')
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    }

    /** Parses DuckDuckGo HTML results into sources (ads skipped). Pure, unit-tested. */
    fun parseDdgHtml(html: String, max: Int = 6): List<Source> = resultRx.findAll(html)
        .map { m -> Source(unhtml(m.groupValues[2]).take(90), realUrl(m.groupValues[1]), unhtml(m.groupValues[3])) }
        .filter { it.url.startsWith("http") && !it.url.contains("duckduckgo.com/y.js") && it.title.isNotBlank() }
        .distinctBy { it.url }
        .take(max)
        .toList()

    /** JSON POST helper for the keyless search APIs; null on any failure. */
    private fun postJson(url: String, body: JSONObject, headers: Map<String, String> = emptyMap()): JSONObject? = runCatching {
        val b = Request.Builder().url(url).header("User-Agent", "MAGIN-X/1.2 (Android)")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        headers.forEach { (k, v) -> b.header(k, v) }
        http.newCall(b.build()).execute().use { r -> if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null }
    }.getOrNull()

    /** Tavily web search in keyless mode (no account): ranked results plus a short answer. */
    fun tavily(query: String): List<Source> {
        val o = postJson("https://api.tavily.com/search", JSONObject().put("query", query).put("max_results", 5).put("include_answer", true),
            mapOf("X-Tavily-Access-Mode" to "keyless")) ?: return emptyList()
        val out = mutableListOf<Source>()
        val answer = o.optString("answer")
        if (answer.isNotBlank() && answer != "null") out += Source("Answer (Tavily)", "https://tavily.com/", answer)
        val arr = o.optJSONArray("results") ?: return out
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val url = r.optString("url")
            if (url.startsWith("http")) out += Source(r.optString("title").ifBlank { url }.take(90), url, r.optString("content").take(600))
        }
        return out
    }

    /** Context.dev web search (keyless): fresh results with titles and descriptions. */
    fun contextDev(query: String): List<Source> {
        val arr = postJson("https://api.context.dev/v1/web/search", JSONObject().put("query", query))?.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<Source>()
        for (i in 0 until minOf(arr.length(), 5)) {
            val r = arr.optJSONObject(i) ?: continue
            val url = r.optString("url")
            if (url.startsWith("http")) out += Source(r.optString("title").ifBlank { url }.take(90), url, r.optString("description").take(600))
        }
        return out
    }

    /**
     * All engines at once (tested 5 Dec 2026): DuckDuckGo HTML + Instant Answers, Wikipedia, Tavily keyless and
     * Context.dev. Results are merged in that order, so a refusal from any one of them never empties the answer.
     */
    suspend fun search(query: String): List<Source> = withContext(Dispatchers.IO) {
        val jobs = listOf(
            async { ddgHtml(query) }, async { ddgInstant(query) }, async { tavily(query) }, async { contextDev(query) }, async { wiki(query) }
        )
        val lists = jobs.map { runCatching { it.await() }.getOrDefault(emptyList()) }
        // Interleave so every engine gets a voice in the top 8.
        val out = mutableListOf<Source>()
        val depth = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until depth) lists.forEach { l -> if (i < l.size) out += l[i] }
        out.distinctBy { it.url }.take(8)
    }

    private fun ddgHtml(query: String): List<Source> {
        val out = mutableListOf<Source>()
        runCatching {
            val req = Request.Builder()
                .url("https://html.duckduckgo.com/html/?q=${enc(query)}&kl=wt-wt")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            http.newCall(req).execute().use { r -> if (r.isSuccessful) out += parseDdgHtml(r.body?.string().orEmpty(), 5) }
        }.onFailure { Log.d("MaginX", "ddg html: ${it.message}") }
        return out
    }

    private fun ddgInstant(query: String): List<Source> {
        val out = mutableListOf<Source>()
        runCatching {
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=${enc(query)}&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", "MAGIN-X/1.0 (Android)")
                .build()
            http.newCall(req).execute().use { r ->
                val o = JSONObject(r.body?.string().orEmpty())
                val abs = o.optString("AbstractText")
                if (abs.isNotBlank()) {
                    out += Source(o.optString("Heading").ifBlank { query }, o.optString("AbstractURL"), abs)
                }
                val answer = o.optString("Answer")
                if (answer.isNotBlank()) out += Source("Instant answer", "https://duckduckgo.com/?q=${enc(query)}", answer)
                val related = o.optJSONArray("RelatedTopics")
                if (related != null) {
                    for (i in 0 until minOf(related.length(), 4)) {
                        val item = related.optJSONObject(i) ?: continue
                        val text = item.optString("Text")
                        val url = item.optString("FirstURL")
                        if (text.isNotBlank() && url.isNotBlank()) out += Source(text.take(80), url, text)
                    }
                }
            }
        }.onFailure { Log.d("MaginX", "ddg: ${it.message}") }
        return out
    }

    private fun wiki(query: String): List<Source> {
        val out = mutableListOf<Source>()
        runCatching {
            val req = Request.Builder()
                .url("https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&utf8=1&srlimit=4&srsearch=${enc(query)}")
                .header("User-Agent", "MAGIN-X/1.0 (Android; contact via app)")
                .build()
            http.newCall(req).execute().use { r ->
                val arr = JSONObject(r.body?.string().orEmpty()).optJSONObject("query")?.optJSONArray("search")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val s = arr.getJSONObject(i)
                        val title = s.optString("title")
                        val snippet = s.optString("snippet").replace(Regex("<[^>]+>"), "").replace("&quot;", "\"").replace("&amp;", "&")
                        out += Source(title, "https://en.wikipedia.org/wiki/${title.replace(' ', '_')}", snippet)
                    }
                }
            }
        }.onFailure { Log.d("MaginX", "wiki: ${it.message}") }
        return out
    }
}

/**
 * Image generation, best first. Only engines that passed the 5 Dec 2026 engine test (tools/engine_test.py) are used:
 * The owner's ladder (8 Dec 2026): Cloudflare Workers AI FLUX on the owner's account first, NVIDIA NIM FLUX
 * second, then AICreate FLUX (free, keyless) / FLUX.2 klein (our Pollinations key) / the public FLUX.1 schnell
 * Hugging Face Space. The WATERMARKED public image.pollinations.ai endpoint is DEAD LAST - below AI Horde -
 * by the owner's order, because its pictures are bad.
 * [lastEngine] says which one answered.
 */
object ImageGen {
    data class Aspect(val label: String, val w: Int, val h: Int)

    val aspects = listOf(
        Aspect("1:1", 1024, 1024), Aspect("4:5", 896, 1120), Aspect("16:9", 1344, 768), Aspect("9:16", 768, 1344)
    )

    private val imageHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(95, TimeUnit.SECONDS)
        .build()

    private fun fetch(url: String, key: String, out: File): File? = runCatching {
        val b = Request.Builder().url(url).header("User-Agent", "MAGIN-X/1.1 (Android)")
        if (key.isNotBlank()) b.header("Authorization", "Bearer $key")
        imageHttp.newCall(b.build()).execute().use { r ->
            val type = r.header("Content-Type").orEmpty()
            if (!r.isSuccessful || !type.startsWith("image")) return@use null
            val bytes = r.body?.bytes() ?: return@use null
            if (bytes.size < 2_000) return@use null
            // Only keep bytes Android can actually draw, so the chat never says "here's your image" over an empty space.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@use null
            out.parentFile?.mkdirs()
            out.writeBytes(bytes)
            out
        }
    }.onFailure { Log.d("MaginX", "image: ${it.message}") }.getOrNull()

    /** The absolute last resort: the public endpoint (watermarks every picture - the owner banned it from the race). */
    private fun urls(prompt: String, w: Int, h: Int, seed: Long, key: String): List<Pair<String, String>> {
        val p = enc(prompt.take(900))
        return buildList {
            add("https://image.pollinations.ai/prompt/$p?model=flux&width=$w&height=$h&seed=$seed&nologo=true" to "")
        }
    }

    /** Which engine made the last [generate] picture, for the "via" line. */
    @Volatile var lastEngine: String = ""

    /** Text-to-image models on gen.pollinations.ai (our key), best first. */
    val GEN_MODELS = listOf("black-forest-labs/flux.2-klein-4b", "tongyi-mai/z-image-turbo", "microsoft/mai-image-2.7-flash")
    const val AICREATE_MCP = "https://aicreate.com/api/mcp"
    const val HF_FLUX_SPACE = "https://black-forest-labs-flux-1-schnell.hf.space"

    /**
     * Strict owner ladder:
     * 1. Cloudflare Workers AI FLUX (server-side proxy in [MxViewModel.makeImage], or direct if owner set local keys)
     * 2. NVIDIA NIM FLUX (server-side proxy #2, or direct if owner set local key)
     * 3. Free watermark-free FLUX engines (AICreate MCP + Hugging Face FLUX.1-schnell)
     * 4. AI Horde community Stable Diffusion
     * 5. Pollinations (keyed gen.pollinations.ai, then public image.pollinations.ai) — STRICTLY DEAD LAST.
     */
    suspend fun generate(
        prompt: String, aspect: Aspect, key: String, outDir: File,
        cfAccount: String = "", cfToken: String = "", nvKey: String = ""
    ): File? = withContext(Dispatchers.IO) {
        val seed = (System.currentTimeMillis() % 1_000_000L)
        if (cfAccount.isNotBlank() && cfToken.isNotBlank()) {
            cloudflare(prompt, aspect, cfAccount, cfToken, outDir)?.let { lastEngine = "Cloudflare FLUX"; return@withContext it }
        }
        if (nvKey.isNotBlank()) {
            nvidia(prompt, aspect, nvKey, outDir)?.let { lastEngine = "NVIDIA FLUX"; return@withContext it }
        }
        val cleanFree = buildList<suspend () -> Pair<File, String>?> {
            add { aicreate(prompt, aspect, outDir)?.let { it to "AICreate · FLUX" } }
            add { hfSpace(prompt, aspect, outDir)?.let { it to "FLUX.1 schnell" } }
        }
        firstOf(cleanFree, ROUND1_MS)?.let { (f, name) -> lastEngine = name; return@withContext f }
        horde(prompt, aspect, outDir)?.let { lastEngine = "AI Horde"; return@withContext it }
        // Dead last by the owner's order: Pollinations (keyed first, watermarked public endpoint absolute last).
        if (key.isNotBlank()) generateGen(prompt, aspect, key, outDir, GEN_MODELS)?.let { (f, m) -> lastEngine = m; return@withContext f }
        for ((url, k) in urls(prompt, aspect.w, aspect.h, seed, key)) {
            fetch(url, k, newFile(outDir))?.let { lastEngine = "Pollinations"; return@withContext it }
        }
        null
    }

    /** Validates and writes raw image bytes (PNG/JPEG/WebP) as a clean JPEG in [outDir]. */
    fun saveBytes(bytes: ByteArray?, outDir: File): File? = saveJpeg(bytes, outDir)

    /** Cloudflare Workers AI FLUX.1-schnell on the owner's account: JSON in, base64 JPEG out. */
    private fun cfSize(a: Aspect): Pair<Int, Int> = when (a.w to a.h) {
        1344 to 768 -> 1024 to 576
        768 to 1344 -> 576 to 1024
        896 to 1120 -> 768 to 768
        else -> 1024 to 1024
    }

    private fun cloudflare(prompt: String, aspect: Aspect, account: String, token: String, outDir: File): File? = runCatching {
        val (w, h) = cfSize(aspect)
        val body = JSONObject().put("prompt", prompt.take(2048)).put("width", w).put("height", h)
        val req = Request.Builder()
            .url("https://api.cloudflare.com/client/v4/accounts/$account/ai/run/@cf/black-forest-labs/flux-1-schnell")
            .header("Authorization", "Bearer $token").header("User-Agent", "MAGIN-X/1.5 (Android)")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        imageHttp.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) { Log.d("MaginX", "cf flux: ${r.code} ${txt.take(200)}"); return@use null }
            val o = JSONObject(txt)
            if (!o.optBoolean("success")) { Log.d("MaginX", "cf flux: ${txt.take(200)}"); return@use null }
            val b64 = o.optJSONObject("result")?.optString("image").orEmpty()
            saveJpeg(Base64.decode(b64, Base64.DEFAULT), outDir)
        }
    }.onFailure { Log.d("MaginX", "cf flux: ${it.message}") }.getOrNull()

    /** NVIDIA NIM FLUX.1-schnell (the second backup): OpenAI-ish images call, artifacts[].base64 out. */
    private fun nvidia(prompt: String, aspect: Aspect, key: String, outDir: File): File? = runCatching {
        val w = ((aspect.w.coerceAtMost(1024) / 16) * 16).coerceAtLeast(256)
        val h = ((aspect.h.coerceAtMost(1024) / 16) * 16).coerceAtLeast(256)
        val body = JSONObject().put("prompt", prompt.take(3000)).put("width", w).put("height", h).put("steps", 4)
        val req = Request.Builder().url("https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.1-schnell")
            .header("Authorization", "Bearer $key").header("User-Agent", "MAGIN-X/1.5 (Android)")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        imageHttp.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) { Log.d("MaginX", "nim flux: ${r.code} ${txt.take(200)}"); return@use null }
            val b64 = JSONObject(txt).optJSONArray("artifacts")?.optJSONObject(0)?.optString("base64").orEmpty()
            saveJpeg(Base64.decode(b64, Base64.DEFAULT), outDir)
        }
    }.onFailure { Log.d("MaginX", "nim flux: ${it.message}") }.getOrNull()

    private const val ROUND1_MS = 75_000L
    private val racers = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Unique name: engines racing in parallel can finish in the same millisecond. */
    private fun newFile(outDir: File): File = File(outDir, "mx_${System.currentTimeMillis()}_${(1000..9999).random()}.jpg")

    /**
     * Runs [tries] in parallel and returns the first non-null result. Pictures that finish after the winner (or
     * after [timeoutMs]) are deleted so they don't pile up in the library.
     */
    private suspend fun firstOf(tries: List<suspend () -> Pair<File, String>?>, timeoutMs: Long): Pair<File, String>? {
        if (tries.isEmpty()) return null
        val won = CompletableDeferred<Pair<File, String>?>()
        val left = java.util.concurrent.atomic.AtomicInteger(tries.size)
        val jobs = tries.map { t ->
            racers.launch {
                val r = runCatching { t() }.getOrNull()
                if (r != null && !won.complete(r)) runCatching { r.first.delete() }
                if (left.decrementAndGet() == 0) won.complete(null)
            }
        }
        val r = withTimeoutOrNull(timeoutMs) { won.await() }
        // Timed out: close the race, but a picture that landed at the last moment still counts.
        val result = r ?: if (!won.complete(null)) won.await() else null
        jobs.forEach { it.cancel() }
        return result
    }

    /**
     * AICreate's free MCP server (no key): generate_image runs FLUX on their GPUs and returns a base64 PNG in ~2 s.
     * Max side 1536; we ask for the chosen shape at up to 1344 px.
     */
    private fun aicreate(prompt: String, aspect: Aspect, outDir: File): File? = runCatching {
        val scale = 1344.0 / maxOf(aspect.w, aspect.h)
        val w = ((aspect.w * scale).toInt() / 64 * 64).coerceIn(256, 1536)
        val h = ((aspect.h * scale).toInt() / 64 * 64).coerceIn(256, 1536)
        com.absolute.maginx.plugins.McpClient(AICREATE_MCP, transport = "streamable-http", timeoutMs = 30_000).use { c ->
            val r = c.call("generate_image", mapOf("prompt" to prompt.take(2000), "width" to w, "height" to h), 90_000)
            if (r.isError) { Log.d("MaginX", "aicreate: ${r.text.take(200)}"); return@use null }
            val img = r.images.firstOrNull { it.data.isNotBlank() } ?: return@use null
            saveJpeg(Base64.decode(img.data, Base64.DEFAULT), outDir)
        }
    }.onFailure { Log.d("MaginX", "aicreate: ${it.message}") }.getOrNull()

    private fun saveJpeg(bytes: ByteArray?, outDir: File): File? {
        if (bytes == null || bytes.size < 2_000) return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        outDir.mkdirs()
        val out = newFile(outDir)
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return out
    }

    /** Text-to-image on gen.pollinations.ai (OpenAI-style /v1/images/generations). Returns (file, model name). */
    private fun generateGen(prompt: String, aspect: Aspect, key: String, outDir: File, models: List<String>): Pair<File, String>? {
        for (model in models) {
            val f = runCatching {
                val body = JSONObject().put("model", model).put("prompt", prompt.take(3000))
                    .put("size", "${aspect.w}x${aspect.h}").put("response_format", "b64_json").put("n", 1)
                val req = Request.Builder().url("https://gen.pollinations.ai/v1/images/generations")
                    .header("Authorization", "Bearer $key").header("User-Agent", "MAGIN-X/1.2 (Android)")
                    .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                imageHttp.newCall(req).execute().use { r ->
                    val txt = r.body?.string().orEmpty()
                    if (!r.isSuccessful) { Log.d("MaginX", "gen $model: ${r.code} ${txt.take(200)}"); return@use null }
                    val d = JSONObject(txt).optJSONArray("data")?.optJSONObject(0) ?: return@use null
                    val b64 = d.optString("b64_json")
                    val bytes = if (b64.isNotBlank()) Base64.decode(b64, Base64.DEFAULT) else {
                        val u = d.optString("url")
                        if (u.isBlank()) null else imageHttp.newCall(Request.Builder().url(u).build()).execute().use { it.body?.bytes() }
                    }
                    saveJpeg(bytes, outDir)
                }
            }.onFailure { Log.d("MaginX", "gen $model: ${it.message}") }.getOrNull()
            if (f != null) return f to model.substringAfter('/')
        }
        return null
    }

    /**
     * The official public FLUX.1 schnell Space on Hugging Face, anonymously through the Gradio HTTP API:
     * POST /gradio_api/call/infer {"data":[prompt, seed, randomize, w, h, steps]} -> {"event_id"}, then
     * GET /gradio_api/call/infer/<id> streams events until "event: complete" with data [{"url": ...}, seed].
     */
    private fun hfSpace(prompt: String, aspect: Aspect, outDir: File): File? = runCatching {
        val scale = 1024.0 / maxOf(aspect.w, aspect.h)
        val w = ((aspect.w * scale).toInt() / 32 * 32).coerceIn(256, 1024)
        val h = ((aspect.h * scale).toInt() / 32 * 32).coerceIn(256, 1024)
        val data = JSONArray().put(prompt.take(1500)).put(0).put(true).put(w).put(h).put(4)
        val submit = Request.Builder().url("$HF_FLUX_SPACE/gradio_api/call/infer").header("User-Agent", "MAGIN-X/1.2 (Android)")
            .post(JSONObject().put("data", data).toString().toRequestBody("application/json".toMediaType())).build()
        val id = imageHttp.newCall(submit).execute().use { r ->
            if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()).optString("event_id") else ""
        }
        if (id.isBlank()) return@runCatching null
        val events = imageHttp.newCall(Request.Builder().url("$HF_FLUX_SPACE/gradio_api/call/infer/$id")
            .header("Accept", "text/event-stream").build()).execute().use { it.body?.string().orEmpty() }
        val done = events.substringAfterLast("event: complete", "")
        if (done.isBlank()) { Log.d("MaginX", "hf space: ${events.takeLast(200)}"); return@runCatching null }
        val url = JSONArray(done.substringAfter("data:").substringBefore("\n").trim()).optJSONObject(0)?.optString("url").orEmpty()
        if (url.isBlank()) null else saveJpeg(imageHttp.newCall(Request.Builder().url(url).build()).execute().use { it.body?.bytes() }, outDir)
    }.onFailure { Log.d("MaginX", "hf space: ${it.message}") }.getOrNull()

    private const val HORDE = "https://aihorde.net/api/v2"
    private const val HORDE_AGENT = "MAGIN-X:1.2:github.com/Divinemaginmc/Absolution-"

    /**
     * AI Horde (aihorde.net): free community Stable Diffusion, anonymous key "0000000000". Anonymous jobs get the
     * lowest queue priority and must stay small, so this is a last resort: ~576 px, 25 steps, gives up after 150 s
     * (and cancels the job so it doesn't waste volunteers' GPUs).
     */
    private suspend fun horde(prompt: String, aspect: Aspect, outDir: File): File? {
        val (w, h) = when {
            aspect.w > aspect.h -> 768 to 448
            aspect.h > aspect.w -> 448 to 768
            else -> 576 to 576
        }
        fun req(path: String) = Request.Builder().url("$HORDE$path")
            .header("apikey", "0000000000").header("Client-Agent", HORDE_AGENT)
            .header("User-Agent", "MAGIN-X/1.2 (Android)")
        var id = ""
        return runCatching {
            val body = JSONObject()
                .put("prompt", prompt.take(900))
                .put("params", JSONObject().put("width", w).put("height", h).put("steps", 25).put("n", 1)
                    .put("cfg_scale", 7).put("sampler_name", "k_euler_a"))
                .put("nsfw", false).put("censor_nsfw", true).put("r2", true).put("shared", false)
            id = imageHttp.newCall(req("/generate/async").post(body.toString().toRequestBody("application/json".toMediaType())).build())
                .execute().use { r ->
                    val txt = r.body?.string().orEmpty()
                    if (!r.isSuccessful) { Log.d("MaginX", "horde submit ${r.code} ${txt.take(200)}"); "" }
                    else JSONObject(txt).optString("id")
                }
            if (id.isBlank()) return@runCatching null
            val deadline = System.currentTimeMillis() + 150_000L
            var done = false
            while (System.currentTimeMillis() < deadline) {
                delay(4_000L)
                val c = imageHttp.newCall(req("/generate/check/$id").get().build()).execute().use { r ->
                    if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null
                } ?: continue
                if (c.optBoolean("faulted") || !c.optBoolean("is_possible", true)) break
                if (c.optBoolean("done")) { done = true; break }
            }
            if (!done) return@runCatching null
            val img = imageHttp.newCall(req("/generate/status/$id").get().build()).execute().use { r ->
                if (!r.isSuccessful) "" else JSONObject(r.body?.string().orEmpty())
                    .optJSONArray("generations")?.optJSONObject(0)?.optString("img").orEmpty()
            }
            id = ""
            val bytes = when {
                img.startsWith("http") -> imageHttp.newCall(Request.Builder().url(img).build()).execute().use { it.body?.bytes() }
                img.isNotBlank() -> Base64.decode(img, Base64.DEFAULT)
                else -> null
            }
            saveJpeg(bytes, outDir)
        }.onFailure { Log.d("MaginX", "horde: ${it.message}") }.getOrNull().also {
            if (id.isNotBlank()) runCatching { imageHttp.newCall(req("/generate/status/$id").delete().build()).execute().close() }
        }
    }

    /** Image-edit models on gen.pollinations.ai that are not paid-only, best first. */
    val EDIT_MODELS = listOf("microsoft/mai-image-2.7-flash", "microsoft/mai-image-2.6-flash", "microsoft/mai-image-2.7")

    /**
     * Edits the user's own photo with an instruction ("turn this into an anime illustration"):
     * POST /v1/images/edits (OpenAI-compatible, multipart). Needs a gen.pollinations.ai key; returns null when
     * every model refuses, so the caller can fall back to describe-then-draw.
     */
    suspend fun edit(photo: File, instruction: String, aspect: Aspect, key: String, outDir: File): Pair<File, String>? = withContext(Dispatchers.IO) {
        if (key.isBlank() || !photo.exists()) return@withContext null
        for (model in EDIT_MODELS) {
            val f = runCatching {
                val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("model", model)
                    .addFormDataPart("prompt", instruction.take(3000))
                    .addFormDataPart("size", "${aspect.w}x${aspect.h}")
                    .addFormDataPart("response_format", "b64_json")
                    .addFormDataPart("image", photo.name, photo.asRequestBody("image/jpeg".toMediaType()))
                    .build()
                val req = Request.Builder().url("https://gen.pollinations.ai/v1/images/edits")
                    .header("Authorization", "Bearer $key").header("User-Agent", "MAGIN-X/1.2 (Android)")
                    .post(body).build()
                imageHttp.newCall(req).execute().use { r ->
                    val txt = r.body?.string().orEmpty()
                    if (!r.isSuccessful) { Log.d("MaginX", "edit $model: ${r.code} ${txt.take(200)}"); return@use null }
                    val d = JSONObject(txt).optJSONArray("data")?.optJSONObject(0) ?: return@use null
                    val b64 = d.optString("b64_json")
                    val bytes = if (b64.isNotBlank()) Base64.decode(b64, Base64.DEFAULT) else {
                        val u = d.optString("url")
                        if (u.isBlank()) null else imageHttp.newCall(Request.Builder().url(u).build()).execute().use { it.body?.bytes() }
                    }
                    if (bytes == null || bytes.size < 2_000) return@use null
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
                    outDir.mkdirs()
                    val out = File(outDir, "mx_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    out
                }
            }.onFailure { Log.d("MaginX", "edit $model: ${it.message}") }.getOrNull()
            if (f != null) return@withContext f to model.substringAfter('/')
        }
        null
    }

    /** Small template preview: free public endpoint first, our key only as a fallback. */
    suspend fun preview(prompt: String, seed: Int, key: String, out: File): File? = withContext(Dispatchers.IO) {
        val p = enc(prompt.take(600))
        val q = "model=flux&width=384&height=480&seed=$seed&nologo=true"
        fetch("https://image.pollinations.ai/prompt/$p?$q", "", out)
            ?: if (key.isNotBlank()) fetch("https://gen.pollinations.ai/image/$p?$q", key, out) else null
    }
}
