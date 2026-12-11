package com.example.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.util.LruCache
import com.example.ai.magin.MaginConnectivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * 🎙️ MAGIN Neural Voice — the engine that replaced the robotic Android TTS.
 *
 * Fetch chain per line (zero server of our own):
 *   1. in-memory cache (same character + same words = instant replay)
 *   2. 🎭 Groq Orpheus — acted, emotional voice per mob ([GroqTts], disk-cached, daily-budgeted)
 *   3. Microsoft Edge neural voice over a native WebSocket ([EdgeTts])
 *   4. Pollinations keyed backup ([PollinationsTts])
 *   5. Kokoro-82M offline pack, if the user downloaded it ([KokoroVoiceCore])
 *   6. StreamElements / Amazon Polly ([StreamElementsTts])
 *   → null: the queue falls back to Android TextToSpeech as the very last resort.
 * Studio mastering + jaw sync happen in the WebView (`assets/mobs3d/voice.js`).
 */
object NeuralVoice {
    private const val TAG = "NeuralVoice"
    private const val PREFS = "absolution_voice"

    /** [rate] = stage playback speed, [fx] = stage filter override (Orpheus clips carry their own). */
    class Clip(val bytes: ByteArray, val mime: String, val source: String, val rate: Float = 1f, val fx: String? = null)

    @Volatile private var app: Context? = null
    /** Voices only start after the user's first tap in the app (autoplay etiquette). */
    @Volatile var unlocked: Boolean = false
        private set

    private val _enabled = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabled.asStateFlow()

    /** characterId → engine that voiced its last line ("Edge neural", "Kokoro offline"…), for the Brains drawer. */
    private val _engines = MutableStateFlow<Map<String, String>>(emptyMap())
    val engines: StateFlow<Map<String, String>> = _engines.asStateFlow()

    private val cache = object : LruCache<String, Clip>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Clip): Int = value.bytes.size
    }

    fun attach(context: Context) {
        val c = context.applicationContext
        app = c
        _enabled.value = enabled(c)
        _smooth.value = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("smooth_mode", false)
        KokoroVoiceCore.init(c)
        GroqTts.attach(c)
    }

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("voices_on", true) // ON by default

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("voices_on", on).apply()
        _enabled.value = on
        if (!on) VoiceQueueManager.stopAll()
    }

    fun toggle(context: Context): Boolean { val n = !enabled(context); setEnabled(context, n); return n }

    // ---- 🎚️ Voice Lab: Smooth mode (studio EQ + light room only, playback at exactly 1.0×)
    private val _smooth = MutableStateFlow(false)
    val smoothFlow: StateFlow<Boolean> = _smooth.asStateFlow()
    val smooth: Boolean get() = _smooth.value

    fun setSmooth(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("smooth_mode", on).apply()
        _smooth.value = on
    }

    fun unlock() { unlocked = true }

    val isOn: Boolean get() = _enabled.value

    /** Renders [clean] (already passed through [VoiceText.clean]) in [ch]'s voice. */
    suspend fun render(
        ch: VoiceCharacter,
        tagged: String,
        priority: VoiceQueueManager.Priority = VoiceQueueManager.Priority.REPLY
    ): Clip? {
        if (tagged.isBlank()) return null
        val key = ch.id + "|" + tagged
        cache.get(key)?.let { return it }
        // v-2:2 Voice router: ONE disk cache for every engine's clips (repeat lines cost no API calls).
        VoiceDiskCache.read(app, key)?.let { cache.put(key, it); _engines.value = _engines.value + (ch.id to it.source + " (cached)"); return it }
        val online = MaginConnectivity.isOnline
        // Orpheus [tags] are performed by Groq only; every other engine gets them stripped.
        val clean = GroqTts.stripTags(tagged)
        if (clean.isBlank()) return null
        var clip: Clip? = null
        if (online && GroqTts.hasKey && com.example.engine.ops.RemoteConfig.bool("ai.groq", true)) {
            clip = runCatching { GroqTts.synthesize(ch, tagged, priority) }.getOrNull()
                ?.let { Clip(it, "audio/wav", "Groq Orpheus · ${ch.groqVoice}", com.example.ai.brains.Variety.rateJitter(ch.groqRate), ch.groqFx) }
        }
        if (clip == null && online) {
            clip = runCatching { EdgeTts.synthesize(clean, ch.edgeVoice, ch.rate, ch.pitch) }.getOrNull()
                ?.let { Clip(it, "audio/mpeg", "Edge neural · ${ch.edgeVoice.removePrefix("en-").substringBefore("Neural")}") }
        }
        if (clip == null && online) {
            clip = runCatching { PollinationsTts.synthesize(ch, clean) }.getOrNull()
                ?.let { Clip(it, "audio/mpeg", "Pollinations backup") }
        }
        if (clip == null && app?.let { KokoroVoiceCore.installed(it) } == true) {
            clip = runCatching { KokoroVoiceCore.synthesize(clean, ch.kokoroVoice, ch.kokoroSpeed) }.getOrNull()
                ?.let { Clip(it, "audio/wav", "Kokoro offline · ${ch.kokoroVoice}") }
        }
        if (clip == null && online) {
            clip = runCatching { StreamElementsTts.synthesize(clean, ch.pollyVoice) }.getOrNull()
                ?.let { Clip(it, "audio/mpeg", "Polly · ${ch.pollyVoice}") }
        }
        if (clip != null) {
            cache.put(key, clip)
            VoiceDiskCache.write(app, key, clip)
            _engines.value = _engines.value + (ch.id to clip.source)
        } else {
            _engines.value = _engines.value + (ch.id to "Android TTS (fallback)")
        }
        return clip
    }
}

/** Android TextToSpeech — the LAST resort only, with per-character pitch/rate. */
internal object AndroidTtsFallback {
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private var warming: CompletableDeferred<Boolean>? = null
    private val done = HashMap<String, CompletableDeferred<Unit>>()

    private suspend fun ensure(context: Context): Boolean {
        if (ready && tts != null) return true
        val w = warming ?: CompletableDeferred<Boolean>().also { d ->
            warming = d
            runCatching {
                tts = TextToSpeech(context.applicationContext) { status ->
                    ready = status == TextToSpeech.SUCCESS
                    if (ready) runCatching {
                        tts?.language = Locale.US
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) { synchronized(done) { done.remove(utteranceId)?.complete(Unit) } }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) { synchronized(done) { done.remove(utteranceId)?.complete(Unit) } }
                        })
                    }
                    d.complete(ready)
                }
            }.onFailure { Log.d("AndroidTtsFallback", "tts unavailable: ${it.message}"); d.complete(false) }
        }
        return withTimeoutOrNull(4_000L) { w.await() } ?: false
    }

    suspend fun speak(context: Context, ch: VoiceCharacter, text: String, id: String) {
        if (!ensure(context)) return
        val d = CompletableDeferred<Unit>()
        synchronized(done) { done[id] = d }
        runCatching {
            tts?.setPitch(ch.ttsPitch)
            tts?.setSpeechRate(ch.ttsRate)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        }
        withTimeoutOrNull(text.length * 110L + 2_500L) { d.await() }
    }

    fun stop() { runCatching { tts?.stop() } }
}

/**
 * ⚑ LANDMARK Voice engine · disk cache (v-2:2). Every rendered clip (Groq, Edge, Pollinations, Kokoro,
 * Polly) is stored once under `cache/voice_cache/` (60 MB cap, oldest first out). Android may clear it
 * when storage is low; it is never backed up.
 */
internal object VoiceDiskCache {
    private const val MAX_BYTES = 60L * 1024 * 1024

    private fun dir(c: Context?): java.io.File? = c?.let { java.io.File(it.cacheDir, "voice_cache").apply { mkdirs() } }

    internal fun name(key: String): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    fun read(c: Context?, key: String): NeuralVoice.Clip? = runCatching {
        val d = dir(c) ?: return null
        val n = name(key)
        val data = java.io.File(d, "$n.bin")
        val meta = java.io.File(d, "$n.json")
        if (!data.exists() || !meta.exists()) return null
        val m = org.json.JSONObject(meta.readText())
        data.setLastModified(System.currentTimeMillis())
        NeuralVoice.Clip(data.readBytes(), m.optString("mime"), m.optString("source"), m.optDouble("rate", 1.0).toFloat(), m.optString("fx").ifBlank { null })
    }.getOrNull()

    fun write(c: Context?, key: String, clip: NeuralVoice.Clip) {
        runCatching {
            val d = dir(c) ?: return
            val n = name(key)
            java.io.File(d, "$n.bin").writeBytes(clip.bytes)
            java.io.File(d, "$n.json").writeText(
                org.json.JSONObject().put("mime", clip.mime).put("source", clip.source).put("rate", clip.rate.toDouble()).put("fx", clip.fx ?: "").toString()
            )
            trim(d)
        }
    }

    private fun trim(d: java.io.File) {
        val files = d.listFiles()?.filter { it.name.endsWith(".bin") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_BYTES * 8 / 10) break
            total -= f.length()
            f.delete()
            java.io.File(d, f.name.removeSuffix(".bin") + ".json").delete()
        }
    }
}
