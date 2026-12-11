package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.model.AlarmSoundPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object AlarmSoundPlayer {
    private const val TAG = "AlarmSoundPlayer"
    private const val SAMPLE_RATE = 44100

    private var activeJob: Job? = null
    private var activeRingtone: Ringtone? = null

    fun playAlarm(
        context: Context,
        preference: AlarmSoundPreference,
        loop: Boolean = true,
        scope: CoroutineScope
    ) {
        stopAlarm(context)
        activeJob = scope.launch(Dispatchers.Default) {
            triggerVibration(context, loop)
            try {
                if (preference == AlarmSoundPreference.SILENT) {
                    if (loop) {
                        while (isActive) {
                            delay(2000L)
                            triggerVibration(context, loop = false)
                        }
                    }
                } else if (preference == AlarmSoundPreference.SYSTEM_DEFAULT) {
                    playSystemRingtone(context, loop)
                } else {
                    do {
                        playSynthesizedSound(preference)
                        if (loop && isActive) {
                            delay(1200L)
                        }
                    } while (loop && isActive)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed playing alarm sound", e)
            } finally {
                stopSystemRingtone()
            }
        }
    }

    fun previewSound(context: Context, preference: AlarmSoundPreference, scope: CoroutineScope) {
        stopAlarm(context)
        activeJob = scope.launch(Dispatchers.Default) {
            try {
                triggerVibration(context, loop = false)
                if (preference == AlarmSoundPreference.SILENT) {
                    // Vibration only
                } else if (preference == AlarmSoundPreference.SYSTEM_DEFAULT) {
                    playSystemRingtone(context, loop = false)
                } else {
                    playSynthesizedSound(preference)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed previewing sound", e)
            }
        }
    }

    fun stopAlarm(context: Context) {
        activeJob?.cancel()
        activeJob = null
        stopSystemRingtone()
        stopVibration(context)
    }

    private fun playSystemRingtone(context: Context, loop: Boolean) {
        try {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            val ringtone = RingtoneManager.getRingtone(context.applicationContext, alarmUri)
            activeRingtone = ringtone
            ringtone?.play()
        } catch (e: Exception) {
            Log.w(TAG, "Ringtone play error, falling back to Zen Bell synthesis", e)
            playSynthesizedSound(AlarmSoundPreference.ZEN_BELL)
        }
    }

    private fun stopSystemRingtone() {
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {}
        activeRingtone = null
    }

    private fun triggerVibration(context: Context, loop: Boolean) {
        try {
            val pattern = if (loop) {
                longArrayOf(0, 500, 300, 500, 800)
            } else {
                longArrayOf(0, 250, 150, 250)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                val effect = VibrationEffect.createWaveform(pattern, if (loop) 0 else -1)
                vibratorManager?.vibrate(CombinedVibration.createParallel(effect))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, if (loop) 0 else -1))
                } else {
                    vibrator?.vibrate(pattern, if (loop) 0 else -1)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Vibration failed", e)
        }
    }

    private fun stopVibration(context: Context) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.cancel()
            }
        } catch (_: Exception) {}
    }

    private fun playSynthesizedSound(preference: AlarmSoundPreference) {
        if (preference == AlarmSoundPreference.SILENT) return
        val pcm = when (preference) {
            AlarmSoundPreference.ZEN_BELL -> generateZenBellPcm()
            AlarmSoundPreference.GENTLE_MELODY -> generateGentleMelodyPcm()
            AlarmSoundPreference.DIGITAL_PULSE -> generateDigitalPulsePcm()
            AlarmSoundPreference.COSMIC_CHIME -> generateCosmicChimePcm()
            AlarmSoundPreference.MARIMBA_PHONE -> generateMarimbaPhonePcm()
            AlarmSoundPreference.CYBER_RING -> generateCyberRingPcm()
            AlarmSoundPreference.GLASS_RIPPLE -> generateGlassRipplePcm()
            AlarmSoundPreference.ANIME_BELL -> generateAnimeBellPcm()
            AlarmSoundPreference.SYSTEM_DEFAULT,
            AlarmSoundPreference.SILENT -> generateZenBellPcm()
        }

        val minBufferSize = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufferSize, pcm.size * 2)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            val durationMs = (pcm.size * 1000L) / SAMPLE_RATE
            Thread.sleep(durationMs + 80)
        } catch (_: InterruptedException) {
        } finally {
            try {
                track.stop()
                track.release()
            } catch (_: Exception) {}
        }
    }

    private fun generateZenBellPcm(): ShortArray {
        val durationSec = 1.8
        val numSamples = (SAMPLE_RATE * durationSec).toInt()
        val buffer = ShortArray(numSamples)
        val baseFreq = 528.0 // Harmonic frequency (C5)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val envelope = exp(-2.2 * t)
            val wave1 = sin(2.0 * PI * baseFreq * t)
            val wave2 = 0.5 * sin(2.0 * PI * baseFreq * 2.0 * t)
            val wave3 = 0.25 * sin(2.0 * PI * baseFreq * 3.0 * t)
            val sample = ((wave1 + wave2 + wave3) / 1.75 * envelope * Short.MAX_VALUE * 0.85).toInt()
            buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return buffer
    }

    private fun generateGentleMelodyPcm(): ShortArray {
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50) // C5, E5, G5, C6
        val noteDuration = 0.35
        val noteSamples = (SAMPLE_RATE * noteDuration).toInt()
        val totalSamples = noteSamples * notes.size
        val buffer = ShortArray(totalSamples)

        for (n in notes.indices) {
            val freq = notes[n]
            for (i in 0 until noteSamples) {
                val t = i.toDouble() / SAMPLE_RATE
                val envelope = (1.0 - t / noteDuration) * exp(-1.5 * t)
                val wave = sin(2.0 * PI * freq * t) + 0.3 * sin(4.0 * PI * freq * t)
                val sample = (wave * 0.7 * envelope * Short.MAX_VALUE * 0.85).toInt()
                buffer[n * noteSamples + i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return buffer
    }

    private fun generateDigitalPulsePcm(): ShortArray {
        val durationSec = 1.0
        val numSamples = (SAMPLE_RATE * durationSec).toInt()
        val buffer = ShortArray(numSamples)

        val pulse1Start = 0
        val pulse1End = (SAMPLE_RATE * 0.18).toInt()
        val pulse2Start = (SAMPLE_RATE * 0.28).toInt()
        val pulse2End = (SAMPLE_RATE * 0.46).toInt()

        for (i in 0 until numSamples) {
            val inPulse1 = i in pulse1Start until pulse1End
            val inPulse2 = i in pulse2Start until pulse2End
            if (inPulse1 || inPulse2) {
                val pulseT = if (inPulse1) (i - pulse1Start).toDouble() / SAMPLE_RATE else (i - pulse2Start).toDouble() / SAMPLE_RATE
                val freq = if (inPulse1) 880.0 else 1174.66
                val wave = sin(2.0 * PI * freq * pulseT)
                val sample = (wave * Short.MAX_VALUE * 0.8).toInt()
                buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            } else {
                buffer[i] = 0
            }
        }
        return buffer
    }

    private fun generateCosmicChimePcm(): ShortArray {
        val durationSec = 2.0
        val numSamples = (SAMPLE_RATE * durationSec).toInt()
        val buffer = ShortArray(numSamples)
        val f1 = 432.0
        val f2 = 648.0 // Perfect 5th

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE
            val envelope = exp(-1.8 * t)
            val wave = 0.6 * sin(2.0 * PI * f1 * t) + 0.4 * sin(2.0 * PI * f2 * t)
            val sample = (wave * envelope * Short.MAX_VALUE * 0.85).toInt()
            buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return buffer
    }

    private fun generateMarimbaPhonePcm(): ShortArray {
        val notes = doubleArrayOf(587.33, 739.99, 880.0, 1174.66, 987.77, 1174.66)
        val noteDur = 0.19
        val noteSamples = (SAMPLE_RATE * noteDur).toInt()
        val tailSamples = (SAMPLE_RATE * 0.45).toInt()
        val buffer = ShortArray(notes.size * noteSamples + tailSamples)
        for (idx in notes.indices) {
            val freq = notes[idx]
            val start = idx * noteSamples
            val len = noteSamples + tailSamples
            for (i in 0 until len) {
                if (start + i >= buffer.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-5.2 * t) * (1.0 - exp(-90.0 * t))
                val wave = 0.72 * sin(2.0 * PI * freq * t) +
                    0.22 * sin(2.0 * PI * freq * 2.0 * t) +
                    0.08 * sin(2.0 * PI * freq * 3.98 * t)
                val add = (wave * env * Short.MAX_VALUE * 0.52).toInt()
                val mixed = buffer[start + i].toInt() + add
                buffer[start + i] = mixed.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return buffer
    }

    private fun generateCyberRingPcm(): ShortArray {
        val notes = doubleArrayOf(659.25, 987.77, 1318.51, 987.77, 1567.98)
        val stepSamples = (SAMPLE_RATE * 0.14).toInt()
        val decaySamples = (SAMPLE_RATE * 0.32).toInt()
        val buffer = ShortArray(notes.size * stepSamples + decaySamples)
        for (idx in notes.indices) {
            val freq = notes[idx]
            val start = idx * stepSamples
            val len = stepSamples + decaySamples
            for (i in 0 until len) {
                if (start + i >= buffer.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-4.8 * t) * (1.0 - exp(-120.0 * t))
                val sub = sin(2.0 * PI * (freq * 0.5) * t) * 0.35
                val lead = sin(2.0 * PI * freq * t) * 0.55 + sin(2.0 * PI * freq * 2.0 * t) * 0.18
                val add = ((lead + sub) * env * Short.MAX_VALUE * 0.55).toInt()
                buffer[start + i] = (buffer[start + i].toInt() + add)
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return buffer
    }

    private fun generateGlassRipplePcm(): ShortArray {
        val notes = doubleArrayOf(783.99, 987.77, 1174.66, 1567.98, 1975.53)
        val stepSamples = (SAMPLE_RATE * 0.16).toInt()
        val tailSamples = (SAMPLE_RATE * 0.55).toInt()
        val buffer = ShortArray(notes.size * stepSamples + tailSamples)
        for (idx in notes.indices) {
            val freq = notes[idx]
            val start = idx * stepSamples
            for (i in 0 until stepSamples + tailSamples) {
                if (start + i >= buffer.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-3.6 * t) * (1.0 - exp(-100.0 * t))
                val wave = 0.75 * sin(2.0 * PI * freq * t) + 0.25 * sin(2.0 * PI * freq * 2.5 * t)
                val add = (wave * env * Short.MAX_VALUE * 0.45).toInt()
                buffer[start + i] = (buffer[start + i].toInt() + add)
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return buffer
    }

    private fun generateAnimeBellPcm(): ShortArray {
        val notes = doubleArrayOf(587.33, 659.25, 880.0, 1046.50, 1318.51)
        val stepSamples = (SAMPLE_RATE * 0.18).toInt()
        val tailSamples = (SAMPLE_RATE * 0.70).toInt()
        val buffer = ShortArray(notes.size * stepSamples + tailSamples)
        for (idx in notes.indices) {
            val freq = notes[idx]
            val start = idx * stepSamples
            for (i in 0 until stepSamples + tailSamples) {
                if (start + i >= buffer.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-2.9 * t) * (1.0 - exp(-95.0 * t))
                val wave = 0.65 * sin(2.0 * PI * freq * t) +
                    0.25 * sin(2.0 * PI * freq * 2.0 * t) +
                    0.12 * sin(2.0 * PI * freq * 3.0 * t)
                val add = (wave * env * Short.MAX_VALUE * 0.48).toInt()
                buffer[start + i] = (buffer[start + i].toInt() + add)
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return buffer
    }
}
