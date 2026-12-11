package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Base64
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
import com.example.ai.magin.MaginConnectivity
import com.example.ai.magin.TransformersJsCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 📦 Offline neural voices: Kokoro-82M (q8, ~92 MB) through kokoro-js inside a hidden WebView.
 *
 * Opt-in only, downloaded on Wi-Fi from the Brains drawer, then cached on disk forever (every
 * jsDelivr / Hugging Face request is intercepted and served from app-private storage) — so the
 * APK stays light and the voices keep working with no connection at all.
 */
object KokoroVoiceCore {
    private const val TAG = "KokoroVoice"
    private const val ORIGIN = "https://kokoro.voice"
    private const val PAGE_URL = "$ORIGIN/index.html"
    private const val KOKORO_URL = "https://cdn.jsdelivr.net/npm/kokoro-js@1.2.1/dist/kokoro.web.js"
    private const val MODEL = "onnx-community/Kokoro-82M-v1.0-ONNX"
    private const val PREFS = "absolution_voice"
    private const val IDLE_RELEASE_MS = 3 * 60_000L
    private const val PACK_MB = 110L

    enum class Phase { NOT_INSTALLED, DOWNLOADING, READY, ERROR }
    data class State(val phase: Phase = Phase.NOT_INSTALLED, val progress: Float = 0f, val detail: String = "")

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var appContext: Context? = null
    private var webView: WebView? = null
    private var boot: CompletableDeferred<Boolean>? = null
    private var modelReady: CompletableDeferred<Boolean>? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<ByteArray?>>()
    @Volatile private var doneBytes = 0L
    private val releaseRunnable = Runnable { release() }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (installed(context) && _state.value.phase == Phase.NOT_INSTALLED) _state.value = State(Phase.READY, 1f, "Offline voices ready")
    }

    fun installed(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("kokoro_installed", false)

    private fun markInstalled(on: Boolean) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("kokoro_installed", on)?.apply()
    }

    fun onWifi(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) || !cm.isActiveNetworkMetered
    }.getOrDefault(false)

    /** Downloads + compiles the pack. [allowMetered] = the user confirmed mobile data. */
    suspend fun install(context: Context, allowMetered: Boolean = false): Boolean {
        appContext = context.applicationContext
        if (!allowMetered && !onWifi(context)) {
            _state.value = State(Phase.ERROR, 0f, "Connect to Wi-Fi to download the voice pack")
            return false
        }
        _state.value = State(Phase.DOWNLOADING, 0.01f, "Downloading offline voices…")
        val ok = ensureModel()
        if (ok) {
            markInstalled(true)
            _state.value = State(Phase.READY, 1f, "Offline voices ready")
        } else {
            _state.value = State(Phase.ERROR, 0f, "Voice pack download failed — try again on Wi-Fi")
        }
        scheduleRelease()
        return ok
    }

    fun uninstall(context: Context) {
        release()
        runCatching { cacheDir(context).deleteRecursively() }
        markInstalled(false)
        _state.value = State()
    }

    /** WAV bytes for [text] in Kokoro [voice], or null (not installed / failure / timeout). */
    suspend fun synthesize(text: String, voice: String, speed: Double): ByteArray? {
        val ctx = appContext ?: return null
        if (!installed(ctx) || text.isBlank()) return null
        if (!ensureModel()) return null
        val id = UUID.randomUUID().toString()
        val d = CompletableDeferred<ByteArray?>()
        pending[id] = d
        withContext(Dispatchers.Main) {
            main.removeCallbacks(releaseRunnable)
            webView?.evaluateJavascript(
                "window.kokoroSpeak(${JSONObject.quote(id)}, ${JSONObject.quote(text.take(400))}, ${JSONObject.quote(voice)}, $speed)", null
            )
        }
        val out = try { withTimeoutOrNull(25_000L) { d.await() } } finally { pending.remove(id); scheduleRelease() }
        return out
    }

    // ------------------------------------------------------------------ lifecycle

    private suspend fun ensureBooted(): Boolean {
        val ctx = appContext ?: return false
        boot?.let { b -> if (webView != null) return withTimeoutOrNull(30_000L) { b.await() } ?: false }
        val d = CompletableDeferred<Boolean>()
        boot = d
        val created = withContext(Dispatchers.Main) { runCatching { createWebView(ctx) }.isSuccess }
        if (!created) { boot = null; return false }
        val ok = withTimeoutOrNull(60_000L) { d.await() } ?: false
        if (!ok) withContext(Dispatchers.Main) { release() }
        return ok
    }

    private suspend fun ensureModel(): Boolean {
        modelReady?.let { m -> if (webView != null) return withTimeoutOrNull(20 * 60_000L) { m.await() } ?: false }
        if (!ensureBooted()) return false
        val d = CompletableDeferred<Boolean>()
        modelReady = d
        doneBytes = 0L
        withContext(Dispatchers.Main) { webView?.evaluateJavascript("window.kokoroLoad(${JSONObject.quote(MODEL)})", null) }
        val ok = withTimeoutOrNull(20 * 60_000L) { d.await() } ?: false
        if (!ok) modelReady = null
        return ok
    }

    private fun scheduleRelease() {
        main.removeCallbacks(releaseRunnable)
        main.postDelayed(releaseRunnable, IDLE_RELEASE_MS)
    }

    fun release() {
        main.post {
            webView?.let { wv ->
                runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                runCatching { wv.stopLoading(); wv.destroy() }
            }
            webView = null
            boot = null
            modelReady?.complete(false)
            modelReady = null
            pending.values.forEach { it.complete(null) }
            pending.clear()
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
        }
        wv.addJavascriptInterface(Bridge, "KokoroBridge")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                request?.let { intercept(it) }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (view === webView) {
                    webView = null; boot?.complete(false); boot = null
                    modelReady?.complete(false); modelReady = null
                    pending.values.forEach { it.complete(null) }; pending.clear()
                }
                runCatching { (view?.parent as? ViewGroup)?.removeView(view) }
                runCatching { view?.destroy() }
                return true
            }
        }
        webView = wv
        TransformersJsCore.host?.let { host ->
            runCatching { wv.alpha = 0f; wv.visibility = View.VISIBLE; host.addView(wv, FrameLayout.LayoutParams(1, 1)) }
        }
        wv.loadUrl(PAGE_URL)
    }

    private object Bridge {
        @JavascriptInterface fun onBoot() { boot?.complete(true) }
        @JavascriptInterface fun onReady() { modelReady?.complete(true) }
        @JavascriptInterface fun onAudio(id: String, b64: String) {
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
            pending[id]?.complete(bytes?.takeIf { it.size > 1000 })
        }
        @JavascriptInterface fun onError(id: String, msg: String) {
            Log.w(TAG, "kokoro [$id]: $msg")
            if (id.isBlank()) { boot?.let { if (!it.isCompleted) it.complete(false) }; modelReady?.complete(false) }
            else pending[id]?.complete(null)
        }
    }

    // ------------------------------------------------------------------ disk cache for every fetch

    private val CACHE_HOSTS = listOf("cdn.jsdelivr.net", "huggingface.co", "hf.co", "cdn-lfs.huggingface.co", "cdn-lfs.hf.co", "cas-bridge.xethub.hf.co")
    private fun cacheDir(context: Context) = File(context.filesDir, "kokoro_voice_pack").apply { mkdirs() }
    private fun cors(extra: Map<String, String> = emptyMap()) = mutableMapOf(
        "Access-Control-Allow-Origin" to "*", "Access-Control-Allow-Headers" to "*",
        "Access-Control-Allow-Methods" to "GET, HEAD, OPTIONS", "Access-Control-Expose-Headers" to "Content-Length, Content-Type, ETag",
        "Cache-Control" to "no-store"
    ).apply { putAll(extra) }

    private fun intercept(r: WebResourceRequest): WebResourceResponse? {
        val url = r.url?.toString() ?: return null
        val host = r.url?.host?.lowercase() ?: return null
        if (url.startsWith(ORIGIN)) return WebResourceResponse("text/html", "utf-8", 200, "OK", cors(), ByteArrayInputStream(PAGE.toByteArray()))
        if (CACHE_HOSTS.none { host == it || host.endsWith(".$it") }) {
            return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", cors(), ByteArrayInputStream(ByteArray(0)))
        }
        if (r.method.equals("OPTIONS", true)) return WebResourceResponse("text/plain", "utf-8", 204, "No Content", cors(), ByteArrayInputStream(ByteArray(0)))
        val ctx = appContext ?: return null
        val key = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        val body = File(cacheDir(ctx), key)
        val meta = File(cacheDir(ctx), "$key.meta")
        if (!body.exists() || !meta.exists()) {
            val ok = runCatching { download(url, body, meta) }.getOrDefault(false)
            if (!ok) return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", cors(), ByteArrayInputStream(ByteArray(0)))
        }
        val path = url.substringBefore('?').lowercase()
        val mime = when {
            path.endsWith(".wasm") -> "application/wasm"
            path.endsWith(".js") || path.endsWith(".mjs") -> "text/javascript"
            path.endsWith(".json") -> "application/json"
            else -> runCatching { meta.readText().substringBefore(';').trim() }.getOrDefault("").ifBlank { "application/octet-stream" }
        }
        val enc = if (mime.startsWith("text") || mime.contains("json") || mime.contains("javascript")) "utf-8" else null
        return WebResourceResponse(mime, enc, 200, "OK", cors(mapOf("Content-Length" to body.length().toString(), "Content-Type" to mime)), FileInputStream(body))
    }

    private fun download(url: String, body: File, meta: File): Boolean {
        if (!MaginConnectivity.isOnline && !MaginConnectivity.refresh()) return false
        val tmp = File(body.parentFile, body.name + ".part")
        http.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AbsolutionVoice/1.0").build()).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val total = resp.body?.contentLength() ?: -1L
            var done = 0L
            var last = 0L
            resp.body?.byteStream()?.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val now = System.currentTimeMillis()
                        if (now - last > 250L) {
                            last = now
                            val p = ((doneBytes + done).toFloat() / (PACK_MB * 1_048_576f)).coerceIn(0.01f, 0.98f)
                            _state.value = State(Phase.DOWNLOADING, p, "Downloading offline voices… ${((doneBytes + done) / 1_048_576)} MB")
                        }
                    }
                }
            } ?: return false
            doneBytes += done
            if (total > 0 && done != total) { tmp.delete(); return false }
            meta.writeText(resp.header("Content-Type").orEmpty())
            if (body.exists()) body.delete()
            return tmp.renameTo(body)
        }
    }

    private val PAGE = """
<!doctype html><html><head><meta charset="utf-8"><title>Kokoro</title></head><body>
<script>
window.addEventListener('error', function (e) { try { KokoroBridge.onError('', 'boot: ' + (e && e.message)); } catch (x) {} });
var K = null, tts = null, loading = null;
function err(e) { return String(e && e.message ? e.message : e); }
import('$KOKORO_URL').then(function (m) { K = m; KokoroBridge.onBoot(); }).catch(function (e) { KokoroBridge.onError('', 'boot: ' + err(e)); });
window.kokoroLoad = function (model) {
  if (tts) { KokoroBridge.onReady(); return; }
  if (!loading) loading = K.KokoroTTS.from_pretrained(model, { dtype: 'q8', device: 'wasm' });
  loading.then(function (t) { tts = t; KokoroBridge.onReady(); }).catch(function (e) { loading = null; KokoroBridge.onError('', 'load: ' + err(e)); });
};
function wav(samples, rate) {
  var n = samples.length, buf = new ArrayBuffer(44 + n * 2), v = new DataView(buf);
  function s(o, t) { for (var i = 0; i < t.length; i++) v.setUint8(o + i, t.charCodeAt(i)); }
  s(0, 'RIFF'); v.setUint32(4, 36 + n * 2, true); s(8, 'WAVE'); s(12, 'fmt '); v.setUint32(16, 16, true);
  v.setUint16(20, 1, true); v.setUint16(22, 1, true); v.setUint32(24, rate, true); v.setUint32(28, rate * 2, true);
  v.setUint16(32, 2, true); v.setUint16(34, 16, true); s(36, 'data'); v.setUint32(40, n * 2, true);
  for (var i = 0; i < n; i++) { var x = Math.max(-1, Math.min(1, samples[i])); v.setInt16(44 + i * 2, x < 0 ? x * 0x8000 : x * 0x7fff, true); }
  var b = new Uint8Array(buf), out = '', CH = 0x8000;
  for (var j = 0; j < b.length; j += CH) out += String.fromCharCode.apply(null, b.subarray(j, j + CH));
  return btoa(out);
}
window.kokoroSpeak = function (id, text, voice, speed) {
  if (!tts) { KokoroBridge.onError(id, 'not loaded'); return; }
  tts.generate(text, { voice: voice, speed: speed }).then(function (a) {
    KokoroBridge.onAudio(id, wav(a.audio, a.sampling_rate || 24000));
  }).catch(function (e) { KokoroBridge.onError(id, err(e)); });
};
</script></body></html>
""".trimIndent()
}
