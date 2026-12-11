package com.example.mesh

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Hosts Gun.js + SEA (assets/gun) in one hidden WebView for the whole app process.
 *
 * The page is served from `https://appassets.androidplatform.net/assets/gun/mesh.html` so it has a
 * stable secure origin: WebCrypto (SEA) works and the IndexedDB cache survives app restarts, i.e.
 * chats open instantly offline and sync with the relay mesh whenever the phone is online.
 */
object GunMesh {
    private const val TAG = "GunMesh"
    private const val PAGE = "https://appassets.androidplatform.net/assets/gun/mesh.html"

    /** Public Gun relays (community run). Any one being up is enough; data also lives on every phone. */
    val PEERS = listOf(
        "https://peer.wallie.io/gun",
        "https://gun.defucc.me/gun",
        "https://talkflow.team/gun",
        "https://gundb-relay-mlccl.ondigitalocean.app/gun",
        "https://gun-manhattan.herokuapp.com/gun"
    )

    private val main = Handler(Looper.getMainLooper())
    private var web: WebView? = null
    private var app: Context? = null
    @Volatile private var ready = false
    private val pending = ArrayDeque<String>()
    private var crashes = 0

    private val _events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 2048)
    val events: SharedFlow<JSONObject> = _events.asSharedFlow()

    private val _peers = MutableStateFlow(0)
    val peers: StateFlow<Int> = _peers.asStateFlow()

    private val _running = MutableStateFlow(false)
    /** Turns true once Gun is initialised (and again after every renderer restart). */
    val running: StateFlow<Boolean> = _running.asStateFlow()

    fun start(context: Context) {
        app = context.applicationContext
        main.post { if (web == null) create() }
    }

    /** Queues a command for mesh.js (`Mesh[op](a)`). Safe from any thread. */
    fun cmd(op: String, a: JSONObject = JSONObject()) {
        val json = JSONObject().put("op", op).put("a", a).toString()
        main.post {
            if (!ready || web == null) {
                if (pending.size > 4000) pending.removeFirst()
                pending.addLast(json)
            } else eval(json)
        }
    }

    private fun eval(json: String) {
        runCatching { web?.evaluateJavascript("window.Mesh&&Mesh.cmd(${JSONObject.quote(json)})", null) }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun create() {
        val ctx = app ?: return
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
            .build()
        val wv = runCatching { WebView(ctx) }.getOrElse { Log.w(TAG, "no WebView: ${it.message}"); return }
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        @Suppress("DEPRECATION")
        runCatching { wv.settings.databaseEnabled = true }
        wv.settings.allowFileAccess = false
        wv.settings.allowContentAccess = false
        wv.addJavascriptInterface(Bridge, "AbxMesh")
        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // Never take the app down with the mesh: rebuild it a moment later.
                Log.w(TAG, "mesh renderer gone (crash=${detail.didCrash()})")
                if (web === view) {
                    web = null
                    ready = false
                    _running.value = false
                    runCatching { view.destroy() }
                    crashes++
                    if (crashes < 6) main.postDelayed({ if (web == null) create() }, 3_000L * crashes)
                }
                return true
            }
        }
        web = wv
        wv.loadUrl(PAGE)
    }

    private fun onLoaded() {
        val init = JSONObject().put("op", "init").put(
            "a", JSONObject().put("peers", org.json.JSONArray(PEERS))
        ).toString()
        eval(init)
    }

    private fun onReady() {
        ready = true
        _running.value = true
        while (pending.isNotEmpty()) eval(pending.removeFirst())
    }

    private object Bridge {
        @JavascriptInterface
        fun emit(json: String) {
            val o = runCatching { JSONObject(json) }.getOrNull() ?: return
            when (o.optString("ev")) {
                "loaded" -> main.post { onLoaded() }
                "ready" -> main.post { onReady() }
                "peers" -> _peers.value = o.optInt("n")
                "log" -> Log.d(TAG, o.optString("m"))
                else -> _events.tryEmit(o)
            }
        }
    }
}
