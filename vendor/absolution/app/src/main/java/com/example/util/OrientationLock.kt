package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * While this composable is in the composition and [landscape] is true, the screen rotates to
 * landscape (either way up, following the sensor) — like YouTube does for a wide video in
 * fullscreen. The previous orientation setting is restored when it leaves the composition.
 * MainActivity handles orientation config changes itself, so playback is not restarted.
 */
@Composable
fun LockLandscapeWhileVisible(landscape: Boolean) {
    val context = LocalContext.current
    DisposableEffect(context, landscape) {
        val activity = context.findActivity()
        if (activity == null || !landscape) {
            onDispose { }
        } else {
            val previous = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { activity.requestedOrientation = previous }
        }
    }
}
