package com.example.voice

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Voice API keys: a key pasted in Settings wins over the build-time key from `.env`
 * (`GROQ_API_KEY`, `POLLINATIONS_API_KEY`). Pasted keys are stored encrypted in the Vault.
 */
object VoiceKeys {
    private const val PREFS = "absolution_voice_keys"
    private const val K_GROQ = "groq_api_key"

    @Volatile var runtimeGroqKey: String = ""
        private set

    fun init(context: Context) {
        runtimeGroqKey = com.example.engine.settings.Vault
            .migratePlain(context, PREFS, K_GROQ, "groq_api_key").orEmpty().trim()
    }

    fun setGroqKey(context: Context, key: String) {
        val clean = key.trim()
        com.example.engine.settings.Vault.put(context, "groq_api_key", clean)
        runtimeGroqKey = clean
        GroqTts.onKeyChanged()
    }

    private fun usable(k: String, prefix: String) = k.startsWith(prefix) && k.length > 20 && !k.contains("DEFAULT_VALUE")

    val buildGroqKey: String get() = runCatching { BuildConfig.GROQ_API_KEY }.getOrDefault("").trim()
    val groqKey: String get() = runtimeGroqKey.takeIf { usable(it, "gsk_") } ?: buildGroqKey.takeIf { usable(it, "gsk_") } ?: ""
    val pollinationsKey: String get() = runCatching { BuildConfig.POLLINATIONS_API_KEY }.getOrDefault("").trim().takeIf { usable(it, "sk_") } ?: ""

    fun masked(k: String): String = if (k.length <= 10) "••••" else k.take(4) + "…" + k.takeLast(4)
}

/** Shared OkHttp → coroutine bridge (cancels the HTTP call when the line is dropped). */
internal suspend fun Call.awaitResponse(): Response? = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resume(null) }
        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}

/**
 * 🎭 Groq · Canopy Labs **Orpheus** — the acted, emotional, non-robotic voice for the whole cast.
 *
 * `POST https://api.groq.com/openai/v1/audio/speech` → WAV. Every mob has its own Orpheus voice and
 * an emotion tag (`[groan]`, `[sigh]`, `[laugh]`…); playback speed + filter happen on the stage.
 *
 * Free tier = **100 requests/day** and 1 200 tokens/min, so this engine is frugal on purpose:
 *  - every clip is cached in memory *and* on disk (a repeated line never costs a request again),
 *  - the remaining daily budget is tracked from Groq's rate-limit headers, and cheap chatter
 *    (banter / cheers) stops using Groq when the budget runs low so replies & cinematics keep it,
 *  - 429 / bad key / terms errors bench the engine and the next voice in the chain takes over.
 * Orpheus reads at most 200 characters per request, so long lines are split at sentence
 * boundaries (max 2 requests) and stitched back into one WAV.
 */
object GroqTts {
    private const val TAG = "GroqTts"
    private const val URL = "https://api.groq.com/openai/v1/audio/speech"
    const val MODEL = "canopylabs/orpheus-v1-english"
    private const val LIMIT = 200
    private const val DAILY = 100
    private const val REFILL_MS = 86_400_000L / DAILY
    private const val PREFS = "absolution_groq_budget"
    private const val DISK_CAP = 40L * 1024 * 1024

    data class Status(val ok: Boolean, val message: String, val remaining: Int)

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(com.example.core.net.NetGuard.interceptor(strict = true)).build()
    }
    @Volatile private var app: Context? = null
    @Volatile private var benchedUntil = 0L
    @Volatile private var remainingAt = DAILY
    @Volatile private var stampAt = 0L

    private val _status = MutableStateFlow(Status(true, "Ready", DAILY))
    /** Shown in Settings: key state + how many Groq voice requests are left today. */
    val status: StateFlow<Status> = _status.asStateFlow()

    fun attach(context: Context) {
        val c = context.applicationContext
        app = c
        VoiceKeys.init(c)
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        remainingAt = p.getInt("remaining", DAILY)
        stampAt = p.getLong("stamp", 0L)
        benchedUntil = p.getLong("bench", 0L)
        publish(if (VoiceKeys.groqKey.isBlank()) "No Groq key — using Edge / Kokoro voices" else "Ready")
    }

    fun onKeyChanged() { benchedUntil = 0L; persist(); publish(if (VoiceKeys.groqKey.isBlank()) "No Groq key — using Edge / Kokoro voices" else "Key saved — ready") }

    val hasKey: Boolean get() = VoiceKeys.groqKey.isNotBlank()

    /** Requests left today, projected forward with Groq's steady refill (100 per 24 h). */
    fun remaining(now: Long = System.currentTimeMillis()): Int {
        if (stampAt == 0L) return DAILY
        return (remainingAt + ((now - stampAt) / REFILL_MS).toInt()).coerceIn(0, DAILY)
    }

    /** Daily-budget rationing: chatter needs headroom, cinematic lines may spend the last requests. */
    fun allows(priority: VoiceQueueManager.Priority, requests: Int, now: Long = System.currentTimeMillis()): Boolean {
        if (now < benchedUntil) return false
        val reserve = when (priority) {
            VoiceQueueManager.Priority.CHEER -> 40
            VoiceQueueManager.Priority.BANTER -> 30
            VoiceQueueManager.Priority.REPLY -> 15 // regular battle banter
            VoiceQueueManager.Priority.CINEMATIC -> 0 // ambush, rage forms, godlike hits, MVP
        }
        return remaining(now) - requests >= reserve
    }

    // ------------------------------------------------------------------ text shaping
    private val LEAD_TAG = Regex("^\\s*\\[([a-z][a-z ]{1,22})]\\s*")
    private val ANY_LOWER_TAG = Regex("\\s*\\[[a-z][a-z ]{1,22}]\\s*")
    private val LAUGHY = Regex("\\b(ha(ha)+|hehe+|lol|lmao)\\b", RegexOption.IGNORE_CASE)
    private val SIGHY = Regex("\\b(sigh|sorry|sad|miss you|tired|whatever)\\b", RegexOption.IGNORE_CASE)

    /** Removes Orpheus `[tags]` for engines that would read them out loud. */
    fun stripTags(s: String): String = ANY_LOWER_TAG.replace(s, " ").replace(Regex("\\s+"), " ").trim()

    /**
     * Picks the emotion tag: a tag the brain already wrote wins, then the line's mood (laughing /
     * sighing words), then the character's signature tag. Returns (tag-with-space or "", body).
     */
    fun performance(ch: VoiceCharacter, text: String): Pair<String, String> {
        LEAD_TAG.find(text)?.let { m -> return "[${m.groupValues[1]}] " to stripTags(text.substring(m.range.last + 1)) }
        val body = stripTags(text)
        val tag = when {
            LAUGHY.containsMatchIn(body) -> "[laugh] "
            SIGHY.containsMatchIn(body) && ch.villain.not() -> "[sigh] "
            // 🎭 Rotating acted delivery per character (no more "[sigh]" before every Herobrine line).
            else -> com.example.ai.brains.Variety.deliveryTag(ch)
        }
        return tag to body
    }

    /** Splits [body] into ≤[max]-char pieces at sentence → comma → word boundaries. */
    fun chunk(body: String, max: Int): List<String> {
        val out = ArrayList<String>()
        var rest = body.trim()
        while (rest.length > max) {
            val window = rest.take(max + 1)
            var cut = maxOf(window.lastIndexOf(". "), window.lastIndexOf("! "), window.lastIndexOf("? "))
            if (cut < max / 3) cut = maxOf(window.lastIndexOf(", "), window.lastIndexOf("; "))
            if (cut < max / 3) cut = window.lastIndexOf(' ')
            if (cut <= 0) cut = max - 1
            out += rest.take(cut + 1).trim()
            rest = rest.drop(cut + 1).trim()
        }
        if (rest.isNotBlank()) out += rest
        return out
    }

    // ------------------------------------------------------------------ synthesis
    /** Returns a WAV clip for [text] in [ch]'s Orpheus voice, or null (bench / budget / error). */
    suspend fun synthesize(ch: VoiceCharacter, text: String, priority: VoiceQueueManager.Priority): ByteArray? {
        val key = VoiceKeys.groqKey
        if (key.isBlank()) return null
        val (tag, body) = performance(ch, text)
        if (body.isBlank()) return null
        val diskKey = sha1(MODEL + "|" + ch.groqVoice + "|" + tag + body)
        readDisk(diskKey)?.let { return it }
        val parts = chunk(body, LIMIT - tag.length - 2)
        if (parts.size > 2) return null // too long for the daily budget → Edge reads it instead
        if (!allows(priority, parts.size)) return null
        val wavs = ArrayList<ByteArray>()
        for ((i, p) in parts.withIndex()) {
            val input = if (i == 0) tag + p else p
            wavs += request(key, ch.groqVoice, input) ?: return null
        }
        val wav = if (wavs.size == 1) wavs[0] else Wav.concat(wavs, gapMs = 90) ?: return null
        writeDisk(diskKey, wav)
        return wav
    }

    private suspend fun request(key: String, voice: String, input: String): ByteArray? {
        val body = JSONObject().put("model", MODEL).put("voice", voice).put("input", input).put("response_format", "wav")
            .toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(URL).post(body)
            .header("Authorization", "Bearer $key").header("User-Agent", "Absolution-Android/1.0").build()
        val resp = client.newCall(req).awaitResponse() ?: run { bench(20_000L, "Network hiccup — retrying soon"); return null }
        return resp.use { r ->
            r.header("x-ratelimit-remaining-requests")?.toIntOrNull()?.let { left ->
                remainingAt = left; stampAt = System.currentTimeMillis(); persist()
            }
            val bytes = runCatching { r.body?.bytes() }.getOrNull()
            when {
                r.isSuccessful && bytes != null && bytes.size > 1_000 -> { publish("Live · Orpheus"); bytes }
                r.code == 429 -> {
                    val wait = (r.header("retry-after")?.toDoubleOrNull()?.times(1000)?.toLong())
                        ?: parseDuration(r.header("x-ratelimit-reset-requests"))?.coerceAtMost(REFILL_MS * 3)
                        ?: 60_000L
                    if ((r.header("x-ratelimit-remaining-requests")?.toIntOrNull() ?: 1) == 0) { remainingAt = 0; stampAt = System.currentTimeMillis() }
                    bench(wait.coerceAtLeast(5_000L), "Daily voice limit reached — Edge voices until it refills"); null
                }
                r.code == 401 || r.code == 403 -> { bench(30 * 60_000L, "Groq key rejected — paste a new key"); null }
                r.code == 400 && String(bytes ?: ByteArray(0)).contains("terms") -> {
                    bench(30 * 60_000L, "Accept the Orpheus terms on console.groq.com"); null
                }
                else -> { Log.d(TAG, "HTTP ${r.code}"); bench(30_000L, "Groq error ${r.code} — falling back"); null }
            }
        }
    }

    private fun bench(ms: Long, why: String) { benchedUntil = System.currentTimeMillis() + ms; persist(); publish(why, ok = false) }

    private fun publish(msg: String, ok: Boolean = true) { _status.value = Status(ok, msg, remaining()) }

    private fun persist() {
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putInt("remaining", remainingAt)?.putLong("stamp", stampAt)?.putLong("bench", benchedUntil)?.apply()
    }

    /** "43m12s" / "2.15s" / "1h2m3s" / "850ms" → milliseconds. */
    fun parseDuration(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        var total = 0.0
        var found = false
        Regex("([0-9.]+)(ms|h|m|s)").findAll(s).forEach { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return@forEach
            found = true
            total += when (m.groupValues[2]) { "h" -> v * 3_600_000; "m" -> v * 60_000; "s" -> v * 1000; else -> v }
        }
        return if (found) total.toLong() else null
    }

    // ------------------------------------------------------------------ disk cache (survives restarts)
    private fun dir(): File? = app?.let { File(it.cacheDir, "groq_voice").apply { mkdirs() } }

    private suspend fun readDisk(k: String): ByteArray? = withContext(Dispatchers.IO) {
        val f = dir()?.let { File(it, "$k.wav") } ?: return@withContext null
        if (!f.exists()) return@withContext null
        runCatching { f.setLastModified(System.currentTimeMillis()); f.readBytes() }.getOrNull()?.takeIf { it.size > 1_000 }
    }

    private suspend fun writeDisk(k: String, wav: ByteArray) = withContext(Dispatchers.IO) {
        val d = dir() ?: return@withContext
        runCatching {
            File(d, "$k.wav").writeBytes(wav)
            val files = d.listFiles()?.sortedByDescending { it.lastModified() } ?: return@runCatching
            var total = 0L
            files.forEach { f -> total += f.length(); if (total > DISK_CAP) f.delete() }
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Minimal PCM WAV helpers (Orpheus streams a header whose data size may be 0xFFFFFFFF). */
object Wav {
    class Pcm(val rate: Int, val channels: Int, val bits: Int, val data: ByteArray)

    fun parse(b: ByteArray): Pcm? {
        if (b.size < 44 || String(b, 0, 4) != "RIFF" || String(b, 8, 4) != "WAVE") return null
        var i = 12
        var rate = 0; var ch = 0; var bits = 0
        while (i + 8 <= b.size) {
            val id = String(b, i, 4)
            val size = le32(b, i + 4)
            if (id == "fmt ") { ch = le16(b, i + 10); rate = le32(b, i + 12).toInt(); bits = le16(b, i + 22) }
            if (id == "data") {
                val start = i + 8
                val n = if (size <= 0L || start + size > b.size) b.size - start else size.toInt()
                return if (rate > 0 && ch > 0 && bits > 0) Pcm(rate, ch, bits, b.copyOfRange(start, start + n)) else null
            }
            if (size < 0 || size > b.size) return null
            i += 8 + size.toInt() + (size.toInt() and 1)
        }
        return null
    }

    fun concat(wavs: List<ByteArray>, gapMs: Int): ByteArray? {
        val pcms = wavs.map { parse(it) ?: return null }
        val f = pcms.first()
        if (pcms.any { it.rate != f.rate || it.channels != f.channels || it.bits != f.bits }) return null
        val frame = f.channels * f.bits / 8
        val gap = ByteArray(f.rate * gapMs / 1000 * frame)
        val pcm = ByteArrayOutputStream()
        pcms.forEachIndexed { i, p -> if (i > 0) pcm.write(gap); pcm.write(p.data) }
        return build(f.rate, f.channels, f.bits, pcm.toByteArray())
    }

    fun build(rate: Int, channels: Int, bits: Int, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(44 + data.size)
        fun s(x: String) = out.write(x.toByteArray())
        fun i32(v: Int) { out.write(v and 0xff); out.write(v shr 8 and 0xff); out.write(v shr 16 and 0xff); out.write(v shr 24 and 0xff) }
        fun i16(v: Int) { out.write(v and 0xff); out.write(v shr 8 and 0xff) }
        s("RIFF"); i32(36 + data.size); s("WAVE")
        s("fmt "); i32(16); i16(1); i16(channels); i32(rate); i32(rate * channels * bits / 8); i16(channels * bits / 8); i16(bits)
        s("data"); i32(data.size); out.write(data)
        return out.toByteArray()
    }

    private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)
    private fun le32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xff) or ((b[o + 1].toLong() and 0xff) shl 8) or ((b[o + 2].toLong() and 0xff) shl 16) or ((b[o + 3].toLong() and 0xff) shl 24))
            .let { if (it == 0xFFFFFFFFL) -1L else it }
}

/**
 * Pollinations (`gen.pollinations.ai`, keyed) — a backup online voice after Edge. The account
 * has a tiny pollen balance, so a "no balance" answer benches it for hours.
 */
object PollinationsTts {
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(14, TimeUnit.SECONDS)
            .addInterceptor(com.example.core.net.NetGuard.interceptor(strict = true)).build()
    }
    @Volatile private var benchedUntil = 0L

    private val VOICES = mapOf(
        "magin" to "onyx", "herobrine" to "ash", "e303" to "echo", "twin" to "shimmer", "warden" to "onyx",
        "dragon" to "fable", "golem" to "sage", "creeper_s" to "verse", "skeleton" to "echo",
        "creeper_w" to "ballad", "allay" to "nova", "villager" to "coral"
    )

    suspend fun synthesize(ch: VoiceCharacter, text: String): ByteArray? {
        val key = VoiceKeys.pollinationsKey
        if (key.isBlank() || text.isBlank() || System.currentTimeMillis() < benchedUntil) return null
        val body = JSONObject().put("input", text.take(400)).put("voice", VOICES[ch.id] ?: "alloy")
            .toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("https://gen.pollinations.ai/v1/audio/speech").post(body)
            .header("Authorization", "Bearer $key").build()
        val resp = client.newCall(req).awaitResponse() ?: run { benchedUntil = System.currentTimeMillis() + 60_000L; return null }
        return resp.use { r ->
            val bytes = runCatching { r.body?.bytes() }.getOrNull()
            when {
                r.isSuccessful && bytes != null && bytes.size > 1_000 -> bytes
                r.code == 402 || r.code == 401 || r.code == 403 -> { benchedUntil = System.currentTimeMillis() + 6 * 3_600_000L; null }
                else -> { benchedUntil = System.currentTimeMillis() + 120_000L; null }
            }
        }
    }
}
