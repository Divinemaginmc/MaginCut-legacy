package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Plays every spoken line strictly in order — banter never overlaps, a cinematic line jumps the
 * queue, stale chatter (older than its max age) is dropped, and the next line is pre-rendered
 * while the current one plays so there is no dead air between speakers.
 */
object VoiceQueueManager {
    private const val TAG = "VoiceQueue"

    enum class Priority(val level: Int, val maxAgeMs: Long) {
        CHEER(0, 6_000L), BANTER(1, 6_000L), REPLY(2, 15_000L), CINEMATIC(3, 20_000L)
    }

    data class Line(
        val id: String,
        val ch: VoiceCharacter,
        val spoken: String,
        val display: String,
        val priority: Priority,
        val at: Long,
        val seq: Long
    )

    data class Speaking(val lineId: String, val characterId: String, val text: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val queue = ArrayList<Line>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val prefetch = ConcurrentHashMap<String, Deferred<NeuralVoice.Clip?>>()
    private val stageDone = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val seq = AtomicLong(0)
    @Volatile private var app: Context? = null
    @Volatile private var started = false
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var generation = 0

    private val _speaking = MutableStateFlow<Speaking?>(null)
    /** Who is talking right now (drives the 🎙️ wave icons in the UI). */
    val speaking: StateFlow<Speaking?> = _speaking.asStateFlow()

    fun attach(context: Context) {
        app = context.applicationContext
        NeuralVoice.attach(context)
        if (started) return
        started = true
        scope.launch { worker() }
    }

    /**
     * Queues [text] for [ch]. Returns the line id, or null when voices are off / locked / the line
     * had nothing speakable. [force] ignores the first-tap lock (explicit 🎙️ preview taps).
     */
    fun say(ch: VoiceCharacter, text: String, priority: Priority = Priority.BANTER, force: Boolean = false): String? {
        if (app == null) return null
        if (!NeuralVoice.isOn && !force) return null
        if (!NeuralVoice.unlocked && !force) return null
        val clean = VoiceText.clean(text)
        if (clean.isBlank()) return null
        val n = seq.incrementAndGet()
        // The talking mob raises a sign with the whole line (Orpheus [tags] are performed, not shown).
        val line = Line("v$n", ch, clean, GroqTts.stripTags(text).take(240), priority, System.currentTimeMillis(), n)
        synchronized(lock) {
            if (priority == Priority.CINEMATIC) queue.removeAll { it.priority == Priority.CHEER }
            queue.add(line)
            queue.sortWith(compareByDescending<Line> { it.priority.level }.thenBy { it.seq })
            while (queue.size > 8) queue.removeAt(queue.lastIndex) // lowest priority / newest chatter goes first
        }
        if (queue.size <= 2) prefetch.computeIfAbsent(line.id) { scope.async { NeuralVoice.render(line.ch, line.spoken, line.priority) } }
        wake.trySend(Unit)
        return line.id
    }

    /** Silences everything now (mute toggle, leaving the chat, Social-EQ freeze). */
    fun stopAll() {
        generation++
        synchronized(lock) { queue.clear() }
        prefetch.clear()
        stageDone.values.forEach { it.complete(false) }
        stageDone.clear()
        runCatching { player?.stop(); player?.release() }
        player = null
        AndroidTtsFallback.stop()
        _speaking.value = null
    }

    /** Called when a WebView player reports a voice clip starting / ending. */
    fun onStageCue(kind: String, id: String) {
        when (kind) {
            "voiceEnd" -> stageDone.remove(id)?.complete(true)
            "voiceErr" -> stageDone.remove(id)?.complete(false)
        }
    }

    private fun next(): Line? = synchronized(lock) {
        val now = System.currentTimeMillis()
        queue.removeAll { now - it.at > it.priority.maxAgeMs }
        if (queue.isEmpty()) null else queue.removeAt(0)
    }

    private fun peek(): Line? = synchronized(lock) { queue.firstOrNull() }

    private suspend fun worker() {
        while (true) {
            val line = next()
            if (line == null) { wake.receive(); continue }
            val gen = generation
            try {
                val clip = (prefetch.remove(line.id) ?: scope.async { NeuralVoice.render(line.ch, line.spoken, line.priority) }).await()
                // Pre-render whoever is next while this line plays.
                peek()?.let { nx -> prefetch.computeIfAbsent(nx.id) { scope.async { NeuralVoice.render(nx.ch, nx.spoken, nx.priority) } } }
                if (gen != generation) continue
                _speaking.value = Speaking(line.id, line.ch.id, line.display)
                com.example.engine.sound.SoundFocus.duck("voice")
                play(line, clip)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                Log.d(TAG, "line failed: ${t.message}")
            } finally {
                if (_speaking.value?.lineId == line.id) _speaking.value = null
                com.example.engine.sound.SoundFocus.unduck("voice")
            }
            delay((150L..300L).random())
        }
    }

    private suspend fun play(line: Line, clip: NeuralVoice.Clip?) {
        val ctx = app ?: return
        if (clip == null) {
            AndroidTtsFallback.speak(ctx, line.ch, GroqTts.stripTags(line.spoken), line.id)
            return
        }
        val rawMs = if (clip.mime.contains("wav")) clip.bytes.size / 48L else clip.bytes.size / 6L
        val estMs = (rawMs / clip.rate.coerceAtLeast(0.5f)).toLong()
        val budget = maxOf(estMs, line.spoken.length * 85L) + 3_000L
        // Native playback of the neural voice.
        playNative(ctx, clip, budget)
    }

    private suspend fun playNative(ctx: Context, clip: NeuralVoice.Clip, budget: Long) {
        val f = File(ctx.cacheDir, "voice_line." + if (clip.mime.contains("wav")) "wav" else "mp3")
        runCatching { f.writeBytes(clip.bytes) }.onFailure { return }
        val done = CompletableDeferred<Unit>()
        withContext(Dispatchers.Main) {
            runCatching {
                val mp = MediaPlayer()
                mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                mp.setDataSource(f.absolutePath)
                mp.setOnCompletionListener { done.complete(Unit) }
                mp.setOnErrorListener { _, _, _ -> done.complete(Unit); true }
                mp.setOnPreparedListener {
                    // Keep the per-mob speed (and its pitch shift) off-stage too.
                    if (clip.rate != 1f && android.os.Build.VERSION.SDK_INT >= 23) runCatching {
                        it.playbackParams = android.media.PlaybackParams().setSpeed(clip.rate).setPitch(clip.rate)
                    }
                    it.start()
                }
                mp.prepareAsync()
                player = mp
            }.onFailure { done.complete(Unit) }
        }
        withTimeoutOrNull(budget) { done.await() }
        withContext(Dispatchers.Main) { runCatching { player?.release() }; player = null }
    }
}
