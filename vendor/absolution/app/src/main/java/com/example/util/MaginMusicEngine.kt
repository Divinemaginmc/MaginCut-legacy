package com.example.util

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.model.AppStartJingle
import com.example.model.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

object MaginMusicEngine {
    private const val TAG = "MaginMusicEngine"
    private const val SAMPLE_RATE = 24000

    // v-2:2 Sound engine: audio focus, unplug pause and voice ducking (engine/sound/SoundFocus).
    private var lastScope: CoroutineScope? = null
    private var pausedByFocus: MusicTrack? = null
    private val focusListener = object : com.example.engine.sound.SoundFocus.Listener {
        override fun onPause(transient: Boolean) {
            val t = _currentTrack.value
            if (!_isPlaying.value || t == MusicTrack.OFF) return
            pausedByFocus = if (transient) t else null
            _isPlaying.value = false
            playJob?.cancel(); playJob = null
            if (!transient) com.example.engine.sound.SoundFocus.abandonMusic()
        }
        override fun onResume() {
            val t = pausedByFocus ?: return
            val sc = lastScope ?: return
            pausedByFocus = null
            playTrack(t, sc, _volume.value)
        }
    }
    init { com.example.engine.sound.SoundFocus.addListener(focusListener) }

    private var playJob: Job? = null
    private var jingleJob: Job? = null
    private var pausedTrackForMedia: MusicTrack? = null
    private var pausedScopeForMedia: CoroutineScope? = null

    private val _currentTrack = MutableStateFlow(MusicTrack.OFF)
    val currentTrackFlow: StateFlow<MusicTrack> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlayingFlow: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _volume = MutableStateFlow(0.45f)
    val volumeFlow: StateFlow<Float> = _volume.asStateFlow()

    private val _isDuckedForMedia = MutableStateFlow(false)
    val isDuckedForMediaFlow: StateFlow<Boolean> = _isDuckedForMedia.asStateFlow()

    fun setVolume(volume: Float) {
        _volume.value = volume.coerceIn(0f, 1f)
    }

    fun playTrack(
        track: MusicTrack,
        scope: CoroutineScope,
        volume: Float = _volume.value
    ) {
        _volume.value = volume.coerceIn(0f, 1f)
        pausedTrackForMedia = null
        pausedScopeForMedia = null
        _isDuckedForMedia.value = false

        if (track == MusicTrack.OFF) {
            stopTrack()
            return
        }

        if (_currentTrack.value == track && _isPlaying.value && playJob?.isActive == true) {
            return
        }

        playJob?.cancel()
        lastScope = scope
        com.example.engine.sound.SoundFocus.requestMusic()
        _currentTrack.value = track
        _isPlaying.value = true

        playJob = scope.launch(Dispatchers.Default) {
            val pattern = buildTrackLoopPcm(track)
            val chunkSamples = SAMPLE_RATE / 4
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferBytes = maxOf(minBuf * 2, chunkSamples * 2 * 2)

            var audioTrack: AudioTrack? = null
            try {
                audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                audioTrack.play()
                val chunk = ShortArray(chunkSamples)
                var cursor = 0
                while (isActive && _isPlaying.value) {
                    val vol = (_volume.value * com.example.engine.sound.SoundFocus.volumeFactor.value).coerceIn(0f, 1f)
                    for (i in chunk.indices) {
                        val raw = pattern[cursor]
                        chunk[i] = (raw * vol).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                        cursor++
                        if (cursor >= pattern.size) cursor = 0
                    }
                    audioTrack.write(chunk, 0, chunk.size)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Music playback stopped: ${e.message}")
            } finally {
                _isPlaying.value = false
                try {
                    audioTrack?.pause()
                    audioTrack?.flush()
                    audioTrack?.stop()
                    audioTrack?.release()
                } catch (_: Exception) {}
            }
        }
    }

    fun stopTrack() {
        pausedTrackForMedia = null
        pausedScopeForMedia = null
        _isDuckedForMedia.value = false
        _isPlaying.value = false
        _currentTrack.value = MusicTrack.OFF
        playJob?.cancel()
        playJob = null
        pausedByFocus = null
        com.example.engine.sound.SoundFocus.abandonMusic()
    }

    fun pauseForMedia(scope: CoroutineScope) {
        if (_isPlaying.value && _currentTrack.value != MusicTrack.OFF) {
            pausedTrackForMedia = _currentTrack.value
            pausedScopeForMedia = scope
            _isDuckedForMedia.value = true
            _isPlaying.value = false
            playJob?.cancel()
            playJob = null
        }
    }

    fun resumeAfterMedia() {
        val track = pausedTrackForMedia
        val scope = pausedScopeForMedia
        if (track != null && track != MusicTrack.OFF && scope != null && _isDuckedForMedia.value) {
            playTrack(track, scope, _volume.value)
        } else {
            _isDuckedForMedia.value = false
        }
    }

    fun pauseOnBackground() {
        if (_isPlaying.value) {
            _isPlaying.value = false
            playJob?.cancel()
            playJob = null
        }
    }

    fun playAppStartJingle(jingle: AppStartJingle, scope: CoroutineScope, volume: Float = _volume.value) {
        if (jingle == AppStartJingle.OFF) return
        jingleJob?.cancel()
        jingleJob = scope.launch(Dispatchers.Default) {
            var track: AudioTrack? = null
            try {
                val pcm = buildJinglePcm(jingle, volume.coerceIn(0.15f, 1f))
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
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
                    .setBufferSizeInBytes(maxOf(minBuf, pcm.size * 2))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(pcm, 0, pcm.size)
                track.play()
                val durationMs = (pcm.size * 1000L) / SAMPLE_RATE
                delay(durationMs + 100L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Start jingle failed: ${e.message}")
            } finally {
                try {
                    track?.stop()
                    track?.release()
                } catch (_: Exception) {}
            }
        }
    }

    private fun buildJinglePcm(jingle: AppStartJingle, volume: Float): ShortArray {
        val notes: DoubleArray
        val stepSec: Double
        val ringSec: Double
        val warmth: Double
        when (jingle) {
            AppStartJingle.MAGIN_OVERTURE -> {
                notes = doubleArrayOf(392.00, 493.88, 587.33, 783.99, 1174.66)
                stepSec = 0.12
                ringSec = 0.95
                warmth = 0.25
            }
            AppStartJingle.PHONE_HORIZON -> {
                notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50, 987.77, 1318.51)
                stepSec = 0.13
                ringSec = 0.85
                warmth = 0.18
            }
            AppStartJingle.ANIME_CHIME -> {
                notes = doubleArrayOf(587.33, 659.25, 880.00, 1174.66, 1318.51)
                stepSec = 0.11
                ringSec = 0.95
                warmth = 0.30
            }
            AppStartJingle.CYBER_BOOT -> {
                notes = doubleArrayOf(261.63, 392.00, 523.25, 783.99, 1046.50)
                stepSec = 0.09
                ringSec = 0.75
                warmth = 0.35
            }
            AppStartJingle.CRYSTAL_BLOOM -> {
                notes = doubleArrayOf(659.25, 783.99, 987.77, 1318.51, 1567.98)
                stepSec = 0.14
                ringSec = 1.0
                warmth = 0.20
            }
            AppStartJingle.OFF -> return ShortArray(1)
        }

        val stepSamples = (SAMPLE_RATE * stepSec).toInt()
        val tailSamples = (SAMPLE_RATE * ringSec).toInt()
        val buffer = DoubleArray(notes.size * stepSamples + tailSamples)
        for (idx in notes.indices) {
            val f = notes[idx]
            val start = idx * stepSamples
            val len = stepSamples + tailSamples
            for (i in 0 until len) {
                if (start + i >= buffer.size) break
                val t = i.toDouble() / SAMPLE_RATE
                val env = exp(-3.4 * t) * (1.0 - exp(-95.0 * t))
                val wave = 0.68 * sin(2.0 * PI * f * t) +
                    warmth * sin(2.0 * PI * (f * 2.0) * t) +
                    0.12 * sin(2.0 * PI * (f * 0.5) * t)
                buffer[start + i] += wave * env * 0.45
            }
        }
        return ShortArray(buffer.size) { i ->
            val v = tanh(buffer[i] * volume) * Short.MAX_VALUE * 0.85
            v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private data class TrackRecipe(
        val bpm: Int,
        val chords: List<DoubleArray>,
        val arpSteps: Int,
        val stepsPerChord: Int,
        val brightHarmonic: Double,
        val bassGain: Double,
        val pulseKick: Boolean,
        val padMode: Boolean
    )

    private fun recipeFor(track: MusicTrack): TrackRecipe = when (track) {
        MusicTrack.OFF -> TrackRecipe(80, listOf(doubleArrayOf(220.0)), 4, 4, 0.1, 0.1, false, true)
        MusicTrack.NEON_RAIN_LOFI -> TrackRecipe(
            bpm = 82,
            chords = listOf(
                doubleArrayOf(261.63, 329.63, 392.00, 493.88), // Cmaj7
                doubleArrayOf(220.00, 261.63, 329.63, 392.00), // Am7
                doubleArrayOf(174.61, 220.00, 261.63, 349.23), // Fmaj7
                doubleArrayOf(196.00, 246.94, 293.66, 392.00)  // G6
            ),
            arpSteps = 8,
            stepsPerChord = 8,
            brightHarmonic = 0.14,
            bassGain = 0.28,
            pulseKick = true,
            padMode = false
        )
        MusicTrack.SOUL_SOCIETY_MIDNIGHT -> TrackRecipe(
            bpm = 90,
            chords = listOf(
                doubleArrayOf(220.00, 261.63, 329.63, 440.00), // Am
                doubleArrayOf(196.00, 246.94, 293.66, 392.00), // G
                doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
                doubleArrayOf(164.81, 196.00, 246.94, 329.63)  // Em7
            ),
            arpSteps = 8,
            stepsPerChord = 8,
            brightHarmonic = 0.26,
            bassGain = 0.34,
            pulseKick = false,
            padMode = false
        )
        MusicTrack.CYBERPUNK_RECALL -> TrackRecipe(
            bpm = 108,
            chords = listOf(
                doubleArrayOf(146.83, 220.00, 293.66, 349.23), // Dm
                doubleArrayOf(116.54, 174.61, 233.08, 293.66), // Bb
                doubleArrayOf(130.81, 196.00, 261.63, 329.63), // C
                doubleArrayOf(110.00, 164.81, 220.00, 261.63)  // Am
            ),
            arpSteps = 16,
            stepsPerChord = 8,
            brightHarmonic = 0.36,
            bassGain = 0.42,
            pulseKick = true,
            padMode = false
        )
        MusicTrack.ASTRAL_SANCTUARY -> TrackRecipe(
            bpm = 72,
            chords = listOf(
                doubleArrayOf(261.63, 392.00, 493.88, 587.33),
                doubleArrayOf(246.94, 369.99, 440.00, 587.33),
                doubleArrayOf(220.00, 329.63, 392.00, 523.25),
                doubleArrayOf(196.00, 293.66, 392.00, 493.88)
            ),
            arpSteps = 4,
            stepsPerChord = 4,
            brightHarmonic = 0.12,
            bassGain = 0.22,
            pulseKick = false,
            padMode = true
        )
        MusicTrack.GETSUGA_OVERDRIVE -> TrackRecipe(
            bpm = 128,
            chords = listOf(
                doubleArrayOf(164.81, 246.94, 329.63, 493.88), // Em
                doubleArrayOf(130.81, 196.00, 261.63, 392.00), // C
                doubleArrayOf(146.83, 220.00, 293.66, 440.00), // D
                doubleArrayOf(123.47, 185.00, 246.94, 369.99)  // Bm
            ),
            arpSteps = 16,
            stepsPerChord = 8,
            brightHarmonic = 0.40,
            bassGain = 0.45,
            pulseKick = true,
            padMode = false
        )
        MusicTrack.SAKURA_DAWN_WALTZ -> TrackRecipe(
            bpm = 96,
            chords = listOf(
                doubleArrayOf(293.66, 369.99, 440.00, 587.33), // D
                doubleArrayOf(246.94, 293.66, 369.99, 493.88), // Bm
                doubleArrayOf(196.00, 246.94, 293.66, 440.00), // G9
                doubleArrayOf(220.00, 277.18, 329.63, 440.00)  // A
            ),
            arpSteps = 6,
            stepsPerChord = 6,
            brightHarmonic = 0.24,
            bassGain = 0.20,
            pulseKick = false,
            padMode = false
        )
        MusicTrack.OBSIDIAN_FOCUS_FLOW -> TrackRecipe(
            bpm = 92,
            chords = listOf(
                doubleArrayOf(196.00, 246.94, 293.66, 369.99), // Gmaj7
                doubleArrayOf(164.81, 196.00, 246.94, 293.66), // Em7
                doubleArrayOf(130.81, 164.81, 196.00, 246.94), // Cmaj7
                doubleArrayOf(146.83, 220.00, 261.63, 329.63)  // D9sus4
            ),
            arpSteps = 8,
            stepsPerChord = 8,
            brightHarmonic = 0.16,
            bassGain = 0.30,
            pulseKick = true,
            padMode = true
        )
        MusicTrack.STARLIGHT_CASSETTE -> TrackRecipe(
            bpm = 84,
            chords = listOf(
                doubleArrayOf(233.08, 293.66, 349.23, 440.00), // Bbmaj7
                doubleArrayOf(196.00, 233.08, 293.66, 349.23), // Gm7
                doubleArrayOf(155.56, 196.00, 233.08, 293.66), // Ebmaj7
                doubleArrayOf(174.61, 220.00, 261.63, 349.23)  // F6
            ),
            arpSteps = 8,
            stepsPerChord = 8,
            brightHarmonic = 0.20,
            bassGain = 0.30,
            pulseKick = true,
            padMode = false
        )
        MusicTrack.PHONE_HORIZON_THEME -> TrackRecipe(
            bpm = 104,
            chords = listOf(
                doubleArrayOf(261.63, 329.63, 392.00, 523.25), // C
                doubleArrayOf(196.00, 246.94, 293.66, 392.00), // G
                doubleArrayOf(220.00, 261.63, 329.63, 440.00), // Am
                doubleArrayOf(174.61, 220.00, 261.63, 349.23)  // F
            ),
            arpSteps = 8,
            stepsPerChord = 8,
            brightHarmonic = 0.28,
            bassGain = 0.26,
            pulseKick = true,
            padMode = false
        )
        MusicTrack.CRIMSON_DUSK -> TrackRecipe(
            bpm = 100,
            chords = listOf(
                doubleArrayOf(220.00, 261.63, 329.63, 493.88), // Am9
                doubleArrayOf(174.61, 220.00, 261.63, 392.00), // F9
                doubleArrayOf(196.00, 246.94, 293.66, 440.00), // G6
                doubleArrayOf(164.81, 196.00, 246.94, 369.99)  // Em9
            ),
            arpSteps = 8,
            stepsPerChord = 8,
            brightHarmonic = 0.32,
            bassGain = 0.36,
            pulseKick = true,
            padMode = true
        )
    }

    private fun buildTrackLoopPcm(track: MusicTrack): ShortArray {
        val recipe = recipeFor(track)
        val beatSec = 60.0 / recipe.bpm
        val stepSec = beatSec / 2.0
        val totalSteps = recipe.chords.size * recipe.stepsPerChord
        val stepSamples = (SAMPLE_RATE * stepSec).toInt().coerceAtLeast(1)
        val totalSamples = totalSteps * stepSamples
        val mix = DoubleArray(totalSamples)

        for (cIdx in recipe.chords.indices) {
            val chord = recipe.chords[cIdx]
            val chordStartSample = cIdx * recipe.stepsPerChord * stepSamples
            val chordLenSamples = recipe.stepsPerChord * stepSamples

            // Soft continuous pad + warm bass per chord
            for (i in 0 until chordLenSamples) {
                val samplePos = chordStartSample + i
                val t = i.toDouble() / SAMPLE_RATE
                val fadeEnv = minOf(1.0, i / (SAMPLE_RATE * 0.08)) *
                    minOf(1.0, (chordLenSamples - i) / (SAMPLE_RATE * 0.12))
                var pad = 0.0
                for (noteFreq in chord) {
                    pad += sin(2.0 * PI * noteFreq * t)
                }
                pad /= chord.size.toDouble()
                val bassFreq = chord[0] * 0.5
                val bass = sin(2.0 * PI * bassFreq * t) * recipe.bassGain
                val padScale = if (recipe.padMode) 0.34 else 0.18
                mix[samplePos] += (pad * padScale + bass * 0.55) * fadeEnv
            }

            // Pluck / arpeggio steps + rhythmic soft kick
            for (step in 0 until recipe.stepsPerChord) {
                val globalStepStart = chordStartSample + step * stepSamples
                val noteFreq = chord[(step * 3 + cIdx) % chord.size] * if (step % 4 == 3) 2.0 else 1.0
                val pluckLen = minOf(totalSamples - globalStepStart, (stepSamples * 1.9).toInt())
                for (i in 0 until pluckLen) {
                    val t = i.toDouble() / SAMPLE_RATE
                    val env = exp(-5.2 * t) * (1.0 - exp(-110.0 * t))
                    val pluck = sin(2.0 * PI * noteFreq * t) +
                        recipe.brightHarmonic * sin(2.0 * PI * (noteFreq * 2.0) * t)
                    mix[globalStepStart + i] += pluck * env * 0.24
                }

                if (recipe.pulseKick && step % 2 == 0) {
                    val kickLen = minOf(totalSamples - globalStepStart, (SAMPLE_RATE * 0.12).toInt())
                    for (i in 0 until kickLen) {
                        val t = i.toDouble() / SAMPLE_RATE
                        val freq = 115.0 * exp(-22.0 * t) + 45.0
                        val env = exp(-26.0 * t)
                        mix[globalStepStart + i] += sin(2.0 * PI * freq * t) * env * 0.28
                    }
                }
            }
        }

        // Crossfade first and last 32ms for seamless loop
        val fadeSamples = minOf((SAMPLE_RATE * 0.032).toInt(), totalSamples / 8)
        for (i in 0 until fadeSamples) {
            val alpha = i.toDouble() / fadeSamples.toDouble()
            mix[i] *= alpha
            mix[totalSamples - 1 - i] *= alpha
        }

        return ShortArray(totalSamples) { idx ->
            val v = tanh(mix[idx]) * Short.MAX_VALUE * 0.80
            v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}
