package com.example.social

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import com.example.chat.ChatEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 🎧 Hangout Lounge — a global room (`room:lounge`) whose `/lounge` side channel carries:
 *
 *  • `np`  now-playing state (retained): YouTube or radio, who started it, epoch start → everyone
 *          seeks to the same position, late joiners included.
 *  • `vn`  push-to-talk voice notes (AAC, ≤15 s, base64) with an optional Warden Deep Bass pitch.
 *  • `hi`  presence pings (listener count).
 */
object Lounge {
    const val CONVERSATION_ID = "room:lounge"
    const val MAX_VOICE_MS = 15_000L

    data class Station(val id: String, val title: String, val emoji: String, val kind: String, val src: String)

    /** Built-in stations (stream URLs used by several open-source radio apps). */
    val STATIONS = listOf(
        Station("cyber", "Cyberpunk · DEF CON Radio", "🌆", "radio", "https://ice2.somafm.com/defcon-128-mp3"),
        Station("phonk", "Phonk Drift · Radio Record", "🏎️", "radio", "https://radiorecord.hostingradio.ru/phonk96.aacp"),
        Station("blocklofi", "Block Lo-Fi · Groove Salad", "⛏️", "radio", "https://ice2.somafm.com/groovesalad-128-mp3"),
        Station("chillsynth", "Chillsynth · Nightride FM", "🌃", "radio", "https://stream.nightride.fm/chillsynth.mp3"),
        Station("vapor", "Vaporwave · SomaFM", "🌊", "radio", "https://ice2.somafm.com/vaporwaves-128-mp3"),
        Station("synth", "Synthwave · Radio Record", "🎹", "radio", "https://radiorecord.hostingradio.ru/synth96.aacp")
    )

    data class NowPlaying(
        val kind: String,          // radio | yt
        val src: String,           // stream url | youtube video id
        val title: String,
        val startedAt: Long,
        val byName: String,
        val paused: Boolean = false
    )

    data class VoiceNote(val id: String, val fromId: String, val fromName: String, val ms: Long, val bass: Boolean, val b64: String, val at: Long)

    /** v-2:2 Lounge safety: last reason a post was refused (shown as a toast). */
    @Volatile var lastRefusal: String? = null
        private set

    /** Pre-check before recording / playing: null = OK. */
    fun whyCantTalk(context: Context): String? =
        com.example.engine.social.LoungeSafety.whyCantTalk(context, ChatEngine.get(context).currentUserId, _listeners.value)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var app: Context? = null
    private var inboxJob: Job? = null
    private var pingJob: Job? = null
    private var openCount = 0

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _now.asStateFlow()

    private val _voice = MutableStateFlow<List<VoiceNote>>(emptyList())
    val voiceNotes: StateFlow<List<VoiceNote>> = _voice.asStateFlow()

    private val listenersSeen = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val _listeners = MutableStateFlow(1)
    val listeners: StateFlow<Int> = _listeners.asStateFlow()

    /** I want to hear the radio on this phone (YouTube is heard through its own player view). */
    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()
    private val _buffering = MutableStateFlow(false)
    val buffering: StateFlow<Boolean> = _buffering.asStateFlow()

    private val _playingVoice = MutableStateFlow<String?>(null)
    val playingVoice: StateFlow<String?> = _playingVoice.asStateFlow()

    // ------------------------------------------------------------------ lifecycle

    @Synchronized
    fun open(context: Context) {
        app = context.applicationContext
        com.example.engine.social.LoungeSafety.init(context)
        openCount++
        if (openCount > 1) return
        ArcadeNet.open(context, CONVERSATION_ID)
        ChatEngine.get(context).watchSide(CONVERSATION_ID, listOf("lounge"))
        inboxJob?.cancel()
        inboxJob = scope.launch {
            ArcadeNet.inbox.collect { m ->
                if (m.conversationId == CONVERSATION_ID && m.channel == "lounge") runCatching { handle(m.data, m.retained) }
            }
        }
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive) {
                runCatching { ArcadeNet.send(context, CONVERSATION_ID, "lounge", JSONObject().put("t", "hi").put("n", Identity.displayName(context))) }
                recount()
                delay(20_000)
            }
        }
    }

    @Synchronized
    fun close(context: Context) {
        openCount = (openCount - 1).coerceAtLeast(0)
        if (openCount > 0) return
        inboxJob?.cancel(); inboxJob = null
        pingJob?.cancel(); pingJob = null
        ArcadeNet.close(context, CONVERSATION_ID)
        ChatEngine.get(context).unwatchSide(CONVERSATION_ID)
        // Radio keeps playing only while someone explicitly listens; the bar's ▶/■ controls it.
    }

    private fun recount() {
        val now = System.currentTimeMillis()
        listenersSeen.entries.removeAll { now - it.value > 65_000 }
        _listeners.value = (listenersSeen.size + 1).coerceAtLeast(1)
    }

    private fun handle(o: JSONObject, retained: Boolean) {
        val c = app ?: return
        when (o.optString("t")) {
            "np" -> {
                val kind = o.optString("k")
                if (kind == "none") {
                    _now.value = null
                    stopRadioPlayer()
                    return
                }
                if (!com.example.engine.social.LoungeSafety.acceptsControlFrom(o.optString("from"))) return
                val np = NowPlaying(kind, o.optString("src"), o.optString("title"), o.optLong("start", System.currentTimeMillis()), o.optString("by", "Someone"), o.optBoolean("paused"))
                val prev = _now.value
                // Newest state wins (retained replays can arrive after a live update).
                if (prev != null && prev.startedAt > np.startedAt && retained) return
                _now.value = np
                if (np.kind == "radio" && _listening.value && (prev?.src != np.src || prev.kind != "radio")) startRadioPlayer(c, np.src)
                if (np.kind != "radio") stopRadioPlayer()
            }
            "vn" -> {
                val b64 = o.optString("b64")
                if (b64.length < 200 || b64.length > 230_000) return
                val vn = VoiceNote(o.optString("id", UUID.randomUUID().toString()), o.optString("from"), o.optString("n", "Someone"), o.optLong("ms"), o.optBoolean("bass"), b64, System.currentTimeMillis())
                if (!com.example.engine.social.LoungeSafety.visible(vn.fromId, vn.id)) return
                if (_voice.value.any { it.id == vn.id }) return
                _voice.value = (_voice.value + vn).takeLast(20)
            }
            "hi" -> {
                val from = o.optString("from").ifBlank { return }
                listenersSeen[from] = System.currentTimeMillis()
                recount()
            }
        }
    }

    // ------------------------------------------------------------------ now playing

    fun play(context: Context, kind: String, src: String, title: String) {
        whyCantTalk(context)?.let { lastRefusal = it; return }
        lastRefusal = null
        com.example.engine.social.LoungeSafety.notePosted()
        val np = NowPlaying(kind, src, title.take(80), System.currentTimeMillis(), Identity.displayName(context))
        _now.value = np
        ArcadeNet.send(
            context, CONVERSATION_ID, "lounge",
            JSONObject().put("t", "np").put("k", kind).put("src", src).put("title", np.title).put("start", np.startedAt).put("by", np.byName),
            retain = true, reliable = true
        )
        if (kind == "radio") {
            _listening.value = true
            startRadioPlayer(context, src)
        } else stopRadioPlayer()
    }

    fun stopAll(context: Context) {
        _now.value = null
        stopRadioPlayer()
        ArcadeNet.send(context, CONVERSATION_ID, "lounge", JSONObject().put("t", "np").put("k", "none").put("start", System.currentTimeMillis()), retain = true, reliable = true)
    }

    fun setListening(context: Context, on: Boolean) {
        _listening.value = on
        val np = _now.value
        if (on && np?.kind == "radio") startRadioPlayer(context, np.src) else stopRadioPlayer()
    }

    /** Parses youtube.com/watch?v=, youtu.be/, /shorts/, /live/, /embed/ links → 11-char id. */
    fun youtubeId(url: String): String? {
        val u = url.trim()
        val patterns = listOf(
            Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
            Regex("[?&]v=([A-Za-z0-9_-]{11})"),
            Regex("/(?:shorts|live|embed)/([A-Za-z0-9_-]{11})")
        )
        patterns.forEach { p -> p.find(u)?.let { return it.groupValues[1] } }
        return if (Regex("^[A-Za-z0-9_-]{11}$").matches(u)) u else null
    }

    fun isStreamUrl(url: String): Boolean {
        val u = url.trim().lowercase()
        return (u.startsWith("https://") || u.startsWith("http://")) &&
            (u.endsWith(".mp3") || u.endsWith(".aac") || u.endsWith(".aacp") || u.endsWith(".ogg") || u.endsWith(".m3u8") || u.contains("/stream") || u.contains("icecast") || u.contains("somafm"))
    }

    // ------------------------------------------------------------------ radio player

    private var radio: MediaPlayer? = null
    private var radioSrc: String? = null

    // v-2:2 Sound engine: unplugged headphones / a phone call stop the radio.
    private val focusListener = object : com.example.engine.sound.SoundFocus.Listener {
        override fun onPause(transient: Boolean) { if (radio != null) { _listening.value = false; stopRadioPlayer() } }
        override fun onResume() {}
    }
    init { com.example.engine.sound.SoundFocus.addListener(focusListener) }

    @Synchronized
    private fun startRadioPlayer(context: Context, src: String) {
        if (radio != null && radioSrc == src) return
        stopRadioPlayer()
        radioSrc = src
        _buffering.value = true
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.setDataSource(src)
            mp.setOnPreparedListener { it.start(); _buffering.value = false }
            com.example.engine.sound.SoundFocus.requestMusic()
            mp.setOnErrorListener { _, _, _ -> _buffering.value = false; stopRadioPlayer(); true }
            mp.prepareAsync()
            radio = mp
        }.onFailure { _buffering.value = false; radio = null; radioSrc = null }
    }

    @Synchronized
    private fun stopRadioPlayer() {
        radio?.let { mp -> runCatching { mp.stop() }; runCatching { mp.release() } }
        radio = null
        radioSrc = null
        _buffering.value = false
    }

    // ------------------------------------------------------------------ voice notes

    suspend fun sendVoice(context: Context, file: File, durationMs: Long, bass: Boolean): Boolean {
        whyCantTalk(context)?.let { lastRefusal = it; return false }
        lastRefusal = null
        val bytes = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull() } ?: return false
        if (bytes.size < 300 || bytes.size > 120_000) return false
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val id = UUID.randomUUID().toString().take(12)
        val me = ChatEngine.get(context)
        val vn = VoiceNote(id, me.currentUserId, Identity.displayName(context), durationMs, bass, b64, System.currentTimeMillis())
        _voice.value = (_voice.value + vn).takeLast(20)
        ArcadeNet.send(
            context, CONVERSATION_ID, "lounge",
            JSONObject().put("t", "vn").put("id", id).put("n", vn.fromName).put("ms", durationMs).put("bass", bass).put("b64", b64),
            reliable = true
        )
        com.example.engine.social.LoungeSafety.notePosted()
        XpLedger.add(3, "voice_note")
        return true
    }

    private var voicePlayer: MediaPlayer? = null

    fun playVoice(context: Context, vn: VoiceNote) {
        scope.launch {
            val f = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "lounge_voice").apply { mkdirs() }
                    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(25)?.forEach { it.delete() }
                    File(dir, "vn_${vn.id}.m4a").also { if (!it.exists()) it.writeBytes(Base64.decode(vn.b64, Base64.NO_WRAP)) }
                }.getOrNull()
            } ?: return@launch
            withContext(Dispatchers.Main) {
                runCatching { voicePlayer?.release() }
                runCatching {
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    mp.setDataSource(f.absolutePath)
                    mp.prepare()
                    if (vn.bass && Build.VERSION.SDK_INT >= 23) {
                        // 🟦 Warden Deep Bass: same speed, much lower pitch.
                        runCatching { mp.playbackParams = mp.playbackParams.setPitch(0.72f).setSpeed(1f) }
                    }
                    mp.setOnCompletionListener { _playingVoice.value = null; runCatching { it.release() }; if (voicePlayer === it) voicePlayer = null }
                    mp.start()
                    // Duck the radio (and app music) while someone talks.
                    radio?.setVolume(0.25f, 0.25f)
                    com.example.engine.sound.SoundFocus.duck("lounge_vn")
                    voicePlayer = mp
                    _playingVoice.value = vn.id
                }.onFailure { _playingVoice.value = null }
            }
            // restore radio volume
            delay(vn.ms.coerceIn(500, MAX_VOICE_MS) + 400)
            runCatching { radio?.setVolume(1f, 1f) }
            com.example.engine.sound.SoundFocus.unduck("lounge_vn")
        }
    }
}

/**
 * Push-to-talk recorder: AAC/M4A mono 32 kbps, hard-capped at [Lounge.MAX_VOICE_MS]. [amplitude]
 * (0..1) drives the live neon waveform.
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L
    val isRecording: Boolean get() = recorder != null

    fun start(): Boolean {
        stopSilently()
        return runCatching {
            val dir = File(context.cacheDir, "lounge_voice").apply { mkdirs() }
            val f = File(dir, "rec_${System.currentTimeMillis()}.m4a")
            @Suppress("DEPRECATION")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(22_050)
            r.setAudioEncodingBitRate(32_000)
            r.setMaxDuration(Lounge.MAX_VOICE_MS.toInt())
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = f
            startedAt = System.currentTimeMillis()
            true
        }.getOrElse { stopSilently(); false }
    }

    /** 0..1 */
    fun amplitude(): Float = runCatching { (recorder?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f).coerceIn(0f, 1f)

    fun elapsedMs(): Long = if (recorder == null) 0 else System.currentTimeMillis() - startedAt

    /** Stops and returns (file, durationMs) — null when too short (<600 ms) or failed. */
    fun stop(): Pair<File, Long>? {
        val r = recorder ?: return null
        val dur = System.currentTimeMillis() - startedAt
        recorder = null
        val ok = runCatching { r.stop(); true }.getOrDefault(false)
        runCatching { r.release() }
        val f = file
        file = null
        if (!ok || f == null || dur < 600) { f?.delete(); return null }
        return f to dur.coerceAtMost(Lounge.MAX_VOICE_MS)
    }

    fun stopSilently() {
        recorder?.let { r -> runCatching { r.stop() }; runCatching { r.release() } }
        recorder = null
        file?.delete()
        file = null
    }
}
