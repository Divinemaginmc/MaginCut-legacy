package com.absolute.maginx.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.util.Log
import com.absolute.maginx.voice.EdgeTts
import com.absolute.maginx.voice.StreamElementsTts
import com.absolute.maginx.voice.VoicePreset
import com.absolute.maginx.voice.VoicePresets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Human-sounding voice for MAGIN X (replaces the robotic Android TTS).
 * Chain per piece of text: Microsoft Edge neural voice (free, no key) → Amazon Polly via StreamElements
 * → Android TTS as the offline last resort. Long answers are split into pieces; the next piece is
 * fetched while the current one plays, so speech starts fast and flows without gaps.
 */
class Speaker(context: Context, private val presetOf: () -> VoicePreset) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var player: MediaPlayer? = null

    /** Which engine voiced the last piece ("Edge neural · Shadow Monarch"), for the voice screen. */
    @Volatile var lastEngine: String = ""
        private set

    private var ttsReady = false
    private val tts: TextToSpeech = TextToSpeech(app) { status -> ttsReady = status == TextToSpeech.SUCCESS }

    init {
        runCatching { tts.setLanguage(Locale.getDefault()) }
    }

    fun speak(markdown: String) = speak(markdown, presetOf())

    fun speak(markdown: String, preset: VoicePreset) {
        stop()
        val text = PromptBuilder.voiceText(markdown).take(6000)
        if (text.isBlank()) return
        val voice = if (VoicePresets.looksJapanese(text)) preset.japaneseVoice else preset.edgeVoice
        val parts = VoicePresets.chunks(text)
        if (parts.isEmpty()) return
        job = scope.launch {
            run {
                var next = async(Dispatchers.IO) { synth(parts[0], voice, preset) }
                for (i in parts.indices) {
                    val clip = next.await()
                    if (i + 1 < parts.size) {
                        val piece = parts[i + 1]
                        next = async(Dispatchers.IO) { synth(piece, voice, preset) }
                    }
                    if (clip == null) {
                        fallback(parts.drop(i).joinToString(" "), preset)
                        break
                    }
                    play(clip)
                }
            }
        }
    }

    private suspend fun synth(text: String, voice: String, preset: VoicePreset): ByteArray? {
        EdgeTts.synthesize(text, voice, preset.rate, preset.pitch)?.let {
            lastEngine = "Edge neural · ${preset.name}"
            return it
        }
        StreamElementsTts.synthesize(text, preset.polly)?.let {
            lastEngine = "Polly · ${preset.polly}"
            return it
        }
        return null
    }

    private suspend fun play(bytes: ByteArray) {
        val f = File(app.cacheDir, "mx_voice_${System.nanoTime()}.mp3")
        withContext(Dispatchers.IO) { f.writeBytes(bytes) }
        val mp = MediaPlayer()
        player = mp
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                cont.invokeOnCancellation { runCatching { mp.stop() } }
                try {
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    mp.setDataSource(f.absolutePath)
                    mp.setOnCompletionListener { if (cont.isActive) cont.resume(Unit) }
                    mp.setOnErrorListener { _, _, _ ->
                        if (cont.isActive) cont.resume(Unit)
                        true
                    }
                    mp.prepare()
                    mp.start()
                } catch (e: Exception) {
                    Log.d("MaginX", "voice playback: ${e.message}")
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        } finally {
            runCatching { mp.release() }
            if (player === mp) player = null
            runCatching { f.delete() }
        }
    }

    /** Offline last resort: Android's own voice, tuned a little per preset. */
    private suspend fun fallback(text: String, preset: VoicePreset) {
        if (!ttsReady) return
        lastEngine = "Android voice (offline fallback)"
        runCatching {
            tts.setPitch(preset.ttsPitch)
            tts.setSpeechRate(preset.ttsRate)
            tts.speak(text.take(3800), TextToSpeech.QUEUE_FLUSH, null, "mx-${System.currentTimeMillis()}")
        }
        delay(400)
        while (runCatching { tts.isSpeaking }.getOrDefault(false)) delay(250)
    }

    fun isSpeaking(): Boolean = job?.isActive == true || runCatching { tts.isSpeaking }.getOrDefault(false)

    fun stop() {
        job?.cancel()
        job = null
        runCatching { player?.stop() }
        runCatching { tts.stop() }
    }

    fun shutdown() {
        stop()
        scope.cancel()
        runCatching { tts.shutdown() }
    }
}
