package com.example.ui.chat

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * 📸 AR Mob Battle — rear camera (CameraX PreviewView) under a transparent Three.js page
 * (`assets/ar`). Lock on, fire Sonic Boom / Arrow Volley / Dragon Beam / Creeper TNT, drop the
 * target to 0 HP for WASTED, then Snap & Roast: camera frame + 3D overlay are composited into one
 * image, uploaded and posted into the active chat, and the battle is worth +50 Aura (once).
 */
object ArBattle {
    private const val PREFS = "absolution_ar_battle"
    private const val ASSET = "file:///android_asset/ar/index.html"
    const val AURA_REWARD = 50

    /** Conversation the AR battle is open for (null = closed). */
    var openFor by mutableStateOf<String?>(null)
        private set
    /** One id per opening, so each battle's +50 Aura dedupes across rematches/snaps. */
    var session: Long = 0L
        private set

    fun open(conversationId: String) {
        session = System.currentTimeMillis()
        openFor = conversationId
    }

    fun close() { openFor = null }

    fun voiceOn(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("voice", true)
    fun setVoiceOn(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("voice", on).apply()

    /** Pure: the Aura dedupe key — one award per battle (session + battle number). */
    fun auraKey(session: Long, battle: Int): String = "ar_battle_${session}_$battle"

    /** Pure: the chat caption that follows the snap. */
    fun caption(roast: String, wasted: Boolean, auraAwarded: Boolean): String {
        val r = roast.trim().ifBlank { "TARGET got roasted" }.take(140)
        val tag = if (wasted) "💀 WASTED" else "📸 Snap & Roast"
        return "$tag · AR Mob Battle — $r" + if (auraAwarded) " (+$AURA_REWARD Aura)" else ""
    }

    /** Pure: centre-crop rect of a src image that fills a dst of the given size (left, top, right, bottom). */
    fun cropToFill(srcW: Int, srcH: Int, dstW: Int, dstH: Int): IntArray {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return intArrayOf(0, 0, srcW.coerceAtLeast(0), srcH.coerceAtLeast(0))
        val srcRatio = srcW.toDouble() / srcH
        val dstRatio = dstW.toDouble() / dstH
        return if (srcRatio > dstRatio) {
            val w = (srcH * dstRatio).toInt().coerceIn(1, srcW)
            val l = (srcW - w) / 2
            intArrayOf(l, 0, l + w, srcH)
        } else {
            val h = (srcW / dstRatio).toInt().coerceIn(1, srcH)
            val t = (srcH - h) / 2
            intArrayOf(0, t, srcW, t + h)
        }
    }

    /** Decodes a `data:image/png;base64,…` URL. */
    fun decodeDataUrl(dataUrl: String): Bitmap? = runCatching {
        val b64 = dataUrl.substringAfter("base64,", "")
        if (b64.isEmpty()) return null
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    /** Camera frame (may be null when the camera is off) + transparent 3D/HUD overlay → one image. */
    fun composite(camera: Bitmap?, overlay: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(overlay.width, overlay.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (camera != null && !camera.isRecycled) {
            val r = cropToFill(camera.width, camera.height, out.width, out.height)
            c.drawBitmap(camera, Rect(r[0], r[1], r[2], r[3]), Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            c.drawColor(AndroidColor.rgb(18, 10, 30))
        }
        c.drawBitmap(overlay, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    internal fun url(): String = ASSET
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ArBattleHost(
    conversationId: String,
    myId: String,
    onPost: (String) -> Unit,
    onShowToast: (String) -> Unit
) {
    if (ArBattle.openFor != conversationId) return
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val postMsg by rememberUpdatedState(onPost)
    val toastMsg by rememberUpdatedState(onShowToast)
    var camGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val holder = remember { ArViews() }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        camGranted = ok
        holder.js("AR.setCamera(${if (ok) "true" else "false"})")
        if (!ok) toastMsg("Camera permission denied — AR runs without the camera feed")
    }
    LaunchedEffect(Unit) { if (!camGranted) permLauncher.launch(Manifest.permission.CAMERA) }

    Dialog(
        onDismissRequest = { ArBattle.close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                WindowCompat.setDecorFitsSystemWindows(w, false)
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.getInsetsController(w, view).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.statusBars())
                }
            }
            onDispose { }
        }
        // Bind the rear camera while the dialog is up.
        DisposableEffect(camGranted) {
            var provider: ProcessCameraProvider? = null
            if (camGranted) {
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener({
                    runCatching {
                        val p = future.get()
                        provider = p
                        val pv = holder.preview ?: return@runCatching
                        val preview = Preview.Builder().build()
                        preview.setSurfaceProvider(pv.surfaceProvider)
                        p.unbindAll()
                        p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                        holder.js("AR.setCamera(true)")
                    }.onFailure {
                        Log.w("ArBattle", "camera bind failed: ${it.message}")
                        holder.js("AR.setCamera(false)")
                    }
                }, ContextCompat.getMainExecutor(context))
            }
            onDispose { runCatching { provider?.unbindAll() } }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(Color(0xFF2A1640), Color(0xFF0B0714))))
                .testTag("ar_battle")
        ) {
            if (camGranted) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            // TextureView: composites cleanly under the transparent WebView and supports .bitmap.
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            holder.preview = this
                        }
                    },
                    onRelease = { holder.preview = null }
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        overScrollMode = View.OVER_SCROLL_NEVER
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            allowFileAccess = true
                            setSupportZoom(false)
                            textZoom = 100
                            useWideViewPort = true
                        }
                        addJavascriptInterface(
                            ArJsBridge(ctx.applicationContext, holder, scope, conversationId, myId,
                                post = { text -> postMsg(text) }, toast = { t -> toastMsg(t) }),
                            "ArBridge"
                        )
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                Handler(Looper.getMainLooper()).post { ArBattle.close(); toastMsg("AR renderer stopped — reopen to battle again") }
                                return true
                            }
                        }
                        holder.web = this
                        loadUrl(ArBattle.url())
                    }
                },
                onRelease = { w -> holder.web = null; runCatching { w.stopLoading(); w.loadUrl("about:blank"); w.destroy() } }
            )
        }
    }
}

/** Views shared between Compose and the JS bridge (main thread only). */
internal class ArViews {
    var preview: PreviewView? = null
    var web: WebView? = null
    fun js(code: String) { web?.post { runCatching { web?.evaluateJavascript(code, null) } } }
}

private class ArJsBridge(
    private val app: Context,
    private val views: ArViews,
    private val scope: CoroutineScope,
    private val conversationId: String,
    private val myId: String,
    private val post: (String) -> Unit,
    private val toast: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun ready() {
        main.post {
            val cam = ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            views.js("AR.setCamera(${if (cam) "true" else "false"}); AR.setVoice(${if (ArBattle.voiceOn(app)) "true" else "false"})")
        }
    }

    @JavascriptInterface
    fun close() { main.post { ArBattle.close() } }

    @JavascriptInterface
    fun haptic(kind: String?) { ChatImpact.haptic(com.example.ui.cinema.Trailer.hapticFor(kind ?: "hit")) }

    @JavascriptInterface
    fun say(text: String?) {
        val t = text?.trim().orEmpty()
        if (t.isNotEmpty() && ArBattle.voiceOn(app)) main.post { MaginCheer.speak(app, t) }
    }

    @JavascriptInterface
    fun voice(state: String?) { ArBattle.setVoiceOn(app, state == "on") }

    @JavascriptInterface
    fun log(msg: String?) { Log.d("ArJS", msg ?: "") }

    @JavascriptInterface
    fun snap(dataUrl: String?, roast: String?, wasted: Int, battle: Int) {
        val url = dataUrl ?: return
        main.post {
            // PreviewView.bitmap must be read on the main thread.
            val cam = runCatching { views.preview?.bitmap }.getOrNull()
            scope.launch {
                val posted = withContext(Dispatchers.IO) {
                    runCatching {
                        val overlay = ArBattle.decodeDataUrl(url) ?: return@runCatching null
                        val out = ArBattle.composite(cam, overlay)
                        val dir = File(app.cacheDir, "ar_snaps").apply { mkdirs() }
                        dir.listFiles()?.sortedBy { it.lastModified() }?.dropLast(8)?.forEach { it.delete() }
                        val f = File(dir, "ar_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(f).use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                        overlay.recycle(); out.recycle()
                        MediaSanitizer.upload(app, Uri.fromFile(f), "image/jpeg")
                    }.onFailure { Log.w("ArBattle", "snap failed: ${it.message}") }.getOrNull()
                }
                if (posted == null) {
                    views.js("AR.onPosted(false, ${JSONObject.quote("Couldn't upload the snap — check your connection")})")
                    return@launch
                }
                val name = runCatching { com.example.chat.ChatEngine.get(app).currentUserName }.getOrDefault("").ifBlank { myId }
                val awarded = runCatching {
                    AuraLedger.add(app, conversationId, myId, name, ArBattle.AURA_REWARD, ArBattle.auraKey(ArBattle.session, battle))
                }.getOrDefault(false)
                post(posted)
                post(ArBattle.caption(roast.orEmpty(), wasted == 1, awarded))
                if (awarded) ChatImpact.haptic(ChatImpact.Haptic.PULSE)
                val msg = if (awarded) "📸 Posted to chat · +${ArBattle.AURA_REWARD} Aura" else "📸 Posted to chat"
                views.js("AR.onPosted(true, ${JSONObject.quote(msg)})")
                toast(msg)
            }
        }
    }
}
