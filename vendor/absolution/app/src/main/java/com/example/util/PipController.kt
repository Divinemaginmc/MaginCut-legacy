package com.example.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Bridge between [com.example.MainActivity] (which owns Android's system Picture-in-Picture mode)
 * and the floating video mini player.
 *
 * - The mini player sets [hasActiveVideo] while it is on screen, so leaving the app (Home / recents)
 *   moves the video into a resizable system PiP window that keeps playing outside the app.
 * - [isInPipMode] is true while the activity is shown as a PiP window; the UI then renders only the
 *   video, full size.
 * - [pauseSignal] is bumped when the app goes to the background without PiP (or the PiP window is
 *   dismissed) so the video doesn't keep playing invisibly.
 */
object PipController {
    var isInPipMode by mutableStateOf(false)
    var hasActiveVideo by mutableStateOf(false)
    /** Width / height of the active video, so the system PiP window is portrait for portrait videos. */
    var videoAspectRatio by mutableStateOf(16f / 9f)
    var pauseSignal by mutableIntStateOf(0)

    /** Installed by MainActivity; returns true if the system PiP window was opened. */
    var enterRequest: (() -> Boolean)? = null

    /** True when the device supports system PiP (set by MainActivity). */
    var isSupported by mutableStateOf(false)

    fun requestEnter(): Boolean = enterRequest?.invoke() ?: false

    fun requestPause() {
        pauseSignal += 1
    }
}
