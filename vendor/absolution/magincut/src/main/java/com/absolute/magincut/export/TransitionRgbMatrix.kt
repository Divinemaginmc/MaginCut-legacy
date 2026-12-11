package com.absolute.magincut.export

import android.graphics.Matrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbMatrix
import com.absolute.magincut.timeline.TransitionPreset

/**
 * Time-based color matrix for transition-in effects (Dip Black, Fade Mix, Flash White)
 * executed on GPU inside both CompositionPlayer preview and Transformer MP4 export.
 */
@UnstableApi
class TransitionRgbMatrix(
    private val preset: TransitionPreset,
    private val durationUs: Long
) : RgbMatrix {

    private val matrix = FloatArray(16)

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val dur = durationUs.coerceAtLeast(100_000L)
        val t = (presentationTimeUs.coerceAtLeast(0L).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        val ease = 1f - (1f - t) * (1f - t)

        // Reset to 4x4 identity column-major
        for (i in 0 until 16) matrix[i] = 0f
        matrix[0] = 1f
        matrix[5] = 1f
        matrix[10] = 1f
        matrix[15] = 1f

        when (preset) {
            TransitionPreset.NONE, TransitionPreset.ZOOM_IN -> Unit
            TransitionPreset.CROSSFADE, TransitionPreset.DIP_BLACK -> {
                val scale = if (preset == TransitionPreset.CROSSFADE) 0.25f + 0.75f * ease else ease
                matrix[0] = scale
                matrix[5] = scale
                matrix[10] = scale
            }
            TransitionPreset.FLASH_WHITE -> {
                val inv = 1f - ease
                val scale = 1f - 0.5f * inv
                val offset = 0.85f * inv
                matrix[0] = scale
                matrix[5] = scale
                matrix[10] = scale
                matrix[12] = offset
                matrix[13] = offset
                matrix[14] = offset
            }
        }
        return matrix
    }
}

/** Smooth entry zoom-in matrix transformation for Zoom Cut transitions. */
@UnstableApi
class TransitionZoomMatrix(
    private val durationUs: Long
) : MatrixTransformation {
    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val m = Matrix()
        val dur = durationUs.coerceAtLeast(100_000L)
        val t = (presentationTimeUs.coerceAtLeast(0L).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        val ease = 1f - (1f - t) * (1f - t) * (1f - t)
        val s = 1.32f - 0.32f * ease
        m.postScale(s, s)
        return m
    }
}
