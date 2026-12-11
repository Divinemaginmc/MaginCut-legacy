package com.example.ui.components

import android.content.pm.ActivityInfo
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.ViewModelStoreOwner
import com.example.util.findActivity
import kotlinx.coroutines.delay

/**
 * A real edge-to-edge fullscreen video window.
 *
 * Why not Compose's `Dialog`: in Compose UI 1.7, a `Dialog` with `usePlatformDefaultWidth = false`
 * pins its window to the size it had on the first layout (`window.setLayout(measuredW, measuredH)`)
 * and sizes content from `screenWidthDp`, which leaves out the camera cutout. After rotating to
 * landscape the player stayed portrait-sized: squashed, off-centre, with the app showing at the
 * edge. This uses a platform fullscreen window (MATCH_PARENT, drawn into the cutout) that follows
 * rotation, and hosts the Compose content inside it.
 *
 * Behaviour:
 *  - [landscape] = true locks the screen to landscape (either way up) while the window is open.
 *  - Back / swipe-back does not close it (it only shows a hint); the ✕ button closes it.
 *  - Fit / Fill toggle: Fill zooms the video to cover the whole screen (crops the edges).
 */
@Composable
fun FullscreenVideoDialog(
    landscape: Boolean,
    videoAspectRatio: Float,
    onClose: () -> Unit,
    testTag: String = "fullscreen_video_dialog",
    content: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val parentComposition = rememberCompositionContext()
    val currentContent by rememberUpdatedState(content)
    val currentOnClose by rememberUpdatedState(onClose)
    val currentRatio by rememberUpdatedState(videoAspectRatio)
    val backHintNonce = remember { mutableIntStateOf(0) }

    // Orientation lock is separate from the window so it can switch in place (e.g. when a local
    // video's real aspect ratio is only known after fullscreen opened) without rebuilding the player.
    DisposableEffect(activity, landscape) {
        val host = activity
        if (host == null || !landscape) return@DisposableEffect onDispose { }
        val previousOrientation = host.requestedOrientation
        host.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { host.requestedOrientation = previousOrientation }
    }

    DisposableEffect(activity) {
        val host = activity ?: return@DisposableEffect onDispose { }
        val dialog = ComponentDialog(host, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        // Back is consumed: landscape stays locked and the user closes with ✕.
        dialog.onBackPressedDispatcher.addCallback(dialog) { backHintNonce.intValue++ }

        val composeView = ComposeView(host).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setParentCompositionContext(parentComposition)
            setContent {
                FullscreenVideoSurface(
                    testTag = testTag,
                    videoAspectRatio = currentRatio,
                    backHintNonce = backHintNonce.intValue,
                    onClose = { currentOnClose() },
                    content = currentContent
                )
            }
        }
        dialog.setContentView(
            composeView,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        dialog.window?.let { window ->
            (host as? ViewModelStoreOwner)?.let { window.decorView.setViewTreeViewModelStoreOwner(it) }
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        dialog.show()

        onDispose {
            runCatching { dialog.dismiss() }
            runCatching { composeView.disposeComposition() }
        }
    }
}

@Composable
private fun FullscreenVideoSurface(
    testTag: String,
    videoAspectRatio: Float,
    backHintNonce: Int,
    onClose: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    var fillScreen by remember { mutableStateOf(false) }
    var showBackHint by remember { mutableStateOf(false) }
    LaunchedEffect(backHintNonce) {
        if (backHintNonce > 0) {
            showBackHint = true
            delay(1800)
            showBackHint = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(testTag)
    ) {
        val screenRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
        val ratio = videoAspectRatio.takeIf { it > 0f } ?: (16f / 9f)
        // Scale needed so the fitted video covers the whole screen.
        val coverScale = if (screenRatio > ratio) screenRatio / ratio else ratio / screenRatio

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val s = if (fillScreen) coverScale.coerceIn(1f, 2.5f) else 1f
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center,
            content = content
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
        ) {
            if (coverScale > 1.02f) {
                IconButton(
                    onClick = { fillScreen = !fillScreen },
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        .testTag("fullscreen_fit_fill_btn")
                ) {
                    Icon(
                        imageVector = if (fillScreen) Icons.Rounded.FitScreen else Icons.Rounded.CropFree,
                        contentDescription = if (fillScreen) "Fit video to screen" else "Fill screen",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.68f), CircleShape)
                    .testTag("fullscreen_exit_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Exit Fullscreen",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = showBackHint,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Text(
                    text = "Tap ✕ to exit full screen",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
}
