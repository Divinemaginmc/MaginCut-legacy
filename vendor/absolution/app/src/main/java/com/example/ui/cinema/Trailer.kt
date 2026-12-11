package com.example.ui.cinema

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.ui.chat.ChatImpact

/**
 * 🎬 ABSOLUTION trailer. Plays the pre-rendered 3D film (`res/raw/absolution_film.mp4` — 9:16,
 * 60 fps, hardware-decoded, see [FilmPlayer]) full-screen on first launch (gated by
 * `abs_trailer_watched`), replayable any time from the Messages header badge. If the film isn't
 * bundled (or the device can't decode it) it falls back to the real-time Three.js trailer
 * (`assets/trailer`).
 */
object Trailer {
    enum class Mode { FIRST_LAUNCH, REPLAY }

    const val PREFS = "absolution_trailer"
    const val KEY_WATCHED = "abs_trailer_watched"
    private const val KEY_NOTIF_ASKED = "notif_asked"
    private const val ASSET = "file:///android_asset/trailer/index.html"
    /** Raw resource name of the bundled film (CI downloads it from the `absolution-film-v2` release). */
    const val FILM_RES = "absolution_film"
    const val HAPTICS_ASSET = "film/haptics.txt"

    var showing by mutableStateOf<Mode?>(null)
        private set
    /** Set after the first-launch trailer closes: ask for notifications once, gracefully. */
    var askNotifications by mutableStateOf(false)
        internal set
    private var autoChecked = false

    fun watched(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_WATCHED, false)

    fun markWatched(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_WATCHED, true).apply()
    }

    /** Pure gate (unit-tested): first launch only, once per process. */
    fun shouldAutoPlay(watched: Boolean, alreadyCheckedThisSession: Boolean, currentlyShowing: Boolean): Boolean =
        !watched && !alreadyCheckedThisSession && !currentlyShowing

    fun url(mode: Mode): String = if (mode == Mode.REPLAY) "$ASSET?mode=replay" else ASSET

    /** Maps a bridge haptic cue from the page to the app's haptic palette. */
    fun hapticFor(kind: String): ChatImpact.Haptic = when (kind.lowercase()) {
        "boom" -> ChatImpact.Haptic.BOOM
        "sonic" -> ChatImpact.Haptic.SONIC
        "pulse" -> ChatImpact.Haptic.PULSE
        "rumble" -> ChatImpact.Haptic.RUMBLE
        "tick" -> ChatImpact.Haptic.TICK
        "tap" -> ChatImpact.Haptic.TAP
        else -> ChatImpact.Haptic.HIT
    }

    /** Raw resource id of the bundled film, or 0 when this build doesn't include it. */
    @SuppressLint("DiscouragedApi")
    fun filmResId(context: Context): Int =
        context.resources.getIdentifier(FILM_RES, "raw", context.packageName)

    /** Parses "<ms> <kind>" lines (blank lines / `#` comments ignored) into time-sorted cues. */
    fun parseHapticCues(text: String): List<Pair<Long, String>> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                val ms = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
                ms to (parts.getOrNull(1) ?: "hit")
            }
            .sortedBy { it.first }
            .toList()

    /** Index of the first cue at or after [posMs] (binary search). */
    fun firstCueAtOrAfter(cues: List<Pair<Long, String>>, posMs: Long): Int {
        var lo = 0
        var hi = cues.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].first < posMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    fun loadHapticCues(context: Context): List<Pair<Long, String>> = runCatching {
        context.assets.open(HAPTICS_ASSET).bufferedReader().use { parseHapticCues(it.readText()) }
    }.getOrDefault(emptyList())

    fun maybeAutoPlay(context: Context) {
        if (shouldAutoPlay(watched(context), autoChecked, showing != null)) showing = Mode.FIRST_LAUNCH
        autoChecked = true
    }

    fun replay() { showing = Mode.REPLAY }

    /** Closes the trailer ("later" / "enter" / "close" / back). Always marks it watched. */
    fun close(context: Context, reason: String) {
        val wasFirst = showing == Mode.FIRST_LAUNCH
        markWatched(context)
        showing = null
        Log.d("Trailer", "closed: $reason")
        if (wasFirst && Build.VERSION.SDK_INT >= 33) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted && !p.getBoolean(KEY_NOTIF_ASKED, false)) {
                p.edit().putBoolean(KEY_NOTIF_ASKED, true).apply()
                askNotifications = true
            }
        }
    }
}

/** Hosted once at the root of MainActivity's content (draws above everything, incl. the mob layer). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerHost() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Trailer.maybeAutoPlay(context) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Trailer.askNotifications) {
        if (Trailer.askNotifications && Build.VERSION.SDK_INT >= 33) {
            Trailer.askNotifications = false
            runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    val mode = Trailer.showing ?: return
    Dialog(
        onDismissRequest = { Trailer.close(context, "back") },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        // True full-screen: hide status + navigation bars inside the dialog window.
        val view = LocalView.current
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                WindowCompat.getInsetsController(window, view).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose { }
        }
        // v-2:2: the film is downloaded on Wi-Fi (Cinema FilmStore); real-time trailer until then.
        val filmUri = remember { com.example.engine.cinema.FilmStore.filmUri(context) }
        var useFilm by remember { mutableStateOf(filmUri != null) }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("trailer_player")) {
            if (useFilm) {
                FilmPlayer(
                    uri = filmUri!!,
                    mode = mode,
                    onClose = { reason -> Trailer.close(context, reason) },
                    onError = { Log.w("Trailer", "film playback failed, using real-time trailer"); useFilm = false },
                )
            } else AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(AndroidColor.BLACK)
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        overScrollMode = View.OVER_SCROLL_NEVER
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = false // Web Audio score starts with the picture
                            allowFileAccess = true
                            setSupportZoom(false)
                            builtInZoomControls = false
                            displayZoomControls = false
                            textZoom = 100
                            useWideViewPort = true
                            loadWithOverviewMode = false
                        }
                        addJavascriptInterface(TrailerBridge(ctx.applicationContext), "TrailerBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                // GPU/renderer died: never crash the app — just let the user in.
                                Handler(Looper.getMainLooper()).post { Trailer.close(ctx, "renderer_gone") }
                                return true
                            }
                        }
                        loadUrl(Trailer.url(mode))
                    }
                },
                onRelease = { w -> runCatching { w.stopLoading(); w.loadUrl("about:blank"); w.destroy() } }
            )
        }
    }
}

private class TrailerBridge(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun done(reason: String?) { main.post { Trailer.close(app, reason ?: "done") } }

    /** Trailer vibrations are switched off (user request); the page may still call this harmlessly. */
    @JavascriptInterface
    @Suppress("UNUSED_PARAMETER")
    fun haptic(kind: String?) = Unit

    @JavascriptInterface
    fun log(msg: String?) { Log.d("TrailerJS", msg ?: "") }

    @JavascriptInterface
    fun ready() { Log.d("TrailerJS", "ready") }
}

/** Subtle semi-transparent "🎬 Watch Trailer" watermark badge (Messages header). */
@Composable
fun WatchTrailerBadge(modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "trailerBadge")
    val glow by pulse.animateFloat(
        initialValue = 0.55f, targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow"
    )
    Box(
        modifier = modifier
            .alpha(glow)
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(Color(0x332EF2E2), Color(0x33FF2E9A))))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
            .clickable { Trailer.replay() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("messages_watch_trailer")
    ) {
        Text("🎬 Watch Trailer", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
    }
}
