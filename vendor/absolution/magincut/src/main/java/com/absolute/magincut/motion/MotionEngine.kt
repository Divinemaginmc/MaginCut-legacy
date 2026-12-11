package com.absolute.magincut.motion

import kotlin.math.min
import kotlin.math.sin

/** Values are pure functions of timeline time: no wall-clock animation state. */
enum class MotionPreset(val label: String) {
    NONE("Static"),
    RISE("Rise"),
    POP("Pop"),
    FADE("Fade"),
    TYPEWRITER("Typewriter"),
    SLIDE_LEFT("Slide"),
    BOUNCE("Bounce");

    companion object {
        fun fromId(raw: String?): MotionPreset = entries.firstOrNull { it.name == raw } ?: RISE
    }
}

enum class TitlePlacement(val label: String, val anchorY: Float) {
    TOP("Top", 0.62f),
    CENTER("Center", 0.0f),
    BOTTOM("Bottom", -0.62f);

    companion object {
        fun fromId(raw: String?): TitlePlacement = entries.firstOrNull { it.name == raw } ?: CENTER
    }
}

data class MotionFrame(
    val visible: Boolean,
    val alpha: Float = 0f,
    val scale: Float = 1f,
    /** Horizontal displacement relative to the video viewport width. */
    val offsetX: Float = 0f,
    /** Vertical displacement relative to the video viewport height. */
    val offsetY: Float = 0f,
    val revealedFraction: Float = 1f
)

/** Time is a half-open interval [startUs, endUs) in project timeline microseconds. */
fun motionFrame(preset: MotionPreset, startUs: Long, endUs: Long, timeUs: Long): MotionFrame {
    if (startUs < 0 || endUs <= startUs || timeUs < startUs || timeUs >= endUs) {
        return MotionFrame(false)
    }
    if (preset == MotionPreset.NONE) {
        return MotionFrame(visible = true, alpha = 1f, scale = 1f)
    }
    val duration = endUs - startUs
    val ramp = min(550_000L, (duration / 2).coerceAtLeast(1L))
    val enter = ((timeUs - startUs).toDouble() / ramp).coerceIn(0.0, 1.0).toFloat()
    val exit = ((endUs - timeUs).toDouble() / ramp).coerceIn(0.0, 1.0).toFloat()
    val ease = 1f - (1f - enter) * (1f - enter) * (1f - enter)
    val alpha = min(enter * 2f, 1f) * exit
    return when (preset) {
        MotionPreset.NONE -> MotionFrame(true, 1f)
        MotionPreset.RISE -> MotionFrame(true, alpha, 1f, offsetY = (1f - ease) * 0.09f)
        MotionPreset.POP -> MotionFrame(true, alpha, 0.66f + 0.34f * ease)
        MotionPreset.FADE -> MotionFrame(true, alpha)
        MotionPreset.TYPEWRITER -> MotionFrame(true, alpha, revealedFraction = enter)
        MotionPreset.SLIDE_LEFT -> MotionFrame(true, alpha, offsetX = (1f - ease) * 0.18f)
        MotionPreset.BOUNCE -> {
            val overshoot = 1f + (sin(enter * Math.PI) * 0.16f * (1f - enter * 0.4f)).toFloat()
            MotionFrame(true, alpha, scale = if (enter < 1f) overshoot else 1f)
        }
    }
}
