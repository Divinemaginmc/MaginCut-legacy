package com.example.ui.chat

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Chat sound effects (Minecraft-style). */
enum class Sfx(val rawName: String) {
    BOW_SHOOT("bow_shoot"),
    XP_ORB("xp_orb"),
    SCULK_CLICK("sculk_click"),
    AMETHYST_CHIME("amethyst_chime"),
    SKELETON_STEP("skeleton_step"),
    WARDEN_HEARTBEAT("warden_heartbeat"),
    ENDER_DRAGON("ender_dragon"),
    // MAGIN-X referee / vibe engine
    WARDEN_BOOM("warden_boom"),
    WARDEN_CREAK("warden_creak"),
    ARROW_HIT("arrow_hit"),
    COOL_SHADES("cool_shades"),
    VILLAGER_HMMM("villager_hmmm"),
    LEVEL_UP("level_up"),
    GENTLE_CHIME("gentle_chime"),
    TYPE_TICK("type_tick"),
    AI_PULSE("ai_pulse")
}

/**
 * Offline sound engine for chat.
 *
 * If a sound file exists in `res/raw` (bow_shoot.mp3, xp_orb.mp3, sculk_click.mp3,
 * amethyst_chime.mp3, skeleton_step.mp3, warden_heartbeat.mp3, ender_dragon.mp3) it is played with
 * [SoundPool]. Otherwise a synthesized fallback is generated once and played with [AudioTrack], so
 * it never throws or stays silent because a file is missing.
 */
object MinecraftSounds {
    private const val TAG = "MinecraftSounds"
    private const val RATE = 44_100

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "chat-sfx").apply { isDaemon = true } }
    private val main = Handler(Looper.getMainLooper())
    private val synthCache = ConcurrentHashMap<Sfx, ShortArray>()
    private val poolIds = ConcurrentHashMap<Sfx, Int>()
    private val loadedPoolIds = ConcurrentHashMap.newKeySet<Int>()
    private val activeTracks = AtomicInteger(0)
    @Volatile private var pool: SoundPool? = null
    @Volatile private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        worker.execute {
            runCatching {
                val p = SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(attributes())
                    .build()
                p.setOnLoadCompleteListener { _, sampleId, status -> if (status == 0) loadedPoolIds += sampleId }
                Sfx.entries.forEach { sfx ->
                    val resId = app.resources.getIdentifier(sfx.rawName, "raw", app.packageName)
                    if (resId != 0) poolIds[sfx] = p.load(app, resId, 1)
                }
                pool = p
            }.onFailure { Log.d(TAG, "SoundPool unavailable: ${it.message}") }
            // Pre-render the synth fallbacks for anything without a file.
            Sfx.entries.filter { !poolIds.containsKey(it) }.forEach { runCatching { synth(it) } }
        }
    }

    fun play(context: Context, sfx: Sfx, volume: Float = 1f) {
        init(context)
        worker.execute {
            runCatching {
                val id = poolIds[sfx]
                val p = pool
                if (id != null && p != null && loadedPoolIds.contains(id)) {
                    p.play(id, volume, volume, 1, 0, 1f)
                } else {
                    playPcm(synth(sfx), volume)
                }
            }.onFailure { Log.d(TAG, "play ${sfx.name} failed: ${it.message}") }
        }
    }

    private fun attributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun playPcm(pcm: ShortArray, volume: Float) {
        if (pcm.isEmpty() || activeTracks.get() >= 6) return
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes())
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.setVolume(volume.coerceIn(0f, 1f))
        activeTracks.incrementAndGet()
        track.play()
        val durationMs = pcm.size * 1000L / RATE + 120L
        main.postDelayed({
            runCatching { track.stop() }
            runCatching { track.release() }
            activeTracks.decrementAndGet()
        }, durationMs)
    }

    // ------------------------------------------------------------------ synthesis

    private fun synth(sfx: Sfx): ShortArray {
        // Pitch-varied sounds are re-rendered each time for variety; the rest are cached.
        if (sfx == Sfx.XP_ORB || sfx == Sfx.AMETHYST_CHIME || sfx == Sfx.TYPE_TICK) return render(sfx)
        return synthCache.getOrPut(sfx) { render(sfx) }
    }

    private fun render(sfx: Sfx): ShortArray = when (sfx) {
        Sfx.BOW_SHOOT -> bowShoot()
        Sfx.XP_ORB -> xpOrb()
        Sfx.SCULK_CLICK -> sculkClick()
        Sfx.AMETHYST_CHIME -> amethystChime()
        Sfx.SKELETON_STEP -> skeletonStep()
        Sfx.WARDEN_HEARTBEAT -> wardenHeartbeat()
        Sfx.ENDER_DRAGON -> enderDragon()
        Sfx.WARDEN_BOOM -> wardenBoom()
        Sfx.WARDEN_CREAK -> wardenCreak()
        Sfx.ARROW_HIT -> arrowHit()
        Sfx.COOL_SHADES -> coolShades()
        Sfx.VILLAGER_HMMM -> villagerHmmm()
        Sfx.LEVEL_UP -> levelUp()
        Sfx.GENTLE_CHIME -> gentleChime()
        Sfx.TYPE_TICK -> typeTick()
        Sfx.AI_PULSE -> aiPulse()
    }

    private inline fun build(seconds: Float, sample: (t: Float, i: Int) -> Float): ShortArray {
        val n = (seconds * RATE).toInt()
        val out = ShortArray(n)
        val fade = (RATE * 0.006f).toInt()
        for (i in 0 until n) {
            var v = sample(i.toFloat() / RATE, i)
            if (i < fade) v *= i.toFloat() / fade
            if (i > n - fade) v *= (n - i).toFloat() / fade
            out[i] = (v.coerceIn(-1f, 1f) * 32_000f).toInt().toShort()
        }
        return out
    }

    private val rnd = Random(7)
    private fun noise() = rnd.nextFloat() * 2f - 1f
    private fun tau(f: Float, t: Float) = sin(2f * PI.toFloat() * f * t)

    /** String twang with a pitch drop + a lowpassed whoosh. */
    private fun bowShoot(): ShortArray {
        var lp = 0f
        return build(0.42f) { t, _ ->
            val twang = tau(210f - 90f * t, t) * exp(-t * 14f) * 0.55f
            val cutoff = (0.35f * exp(-t * 6f)).coerceIn(0.02f, 0.5f)
            lp += cutoff * (noise() - lp)
            val whoosh = lp * (if (t < 0.03f) t / 0.03f else exp(-(t - 0.03f) * 7f)) * 0.9f
            twang + whoosh
        }
    }

    /** Bright "ding" with a slight upward glide at a random pitch. */
    private fun xpOrb(): ShortArray {
        val f0 = 1250f + Random.nextFloat() * 700f
        return build(0.30f) { t, _ ->
            val env = (if (t < 0.008f) t / 0.008f else exp(-(t - 0.008f) * 11f))
            val f = f0 * (1f + 0.06f * t)
            (tau(f, t) * 0.55f + tau(f * 2f, t) * 0.18f + tau(f * 3.01f, t) * 0.06f) * env
        }
    }

    /** Eerie sculk clicks: three noise ticks over a low resonant blip and a faint shimmer. */
    private fun sculkClick(): ShortArray {
        var bp = 0f
        var bp2 = 0f
        return build(0.38f) { t, _ ->
            var v = 0f
            for (k in 0 until 3) {
                val tk = t - k * 0.045f
                if (tk in 0f..0.02f) {
                    val n = noise()
                    bp += 0.55f * (n - bp)
                    bp2 += 0.55f * (bp - bp2)
                    v += (bp - bp2) * exp(-tk * 260f) * 1.6f
                }
            }
            v += tau(118f, t) * exp(-t * 18f) * 0.45f
            v += tau(880f + 40f * sin(t * 30f), t) * exp(-t * 7f) * 0.07f
            v
        }
    }

    /** Glassy bell with inharmonic partials. */
    private fun amethystChime(): ShortArray {
        val f0 = listOf(1046.5f, 1174.7f, 1318.5f, 1568f).random()
        val partials = floatArrayOf(1f, 2.76f, 5.40f, 8.93f)
        val amps = floatArrayOf(0.5f, 0.24f, 0.12f, 0.06f)
        val decays = floatArrayOf(3.2f, 5f, 8f, 12f)
        return build(1.2f) { t, _ ->
            var v = 0f
            for (k in partials.indices) v += tau(f0 * partials[k], t) * amps[k] * exp(-t * decays[k])
            v * (if (t < 0.004f) t / 0.004f else 1f)
        }
    }

    /** Dry bone clack. */
    private fun skeletonStep(): ShortArray {
        var hp = 0f
        var last = 0f
        return build(0.14f) { t, _ ->
            var v = 0f
            for (k in 0 until 2) {
                val tk = t - k * 0.055f
                if (tk in 0f..0.03f) {
                    val n = noise()
                    hp = 0.85f * (hp + n - last)
                    last = n
                    v += hp * exp(-tk * 180f) * 0.8f + tau(2200f, tk) * exp(-tk * 120f) * 0.25f
                }
            }
            v
        }
    }

    /** Low "lub-dub" heartbeat. */
    private fun wardenHeartbeat(): ShortArray = build(0.95f) { t, _ ->
        fun thump(tt: Float, gain: Float): Float {
            if (tt < 0f || tt > 0.22f) return 0f
            val f = 95f - 50f * (tt / 0.22f)
            return tau(f, tt) * exp(-tt * 16f) * gain
        }
        (thump(t, 1f) + thump(t - 0.28f, 0.75f)).coerceIn(-1f, 1f)
    }

    /** Growling roar with tremolo, swelling then fading. */
    private fun enderDragon(): ShortArray {
        var lp = 0f
        var phase = 0f
        return build(1.9f) { t, _ ->
            val swell = if (t < 0.5f) t / 0.5f else exp(-(t - 0.5f) * 1.8f)
            val f = 68f + 10f * sin(2f * PI.toFloat() * 5.5f * t) + 24f * swell
            phase += f / RATE
            val saw = 2f * (phase - kotlin.math.floor(phase)) - 1f
            lp += 0.08f * (noise() - lp)
            val trem = 0.7f + 0.3f * sin(2f * PI.toFloat() * 9f * t)
            (saw * 0.45f + lp * 1.4f) * swell * trem * 0.8f
        }
    }

    /** Sonic boom: sub-bass drop + a crackling noise burst. */
    private fun wardenBoom(): ShortArray {
        var lp = 0f
        return build(1.15f) { t, _ ->
            val drop = tau(62f - 30f * t, t) * exp(-t * 2.6f) * 0.9f
            lp += 0.18f * (noise() - lp)
            val crack = lp * (if (t < 0.02f) t / 0.02f else exp(-(t - 0.02f) * 5f)) * 1.6f
            val ring = tau(420f, t) * exp(-t * 9f) * 0.18f
            (drop + crack + ring).coerceIn(-1f, 1f)
        }
    }

    /** Low wooden creak as the Warden wakes. */
    private fun wardenCreak(): ShortArray {
        var phase = 0f
        return build(0.9f) { t, _ ->
            val f = 55f + 35f * sin(2f * PI.toFloat() * 1.3f * t) + 8f * noise()
            phase += f / RATE
            val buzz = (2f * (phase - kotlin.math.floor(phase)) - 1f)
            val env = if (t < 0.1f) t / 0.1f else exp(-(t - 0.1f) * 3f)
            buzz * env * 0.55f
        }
    }

    /** Arrow thunk into a block. */
    private fun arrowHit(): ShortArray {
        var lp = 0f
        return build(0.32f) { t, _ ->
            lp += 0.3f * (noise() - lp)
            val thunk = tau(180f - 120f * t, t) * exp(-t * 26f) * 0.8f
            val wobble = tau(320f, t) * sin(2f * PI.toFloat() * 38f * t) * exp(-t * 12f) * 0.25f
            thunk + lp * exp(-t * 40f) * 0.9f + wobble
        }
    }

    /** "Deal with it" — two quick rising synth blips + a sparkle. */
    private fun coolShades(): ShortArray = build(0.7f) { t, _ ->
        fun blip(start: Float, f: Float): Float {
            val tt = t - start
            if (tt < 0f || tt > 0.16f) return 0f
            val sq = if (sin(2f * PI.toFloat() * f * tt) >= 0f) 1f else -1f
            return sq * exp(-tt * 14f) * 0.28f
        }
        val sparkle = if (t > 0.3f) tau(2093f, t) * exp(-(t - 0.3f) * 7f) * 0.22f else 0f
        blip(0f, 523f) + blip(0.12f, 784f) + sparkle
    }

    /** Villager "hmmm": nasal formant hum with a pitch dip. */
    private fun villagerHmmm(): ShortArray {
        var phase = 0f
        return build(0.85f) { t, _ ->
            val f = 170f - 40f * sin(PI.toFloat() * (t / 0.85f)) + 6f * sin(2f * PI.toFloat() * 7f * t)
            phase += f / RATE
            val p = 2f * PI.toFloat() * phase
            val voice = sin(p) * 0.5f + sin(2f * p) * 0.3f + sin(3f * p) * 0.18f + sin(5f * p) * 0.08f
            val env = if (t < 0.06f) t / 0.06f else if (t > 0.7f) exp(-(t - 0.7f) * 18f) else 1f
            voice * env * 0.55f
        }
    }

    /** XP level-up: bright rising arpeggio. */
    private fun levelUp(): ShortArray = build(0.95f) { t, _ ->
        val notes = floatArrayOf(784f, 988f, 1175f, 1568f)
        var v = 0f
        for (k in notes.indices) {
            val tt = t - k * 0.09f
            if (tt >= 0f) v += (sin(2f * PI.toFloat() * notes[k] * tt) * 0.6f + sin(4f * PI.toFloat() * notes[k] * tt) * 0.15f) * exp(-tt * 5f) * 0.22f
        }
        v
    }

    /** Soft two-note chime (pep talk). */
    private fun gentleChime(): ShortArray = build(1.4f) { t, _ ->
        val a = tau(659f, t) * exp(-t * 2.2f) * 0.3f
        val b = if (t > 0.18f) tau(988f, t - 0.18f) * exp(-(t - 0.18f) * 2.4f) * 0.26f else 0f
        a + b
    }

    /** Tiny key tick while MAGIN-X streams text. */
    private fun typeTick(): ShortArray {
        val f = 1800f + Random.nextFloat() * 900f
        return build(0.035f) { t, _ -> (tau(f, t) * 0.5f + noise() * 0.3f) * exp(-t * 120f) }
    }

    /** Low synth swell for the "MAGIN-X THINKING…" pulse. */
    private fun aiPulse(): ShortArray = build(0.6f) { t, _ ->
        val env = sin(PI.toFloat() * (t / 0.6f))
        (tau(220f, t) * 0.4f + tau(330f, t) * 0.25f + tau(440f + 30f * t, t) * 0.15f) * env * 0.35f
    }
}
