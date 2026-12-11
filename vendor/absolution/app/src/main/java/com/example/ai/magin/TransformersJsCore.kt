package com.example.ai.magin

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Offline core #2 — Transformers.js running a small instruct model inside a hidden WebView.
 *
 * Every CDN request the page makes (the transformers.js bundle, the ONNX Runtime wasm, and the
 * model files from huggingface.co) is intercepted and served from an app-private disk cache, so
 * after the first download ("Loading AI Core… 45%") the core boots and answers fully offline.
 */
object TransformersJsCore {
    private const val TAG = "TransformersJsCore"
    private const val PREFS = "magin_ai_settings"
    private const val KEY_MODEL = "offline_model"
    private const val ORIGIN = "https://magin.core"
    private const val PAGE_URL = "$ORIGIN/index.html"
    private const val TRANSFORMERS_URL = "https://cdn.jsdelivr.net/npm/@huggingface/transformers@3.8.1/dist/transformers.min.js"
    private const val IDLE_RELEASE_MS = 4 * 60_000L

    enum class OfflineModel(val repo: String, val label: String, val dtype: String, val approxMb: Int) {
        SMOLLM2("HuggingFaceTB/SmolLM2-360M-Instruct", "SmolLM2 360M Instruct", "q4", 250),
        QWEN25("onnx-community/Qwen2.5-0.5B-Instruct", "Qwen2.5 0.5B Instruct (q4)", "q4", 480);

        companion object {
            fun fromRaw(raw: String?) = entries.firstOrNull { it.name == raw } ?: SMOLLM2
        }
    }

    enum class Phase { IDLE, BOOTING, DOWNLOADING, LOADING, READY, ERROR }

    data class CoreState(
        val phase: Phase = Phase.IDLE,
        val progress: Float = 0f,
        val detail: String = "",
        val model: OfflineModel = OfflineModel.SMOLLM2
    ) {
        val busyLoading: Boolean get() = phase == Phase.BOOTING || phase == Phase.DOWNLOADING || phase == Phase.LOADING
    }

    private val _state = MutableStateFlow(CoreState())
    val state: StateFlow<CoreState> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var hostRef: WeakReference<ViewGroup>? = null
    /** The hidden host the offline cores attach their 1×1 WebViews to (also used by Kokoro voices). */
    val host: ViewGroup? get() = hostRef?.get()
    private var webView: WebView? = null
    private var boot: CompletableDeferred<Boolean>? = null
    private var loadedModel: OfflineModel? = null
    private var pendingLoad: CompletableDeferred<Boolean>? = null
    private val pending = ConcurrentHashMap<String, Pending>()
    private val releaseRunnable = Runnable { release() }

    private class Pending(val result: CompletableDeferred<String?>, val onToken: (String) -> Unit) {
        val sb = StringBuilder()
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    // download progress bookkeeping (monotonic overall estimate)
    @Volatile private var completedBytes = 0L
    @Volatile private var expectedBytes = 1L

    fun init(context: Context) {
        appContext = context.applicationContext
        _state.value = _state.value.copy(model = selectedModel(context))
    }

    /** Lets the hidden WebView live (1 px, invisible) inside the activity so JS timers never throttle. */
    fun attachHost(host: ViewGroup) {
        hostRef = WeakReference(host)
    }

    fun selectedModel(context: Context): OfflineModel =
        OfflineModel.fromRaw(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODEL, null))

    fun setSelectedModel(context: Context, model: OfflineModel) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODEL, model.name).apply()
        if (loadedModel != null && loadedModel != model) release()
        _state.value = _state.value.copy(model = model, phase = Phase.IDLE, progress = 0f, detail = "")
    }

    fun isModelCached(context: Context, model: OfflineModel = selectedModel(context)): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("cached_${model.name}", false)

    private fun markCached(model: OfflineModel) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("cached_${model.name}", true)?.apply()
    }

    fun cacheSizeBytes(context: Context): Long = cacheDir(context).listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache(context: Context) {
        release()
        cacheDir(context).listFiles()?.forEach { it.delete() }
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        OfflineModel.entries.forEach { e.remove("cached_${it.name}") }
        e.apply()
        _state.value = CoreState(model = selectedModel(context))
    }

    /** Downloads + warms up the selected model (call while online so it works offline later). */
    suspend fun preload(context: Context): Boolean {
        val model = selectedModel(context)
        if (!ensureBooted(context)) return false
        return ensureModel(model)
    }

    /**
     * Generates a chat reply. [messages] are OpenAI-style role/content pairs. Returns null when the
     * core can't run (not cached while offline, WebView crash, timeout…).
     */
    suspend fun generate(
        context: Context,
        messages: List<MaginMsg>,
        maxNewTokens: Int = 220,
        temperature: Double = 0.85,
        onPartial: (String) -> Unit = {}
    ): String? {
        val model = selectedModel(context)
        if (!MaginConnectivity.isOnline && !isModelCached(context, model)) return null
        if (!ensureBooted(context)) return null
        if (!ensureModel(model)) return null
        val id = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String?>()
        val p = Pending(deferred) { partial -> onPartial(partial) }
        pending[id] = p
        val json = JSONArray().apply {
            messages.forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
        }.toString()
        withContext(Dispatchers.Main) {
            main.removeCallbacks(releaseRunnable)
            webView?.evaluateJavascript(
                "window.maginGenerate(${JSONObject.quote(id)}, ${JSONObject.quote(model.repo)}, ${JSONObject.quote(model.dtype)}, ${JSONObject.quote(json)}, $maxNewTokens, $temperature)",
                null
            )
        }
        val out = try {
            withTimeoutOrNull(150_000L) { deferred.await() }
        } finally {
            pending.remove(id)
            scheduleRelease()
        }
        return out?.trim()?.takeIf { it.isNotBlank() }
    }

    // ------------------------------------------------------------------ lifecycle

    private suspend fun ensureBooted(context: Context): Boolean {
        appContext = context.applicationContext
        val existing = boot
        if (existing != null && webView != null) {
            return withTimeoutOrNull(25_000L) { existing.await() } ?: false
        }
        val deferred = CompletableDeferred<Boolean>()
        boot = deferred
        _state.value = _state.value.copy(phase = Phase.BOOTING, detail = "Booting AI Core…")
        val ok = withContext(Dispatchers.Main) {
            runCatching { createWebView(context.applicationContext) }.onFailure {
                Log.w(TAG, "WebView unavailable: ${it.message}")
            }.isSuccess
        }
        if (!ok) {
            boot = null
            _state.value = _state.value.copy(phase = Phase.ERROR, detail = "WebView unavailable on this device")
            return false
        }
        val booted = withTimeoutOrNull(25_000L) { deferred.await() } ?: false
        if (!booted) {
            _state.value = _state.value.copy(phase = Phase.ERROR, detail = if (MaginConnectivity.isOnline) "AI Core failed to boot" else "AI Core not downloaded yet")
            withContext(Dispatchers.Main) { release() }
        }
        return booted
    }

    private suspend fun ensureModel(model: OfflineModel): Boolean {
        if (loadedModel == model) return true
        val inflight = pendingLoad
        if (inflight != null) return withTimeoutOrNull(30 * 60_000L) { inflight.await() } ?: false
        val deferred = CompletableDeferred<Boolean>()
        pendingLoad = deferred
        completedBytes = 0L
        expectedBytes = model.approxMb * 1_048_576L + 24L * 1_048_576L
        val cached = appContext?.let { isModelCached(it, model) } == true
        _state.value = _state.value.copy(
            phase = if (cached) Phase.LOADING else Phase.DOWNLOADING,
            progress = 0f,
            model = model,
            detail = if (cached) "Waking ${model.label}…" else "Loading AI Core…"
        )
        withContext(Dispatchers.Main) {
            webView?.evaluateJavascript("window.maginLoad(${JSONObject.quote(model.repo)}, ${JSONObject.quote(model.dtype)})", null)
        }
        val ok = try {
            withTimeoutOrNull(30 * 60_000L) { deferred.await() } ?: false
        } finally {
            pendingLoad = null
        }
        if (ok) {
            loadedModel = model
            markCached(model)
            _state.value = _state.value.copy(phase = Phase.READY, progress = 1f, detail = "${model.label} online")
        } else if (_state.value.phase != Phase.ERROR) {
            _state.value = _state.value.copy(phase = Phase.ERROR, detail = "Couldn't load ${model.label}")
        }
        return ok
    }

    private fun scheduleRelease() {
        main.removeCallbacks(releaseRunnable)
        main.postDelayed(releaseRunnable, IDLE_RELEASE_MS)
    }

    /** Frees the WebView (hundreds of MB of RAM) — the disk cache stays. */
    fun release() {
        main.post {
            webView?.let { wv ->
                runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                runCatching { wv.stopLoading(); wv.destroy() }
            }
            webView = null
            boot = null
            loadedModel = null
            pendingLoad?.complete(false)
            pendingLoad = null
            pending.values.forEach { it.result.complete(null) }
            pending.clear()
            if (_state.value.phase == Phase.READY) _state.value = _state.value.copy(phase = Phase.IDLE, detail = "")
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun createWebView(context: Context) {
        webView?.let { runCatching { it.destroy() } }
        val wv = WebView(context)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
        }
        runCatching { android.webkit.CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(wv, true) } }
        wv.addJavascriptInterface(Bridge, "MaginBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val r = request ?: return null
                return intercept(r)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                Log.w(TAG, "AI Core renderer gone (crash=${detail?.didCrash()}) — releasing")
                if (view === webView) {
                    webView = null
                    boot?.complete(false)
                    boot = null
                    loadedModel = null
                    pendingLoad?.complete(false)
                    pending.values.forEach { it.result.complete(null) }
                    pending.clear()
                    _state.value = _state.value.copy(phase = Phase.ERROR, detail = "AI Core ran out of memory")
                }
                runCatching { (view?.parent as? ViewGroup)?.removeView(view) }
                runCatching { view?.destroy() }
                return true
            }
        }
        webView = wv
        hostRef?.get()?.let { host ->
            runCatching {
                wv.alpha = 0f
                wv.visibility = View.VISIBLE
                host.addView(wv, FrameLayout.LayoutParams(1, 1))
            }
        }
        wv.loadUrl(PAGE_URL)
    }

    // ------------------------------------------------------------------ JS bridge

    private object Bridge {
        @JavascriptInterface
        fun onBoot() {
            boot?.complete(true)
        }

        @JavascriptInterface
        fun onReady(model: String) {
            pendingLoad?.complete(true)
        }

        @JavascriptInterface
        fun onProgress(json: String) {
            // Kotlin-side download progress drives the bar; JS progress covers load/compile.
            val o = runCatching { JSONObject(json) }.getOrNull() ?: return
            if (o.optString("status") == "ready" && _state.value.phase == Phase.DOWNLOADING) {
                _state.value = _state.value.copy(phase = Phase.LOADING, detail = "Compiling neural core…")
            }
        }

        @JavascriptInterface
        fun onToken(id: String, token: String) {
            val p = pending[id] ?: return
            p.sb.append(token)
            val snapshot = p.sb.toString()
            main.post { runCatching { p.onToken(snapshot) } }
        }

        @JavascriptInterface
        fun onDone(id: String, text: String) {
            pending[id]?.result?.complete(text)
        }

        @JavascriptInterface
        fun onError(id: String, message: String) {
            Log.w(TAG, "AI Core JS error [$id]: $message")
            if (id.isBlank()) {
                boot?.let { if (!it.isCompleted) it.complete(false) }
                pendingLoad?.complete(false)
                _state.value = _state.value.copy(phase = Phase.ERROR, detail = message.take(80))
            } else {
                pending[id]?.result?.complete(null)
            }
        }
    }

    // ------------------------------------------------------------------ request interception

    private val CACHE_HOSTS = listOf("cdn.jsdelivr.net", "huggingface.co", "hf.co", "cdn-lfs.huggingface.co", "cdn-lfs.hf.co", "cas-bridge.xethub.hf.co")

    private fun cacheDir(context: Context): File = File(context.filesDir, "magin_ai_core").apply { mkdirs() }

    private fun corsHeaders(extra: Map<String, String> = emptyMap()): MutableMap<String, String> = mutableMapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Headers" to "*",
        "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS",
        "Access-Control-Expose-Headers" to "Content-Length, Content-Type, ETag",
        "Cache-Control" to "no-store"
    ).apply { putAll(extra) }

    private fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url?.toString() ?: return null
        val host = request.url?.host?.lowercase() ?: return null
        if (url.startsWith(ORIGIN)) {
            return WebResourceResponse("text/html", "utf-8", 200, "OK", corsHeaders(), ByteArrayInputStream(PAGE_HTML.toByteArray()))
        }
        val cacheable = CACHE_HOSTS.any { host == it || host.endsWith(".$it") }
        if (!cacheable) {
            return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", corsHeaders(), ByteArrayInputStream(ByteArray(0)))
        }
        if (request.method.equals("OPTIONS", ignoreCase = true)) {
            return WebResourceResponse("text/plain", "utf-8", 204, "No Content", corsHeaders(), ByteArrayInputStream(ByteArray(0)))
        }
        val ctx = appContext ?: return null
        val key = sha1(url)
        val dir = cacheDir(ctx)
        val body = File(dir, key)
        val meta = File(dir, "$key.meta")
        if (!body.exists() || !meta.exists()) {
            val ok = runCatching { download(url, body, meta) }.onFailure {
                if (it is CancellationException) throw it
                Log.d(TAG, "fetch failed $url: ${it.message}")
            }.getOrDefault(false)
            if (!ok) {
                return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", corsHeaders(), ByteArrayInputStream(ByteArray(0)))
            }
        }
        val type = runCatching { meta.readText().trim() }.getOrDefault("").ifBlank { mimeFor(url) }
        val mime = type.substringBefore(';').trim().ifBlank { "application/octet-stream" }
        val headers = corsHeaders(mapOf("Content-Length" to body.length().toString(), "Content-Type" to mimeFor(url, mime)))
        return WebResourceResponse(mimeFor(url, mime), if (mime.startsWith("text") || mime.contains("javascript") || mime.contains("json")) "utf-8" else null, 200, "OK", headers, FileInputStream(body))
    }

    private fun mimeFor(url: String, fallback: String = "application/octet-stream"): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".wasm") -> "application/wasm"
            path.endsWith(".mjs") || path.endsWith(".js") -> "text/javascript"
            path.endsWith(".json") -> "application/json"
            path.endsWith(".onnx") || path.endsWith(".onnx_data") -> "application/octet-stream"
            else -> fallback
        }
    }

    /** Streams [url] to disk (temp file → rename) while updating the AI Core progress bar. */
    private fun download(url: String, body: File, meta: File): Boolean {
        if (!MaginConnectivity.isOnline && !MaginConnectivity.refresh()) return false
        val tmp = File(body.parentFile, body.name + ".part")
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AbsolutionMaginX/1.0").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val total = resp.body?.contentLength() ?: -1L
            val big = total > 2_000_000L
            if (big && total > expectedBytes - completedBytes) expectedBytes = completedBytes + total + 8_000_000L
            val name = url.substringBefore('?').substringAfterLast('/')
            var done = 0L
            var lastEmit = 0L
            resp.body?.byteStream()?.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (big && now - lastEmit > 180L) {
                            lastEmit = now
                            val overall = ((completedBytes + done).toFloat() / expectedBytes).coerceIn(0f, 0.99f)
                            _state.value = _state.value.copy(phase = Phase.DOWNLOADING, progress = overall, detail = "Loading AI Core… · $name")
                        }
                    }
                }
            } ?: return false
            completedBytes += done
            if (total > 0 && done != total) {
                tmp.delete()
                return false
            }
            meta.writeText(resp.header("Content-Type").orEmpty())
            if (body.exists()) body.delete()
            if (!tmp.renameTo(body)) {
                tmp.delete()
                return false
            }
            _state.value = _state.value.copy(progress = (completedBytes.toFloat() / expectedBytes).coerceIn(0f, 0.99f))
            return true
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private val PAGE_HTML = """
<!doctype html>
<html><head><meta charset="utf-8"><title>MAGIN-X Local Core</title></head>
<body>
<script>
  window.addEventListener('error', function (e) { try { MaginBridge.onError('', 'boot: ' + (e && e.message ? e.message : 'script error')); } catch (x) {} });
  window.addEventListener('unhandledrejection', function (e) { try { MaginBridge.onError('', 'boot: ' + String(e && e.reason && e.reason.message ? e.reason.message : e.reason)); } catch (x) {} });
</script>
<script>
var T = null;
var gen = null;
var genId = null;
var loading = null;
function errText(e) { return String(e && e.message ? e.message : e); }
import('$TRANSFORMERS_URL').then(function (m) {
  T = m;
  m.env.allowLocalModels = false;
  m.env.useBrowserCache = false;
  try { m.env.backends.onnx.wasm.numThreads = 1; m.env.backends.onnx.wasm.proxy = false; } catch (e) {}
  MaginBridge.onBoot();
}).catch(function (e) { MaginBridge.onError('', 'boot: ' + errText(e)); });
function load(model, dtype) {
  if (gen && genId === model) return Promise.resolve(gen);
  if (loading && loading.model === model) return loading.promise;
  var before = gen ? Promise.resolve(gen.dispose()).catch(function () {}) : Promise.resolve();
  gen = null; genId = null;
  var promise = before.then(function () {
    return T.pipeline('text-generation', model, {
      dtype: dtype,
      device: 'wasm',
      progress_callback: function (p) { try { MaginBridge.onProgress(JSON.stringify(p)); } catch (e) {} }
    });
  }).then(function (g) { gen = g; genId = model; loading = null; return g; },
          function (err) { loading = null; throw err; });
  loading = { model: model, promise: promise };
  return promise;
}
window.maginLoad = function (model, dtype) {
  load(model, dtype).then(function () { MaginBridge.onReady(model); })
    .catch(function (e) { MaginBridge.onError('', 'load: ' + errText(e)); });
};
window.maginGenerate = function (reqId, model, dtype, messagesJson, maxTokens, temperature) {
  load(model, dtype).then(function (g) {
    var messages = JSON.parse(messagesJson);
    var streamer = new T.TextStreamer(g.tokenizer, {
      skip_prompt: true,
      skip_special_tokens: true,
      callback_function: function (t) { try { MaginBridge.onToken(reqId, t); } catch (e) {} }
    });
    return g(messages, {
      max_new_tokens: maxTokens,
      do_sample: temperature > 0,
      temperature: Math.max(0.1, temperature),
      top_p: 0.9,
      repetition_penalty: 1.12,
      streamer: streamer
    });
  }).then(function (out) {
    var gt = out && out[0] ? out[0].generated_text : '';
    var text = Array.isArray(gt) ? ((gt[gt.length - 1] && gt[gt.length - 1].content) || '') : String(gt || '');
    MaginBridge.onDone(reqId, text);
  }).catch(function (e) { MaginBridge.onError(reqId, errText(e)); });
};
</script>
</body></html>
""".trimIndent()
}
