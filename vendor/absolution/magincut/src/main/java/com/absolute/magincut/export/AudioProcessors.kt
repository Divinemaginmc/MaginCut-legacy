package com.absolute.magincut.export

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Pure PCM 16-bit audio gain + optional fade-in / fade-out processor.
 * Used identically for per-clip audio volume/mute and background music track mixing.
 */
@UnstableApi
class GainFadeAudioProcessor(
    private val gain: Float,
    private val totalDurationUs: Long = 0L,
    private val fadeInUs: Long = 0L,
    private val fadeOutUs: Long = 0L
) : BaseAudioProcessor() {

    private var processedFrames: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return super.isActive() && (gain != 1.0f || fadeInUs > 0L || fadeOutUs > 0L)
    }

    override fun onFlush() {
        processedFrames = 0L
    }

    override fun onReset() {
        processedFrames = 0L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)

        while (inputBuffer.remaining() >= 2) {
            val frameIndex = processedFrames / channels
            val timeUs = (frameIndex * 1_000_000L) / sampleRate
            var factor = gain.coerceIn(0f, 2.5f)
            if (fadeInUs > 0L && timeUs < fadeInUs) {
                factor *= (timeUs.toFloat() / fadeInUs.toFloat()).coerceIn(0f, 1f)
            }
            if (fadeOutUs > 0L && totalDurationUs > fadeOutUs && timeUs > totalDurationUs - fadeOutUs) {
                val remUs = (totalDurationUs - timeUs).coerceAtLeast(0L)
                factor *= (remUs.toFloat() / fadeOutUs.toFloat()).coerceIn(0f, 1f)
            }
            val sample = inputBuffer.short.toInt()
            val scaled = (sample * factor).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outputBuffer.putShort(scaled.toShort())
            processedFrames++
        }
        if (inputBuffer.hasRemaining()) {
            outputBuffer.put(inputBuffer)
        }
        outputBuffer.flip()
    }
}
