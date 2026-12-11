package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Offline procedural ambient audio mixer (Rain, Vinyl Crackle, Cyber Hum)
 * synthesized via native Android AudioTrack PCM streams plus 15ms haptic pulse helpers.
 */
object ProceduralAmbientMixer {
    private const val SAMPLE_RATE = 22050
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var playJob: Job? = null
    @Volatile
    private var rainLevel: Float = 0f
    @Volatile
    private var vinylLevel: Float = 0f
    @Volatile
    private var cyberLevel: Float = 0f
    @Volatile
    private var masterMuted: Boolean = false

    private val _isPlaying = MutableStateFlow(false)
    val isPlayingFlow: StateFlow<Boolean> = _isPlaying.asStateFlow()

    fun updateLevels(rain: Float, vinyl: Float, cyber: Float, muted: Boolean = masterMuted) {
        rainLevel = rain.coerceIn(0f, 1f)
        vinylLevel = vinyl.coerceIn(0f, 1f)
        cyberLevel = cyber.coerceIn(0f, 1f)
        masterMuted = muted
        val shouldPlay = !masterMuted && (rainLevel > 0.02f || vinylLevel > 0.02f || cyberLevel > 0.02f)
        if (shouldPlay && playJob?.isActive != true) {
            startEngine()
        } else if (!shouldPlay && playJob?.isActive == true) {
            stopEngine()
        }
    }

    fun setMuted(muted: Boolean) {
        updateLevels(rainLevel, vinylLevel, cyberLevel, muted)
    }

    fun pauseOnBackground() {
        if (playJob?.isActive == true) {
            stopEngine()
        }
    }

    fun resumeIfConfigured(rain: Float, vinyl: Float, cyber: Float) {
        updateLevels(rain, vinyl, cyber, masterMuted)
    }

    private fun startEngine() {
        stopEngine()
        _isPlaying.value = true
        playJob = engineScope.launch {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(SAMPLE_RATE / 4)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (_: Throwable) {
                _isPlaying.value = false
                return@launch
            }

            try {
                track.play()
                val chunk = ShortArray(1024)
                var rainFilter = 0f
                var vinylWarmFilter = 0f
                var phase1 = 0.0
                var phase2 = 0.0
                var lfoPhase = 0.0
                var crackleHold = 0f
                var crackleDecay = 0
                val rng = Random(System.currentTimeMillis())

                while (isActive && !masterMuted &&
                    (rainLevel > 0.02f || vinylLevel > 0.02f || cyberLevel > 0.02f)
                ) {
                    val rAmt = rainLevel
                    val vAmt = vinylLevel
                    val cAmt = cyberLevel

                    for (i in chunk.indices) {
                        // Rain: low-pass filtered white noise + soft droplet shimmer
                        val white = rng.nextFloat() * 2f - 1f
                        rainFilter = rainFilter * 0.86f + white * 0.14f
                        val droplet = if (rng.nextInt(900) == 0) (rng.nextFloat() - 0.5f) * 0.35f else 0f
                        val rainSample = (rainFilter * 1.45f + droplet) * rAmt * 0.42f

                        // Vinyl crackle: warm low hiss + sparse dust pops
                        val warmNoise = rng.nextFloat() * 2f - 1f
                        vinylWarmFilter = vinylWarmFilter * 0.94f + warmNoise * 0.06f
                        if (crackleDecay <= 0 && rng.nextInt(650) == 0) {
                            crackleHold = (rng.nextFloat() * 2f - 1f) * 0.72f
                            crackleDecay = rng.nextInt(6, 22)
                        }
                        val popSample = if (crackleDecay > 0) {
                            crackleDecay--
                            crackleHold *= 0.80f
                            crackleHold
                        } else 0f
                        val vinylSample = (vinylWarmFilter * 0.55f + popSample) * vAmt * 0.45f

                        // Cyber hum: detuned sub-harmonic neon pad + slow LFO sweep
                        phase1 += (2.0 * PI * 65.41) / SAMPLE_RATE // C2
                        phase2 += (2.0 * PI * 98.00) / SAMPLE_RATE // G2
                        lfoPhase += (2.0 * PI * 0.18) / SAMPLE_RATE
                        if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
                        if (phase2 > 2.0 * PI) phase2 -= 2.0 * PI
                        if (lfoPhase > 2.0 * PI) lfoPhase -= 2.0 * PI
                        val lfo = 0.65f + 0.35f * sin(lfoPhase).toFloat()
                        val cyberWave = (sin(phase1).toFloat() * 0.65f + sin(phase2).toFloat() * 0.35f) * lfo
                        val cyberSample = cyberWave * cAmt * 0.24f

                        val mixed = (rainSample + vinylSample + cyberSample).coerceIn(-0.92f, 0.92f)
                        chunk[i] = (mixed * Short.MAX_VALUE).toInt().toShort()
                    }
                    track.write(chunk, 0, chunk.size)
                }
            } catch (_: Throwable) {
            } finally {
                _isPlaying.value = false
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
            }
        }
    }

    private fun stopEngine() {
        playJob?.cancel()
        playJob = null
        _isPlaying.value = false
    }
}

fun triggerHapticPulse(context: Context?, durationMs: Long = 15L) {
    if (context == null) return
    if (com.example.ui.cinema.Trailer.showing != null) return // no vibrations while the trailer plays
    runCatching {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(durationMs.coerceIn(8L, 80L), VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs.coerceIn(8L, 80L))
            }
        }
    }
}
