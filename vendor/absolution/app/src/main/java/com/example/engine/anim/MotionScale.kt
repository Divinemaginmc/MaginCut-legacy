package com.example.engine.anim

import android.provider.Settings
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.compositionContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

/**
 * Animation engine admin: **one dial for every animation in the app.**
 *
 * Compose reads a [MotionDurationScale] from the coroutine context of each animation (animate*AsState,
 * Animatable, transitions, infinite transitions…). We give the window's recomposer our own scale, so
 * Director → Motion Lab → "Motion speed" changes the speed of all of them at once. Android's
 * "Animator duration scale" developer setting (and Remove animations = 0) is multiplied in, because
 * providing our own scale replaces Compose's built-in reader of that setting.
 */
object AbsMotionScale : MotionDurationScale {
    /** From Motion Lab: duration multiplier (0.5 = twice as fast). */
    @Volatile var app: Float = 1f
    /** From Android settings. */
    @Volatile var system: Float = 1f

    override val scaleFactor: Float get() = app * system

    @Volatile var installed = false
        private set

    fun refreshSystem(a: ComponentActivity) {
        system = runCatching { Settings.Global.getFloat(a.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
    }

    /** Call in onCreate before setContent. If anything fails the app simply uses Compose's default recomposer. */
    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    fun install(a: ComponentActivity) {
        runCatching {
            refreshSystem(a)
            val content = a.findViewById<ViewGroup>(android.R.id.content)
            content.compositionContext = content.createLifecycleAwareWindowRecomposer(this, a.lifecycle)
            installed = true
        }
    }
}
