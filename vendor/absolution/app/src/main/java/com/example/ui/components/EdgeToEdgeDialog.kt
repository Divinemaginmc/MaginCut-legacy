package com.example.ui.components

import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import com.example.R
import com.example.util.findActivity

/**
 * Drop-in replacement for Compose `Dialog` for full-screen surfaces (Settings, Arcade, Profile,
 * story viewer, search sheets, ...).
 *
 * Compose UI 1.7's `Dialog` sizes its window from `Configuration.screenHeightDp`, which excludes
 * the status-bar / camera-cutout strip, so every full-screen dialog showed a band of the app
 * behind it at the top. It also kept its old size after rotation. This uses a real platform window
 * that is MATCH_PARENT, draws into the cutout, and follows rotation.
 *
 * Honors [DialogProperties.dismissOnBackPress] and [DialogProperties.dismissOnClickOutside]
 * (for content smaller than the screen, which is centred like a normal dialog).
 *
 * @param requestedOrientation optional ActivityInfo.SCREEN_ORIENTATION_* to lock while open
 *   (restored on close), e.g. landscape for landscape games.
 */
@Composable
fun EdgeToEdgeDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    requestedOrientation: Int? = null,
    dimBehind: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val parentComposition = rememberCompositionContext()
    val currentContent by rememberUpdatedState(content)
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    val currentProperties by rememberUpdatedState(properties)

    DisposableEffect(activity, requestedOrientation) {
        val host = activity
        if (host == null || requestedOrientation == null) return@DisposableEffect onDispose { }
        val previous = host.requestedOrientation
        host.requestedOrientation = requestedOrientation
        onDispose { host.requestedOrientation = previous }
    }

    DisposableEffect(activity) {
        val host = activity ?: return@DisposableEffect onDispose { }
        val dialog = ComponentDialog(host, R.style.Theme_EdgeToEdgeDialog)
        dialog.setCancelable(false) // back is routed through the dispatcher below
        dialog.setCanceledOnTouchOutside(false)
        dialog.onBackPressedDispatcher.addCallback(dialog) {
            if (currentProperties.dismissOnBackPress) currentOnDismiss()
        }

        val composeView = ComposeView(host).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setParentCompositionContext(parentComposition)
            setContent {
                // BackHandlers inside the content must bind to this dialog's dispatcher (they get
                // priority over the dismiss fallback registered above because they're added later).
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.activity.compose.LocalOnBackPressedDispatcherOwner provides dialog
                ) {
                val outsideDismiss = dimBehind && currentProperties.dismissOnClickOutside
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (outsideDismiss) {
                                Modifier.pointerInput(Unit) { detectTapGestures { currentOnDismiss() } }
                            } else Modifier
                        )
                ) {
                    Box(
                        modifier = if (outsideDismiss) {
                            // Taps on the content itself must not count as "outside".
                            Modifier.pointerInput(Unit) { detectTapGestures { } }
                        } else Modifier
                    ) {
                        currentContent()
                    }
                }
                }
            }
        }
        dialog.setContentView(
            composeView,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        dialog.window?.let { window ->
            (host as? ViewModelStoreOwner)?.let { window.decorView.setViewTreeViewModelStoreOwner(it) }
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            if (dimBehind) {
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0.55f)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            }
            @Suppress("DEPRECATION")
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }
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

/** Convenience for locking orientation from a game/video's declared orientation. */
object DialogOrientation {
    const val LANDSCAPE = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    const val PORTRAIT = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
}
