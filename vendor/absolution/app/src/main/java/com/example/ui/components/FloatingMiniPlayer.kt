package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.MemoryItem
import com.example.model.YouTubeUtils
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonViolet
import com.example.util.PipController
import com.example.util.WebViewSafety
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val MINI_PREFS = "floating_mini_player"
private const val KEY_WIDTH_DP = "width_dp"
private const val MIN_WIDTH_DP = 168f
private const val DEFAULT_WIDTH_DP = 236f

/**
 * Floating, draggable and resizable YouTube mini player.
 *
 * - Drag anywhere to move it; pinch, or drag the corner grip, to resize; double-tap the video to
 *   switch between small and large.
 * - The video always keeps its real proportions (16:9 box, YouTube letterboxes other ratios).
 * - The PiP button (or simply leaving the app) opens Android's resizable system Picture-in-Picture
 *   window, so the video keeps playing outside the app. While in PiP ([pipMode]) only the video is
 *   drawn, filling the PiP window.
 */
@Composable
fun FloatingMiniPlayer(
    memory: MemoryItem,
    initialOffsetX: Float,
    initialOffsetY: Float,
    onOffsetSaved: (Float, Float) -> Unit,
    onExpand: (MemoryItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    pipMode: Boolean = false
) {
    val videoId = remember(memory.youtubeUrl) { YouTubeUtils.extractVideoId(memory.youtubeUrl) } ?: return
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val maxWidthDp = (screenWidthDp - 16f).coerceAtLeast(MIN_WIDTH_DP + 1f)

    val prefs = remember(context) { context.applicationContext.getSharedPreferences(MINI_PREFS, Context.MODE_PRIVATE) }
    var offsetX by remember { mutableFloatStateOf(initialOffsetX) }
    var offsetY by remember { mutableFloatStateOf(initialOffsetY) }
    var widthDp by remember { mutableFloatStateOf(prefs.getFloat(KEY_WIDTH_DP, DEFAULT_WIDTH_DP)) }
    // Real orientation: portrait videos get a tall, narrower player; landscape stays 16:9.
    val videoRatio = com.example.util.rememberYouTubeAspectRatio(memory.youtubeUrl)
    val isPortraitVideo = videoRatio < 1f
    androidx.compose.runtime.LaunchedEffect(videoRatio) { com.example.util.PipController.videoAspectRatio = videoRatio }
    val baseWidthDp = widthDp.coerceIn(MIN_WIDTH_DP, maxWidthDp)
    val shownWidthDp = baseWidthDp * (if (isPortraitVideo) 0.58f else 1f)
    var isMuted by remember(memory.id) { mutableStateOf(false) }
    var isPaused by remember(memory.id) { mutableStateOf(false) }
    var webRef by remember { mutableStateOf<WebView?>(null) }

    // Tell the activity a video is active, so leaving the app opens the system PiP window.
    DisposableEffect(memory.id) {
        PipController.hasActiveVideo = true
        onDispose { PipController.hasActiveVideo = false }
    }

    // App backgrounded without PiP, or the PiP window was closed: pause.
    val pauseSignal = PipController.pauseSignal
    LaunchedEffect(pauseSignal) {
        if (pauseSignal > 0) {
            isPaused = true
            webRef?.evaluateJavascript("window.postMiniYt && window.postMiniYt('pauseVideo', []);", null)
        }
    }

    // Persist position / size shortly after the user stops moving or resizing.
    LaunchedEffect(offsetX, offsetY, widthDp) {
        delay(450)
        onOffsetSaved(offsetX, offsetY)
        prefs.edit().putFloat(KEY_WIDTH_DP, widthDp.coerceIn(MIN_WIDTH_DP, maxWidthDp)).apply()
    }

    fun clampOffsets() {
        val widthPx = with(density) { shownWidthDp.dp.toPx() }
        val screenPx = with(density) { screenWidthDp.dp.toPx() }
        // Anchored bottom-end: x can move left until the player's left edge reaches the screen edge.
        offsetX = offsetX.coerceIn(-(screenPx - widthPx - 8f).coerceAtLeast(0f), 40f)
        offsetY = offsetY.coerceIn(-2200f, 400f)
    }

    val frameModifier = if (pipMode) {
        modifier
    } else {
        modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .width(shownWidthDp.dp)
            .pointerInput(maxWidthDp) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (zoom != 1f) widthDp = (widthDp.coerceIn(MIN_WIDTH_DP, maxWidthDp) * zoom).coerceIn(MIN_WIDTH_DP, maxWidthDp)
                    offsetX += pan.x
                    offsetY += pan.y
                    clampOffsets()
                }
            }
            .testTag("floating_mini_player")
    }

    Surface(
        shape = if (pipMode) RectangleShape else nexusCutShape(10.dp),
        color = if (pipMode) Color.Black else Color(0xF2100A1D),
        border = if (pipMode) null else BorderStroke(1.5.dp, Brush.linearGradient(listOf(IchigoCyan, NeonViolet, NeonMagenta))),
        shadowElevation = if (pipMode) 0.dp else 12.dp,
        modifier = frameModifier
    ) {
        Column {
            Box(
                modifier = (if (pipMode) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(videoRatio))
                    .clip(if (pipMode) RectangleShape else RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                    .background(Color.Black)
            ) {
                CroppedYouTubeMiniWebView(
                    videoId = videoId,
                    isMuted = isMuted,
                    onWebViewReady = { webRef = it },
                    modifier = Modifier.fillMaxSize()
                )
                if (!pipMode) {
                    // Transparent gesture layer above the video: double-tap toggles small / large.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(maxWidthDp) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        val large = maxWidthDp
                                        widthDp = if (baseWidthDp < (MIN_WIDTH_DP + large) / 2f) large else DEFAULT_WIDTH_DP
                                        clampOffsets()
                                    }
                                )
                            }
                    )
                    // Resize grip (top-left, since the player is anchored to the bottom-right).
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .size(30.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .pointerInput(maxWidthDp) {
                                detectDragGestures { change, drag ->
                                    change.consume()
                                    val deltaDp = with(density) { (-drag.x).toDp().value }
                                    widthDp = (widthDp.coerceIn(MIN_WIDTH_DP, maxWidthDp) + deltaDp).coerceIn(MIN_WIDTH_DP, maxWidthDp)
                                    clampOffsets()
                                }
                            }
                            .testTag("mini_player_resize_handle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = "Resize mini player",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(34.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            .testTag("mini_player_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close mini player", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (!pipMode) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = memory.title.ifBlank { "Playing Clip" },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    MiniControl(
                        onClick = {
                            isMuted = !isMuted
                            val cmd = if (isMuted) "mute" else "unMute"
                            webRef?.evaluateJavascript("window.postMiniYt && window.postMiniYt('$cmd', []);", null)
                        }
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Mute toggle",
                            tint = IchigoCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    MiniControl(
                        onClick = {
                            isPaused = !isPaused
                            val cmd = if (isPaused) "pauseVideo" else "playVideo"
                            webRef?.evaluateJavascript("window.postMiniYt && window.postMiniYt('$cmd', []);", null)
                        }
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = "Play pause",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (PipController.isSupported) {
                        MiniControl(
                            onClick = {
                                if (isPaused) {
                                    isPaused = false
                                    webRef?.evaluateJavascript("window.postMiniYt && window.postMiniYt('playVideo', []);", null)
                                }
                                PipController.requestEnter()
                            },
                            testTag = "mini_player_system_pip_btn"
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = "Play outside the app (picture-in-picture)",
                                tint = NeonMagenta,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    MiniControl(onClick = { onExpand(memory) }) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInFull,
                            contentDescription = "Expand player",
                            tint = IchigoCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniControl(
    onClick: () -> Unit,
    testTag: String? = null,
    icon: @Composable () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(36.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        icon()
    }
}

/**
 * Minimal YouTube player WebView (no YouTube chrome, controlled from the app via postMessage).
 * The iframe fills its box exactly (100% × 100%), so the video keeps its true proportions — the old
 * 135% "crop" zoomed the picture and cut off the edges.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CroppedYouTubeMiniWebView(
    videoId: String,
    isMuted: Boolean,
    onWebViewReady: (WebView) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val safeId = remember(videoId) { videoId.replace(Regex("[^A-Za-z0-9_-]"), "") }
    val muteFlag = if (isMuted) 1 else 0
    val html = remember(safeId) {
        val embed =
            "https://www.youtube-nocookie.com/embed/$safeId?autoplay=1&mute=$muteFlag&loop=1&playlist=$safeId&controls=0&modestbranding=1&rel=0&showinfo=0&iv_load_policy=3&playsinline=1&disablekb=1&enablejsapi=1"
        """
            <!DOCTYPE html><html><head>
            <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
            <style>
            html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}
            #ytmini{position:absolute;inset:0;width:100%;height:100%;border:0;pointer-events:none;background:#000}
            </style></head><body>
            <iframe id="ytmini" src="$embed" allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe>
            <script>
            window.postMiniYt = function(f, a){
              var el = document.getElementById('ytmini');
              if(el && el.contentWindow){
                el.contentWindow.postMessage(JSON.stringify({event:'command',func:f,args:a||[]}), '*');
              }
            };
            </script></body></html>
        """.trimIndent()
    }

    AndroidView(
        factory = { ctx ->
            runCatching {
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    // Lay the page out at the WebView's real size (no zoomed-out "overview" page).
                    settings.useWideViewPort = false
                    settings.loadWithOverviewMode = false
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    val web: WebView = this
                    runCatching { CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(web, true) } }
                    webViewClient = com.example.util.WebViewSafety.CrashSafeClient()
                    loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "UTF-8", null)
                    onWebViewReady(this)
                }
            }.getOrElse { FrameLayout(ctx) }
        },
        onRelease = { view ->
            (view as? WebView)?.let { wv ->
                WebViewSafety.destroyWebViewSafely(wv)
            }
        },
        modifier = modifier
    )
}
