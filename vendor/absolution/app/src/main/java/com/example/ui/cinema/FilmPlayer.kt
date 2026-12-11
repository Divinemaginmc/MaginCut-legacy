package com.example.ui.cinema

import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.chat.ChatImpact
import kotlinx.coroutines.delay

/**
 * 🎬 Native player for the pre-rendered ABSOLUTION film (downloaded by FilmStore since v-2:2, 9:16,
 * 60 fps, H.264 Main). Hardware-decoded by the platform MediaPlayer, so it plays smoothly even on
 * low-end phones (the real-time WebGL trailer is only the fallback when the film isn't bundled).
 *
 * Fit-centre on any screen shape (the film's top/bottom are a soft blurred fill, so the extra black
 * on tall screens blends in). Tap = show/hide controls; Skip/Close top-right; thin gold progress
 * bar. No vibrations: the film plays without haptic cues (user request).
 */
@Composable
internal fun FilmPlayer(
    uri: Uri,
    mode: Trailer.Mode,
    onClose: (String) -> Unit,
    onError: () -> Unit,
) {
    val context = LocalContext.current
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var controls by remember { mutableStateOf(true) }
    var paused by remember { mutableStateOf(false) }
    var savedPos by remember { mutableIntStateOf(0) }
    var touchTick by remember { mutableIntStateOf(0) }

    // Pause with the app, resume where we left off (VideoView drops its surface in background).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, videoView) {
        val obs = LifecycleEventObserver { _, e ->
            val vv = videoView ?: return@LifecycleEventObserver
            when (e) {
                Lifecycle.Event.ON_PAUSE -> { savedPos = vv.currentPosition; vv.pause() }
                Lifecycle.Event.ON_RESUME -> if (!paused) { vv.seekTo(savedPos); vv.start() }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Progress bar, once per frame (no haptics — the film plays without vibrations).
    LaunchedEffect(videoView) {
        val vv = videoView ?: return@LaunchedEffect
        while (true) {
            withFrameMillis { }
            val dur = vv.duration
            val pos = vv.currentPosition.toLong()
            if (dur > 0) progress = (pos.toFloat() / dur).coerceIn(0f, 1f)
        }
    }

    // Auto-hide controls 2.8 s after the last touch (stay up while paused).
    LaunchedEffect(controls, touchTick, paused) {
        if (controls && !paused) { delay(2800); controls = false }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                controls = !controls; touchTick++
            }
            .testTag("film_player")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    keepScreenOn = true
                    val vv = VideoView(ctx)
                    addView(vv, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                    vv.setOnPreparedListener { mp ->
                        mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                        if (!paused) vv.start()
                    }
                    vv.setOnCompletionListener { onClose("done") }
                    vv.setOnErrorListener { _, _, _ -> onError(); true }
                    vv.setVideoURI(uri)
                    videoView = vv
                }
            },
            onRelease = { fl ->
                runCatching { (fl.getChildAt(0) as? VideoView)?.stopPlayback() }
                fl.keepScreenOn = false
            }
        )

        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                // Skip / Close
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 14.dp, end = 14.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x66000000))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clickable { onClose(if (mode == Trailer.Mode.FIRST_LAUNCH) "skip" else "close") }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("film_skip")
                ) {
                    Text(
                        if (mode == Trailer.Mode.FIRST_LAUNCH) "Skip  ›" else "✕  Close",
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp
                    )
                }
                // Play / pause
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Color(0x55000000))
                        .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                        .clickable {
                            val vv = videoView ?: return@clickable
                            if (vv.isPlaying) { vv.pause(); paused = true } else { vv.start(); paused = false }
                            touchTick++
                        }
                        .testTag("film_play_pause"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (paused) "▶" else "❚❚", color = Color.White, fontSize = if (paused) 30.sp else 22.sp)
                }
                // Progress
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 18.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(Brush.horizontalGradient(listOf(Color(0xFFFFC34D), Color(0xFFFF7A1A))))
                    )
                }
            }
        }
    }
}
