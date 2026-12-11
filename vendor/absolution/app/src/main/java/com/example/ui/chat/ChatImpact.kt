package com.example.ui.chat

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * The "you actually FEEL it" layer. A process-wide impact engine every FX can hit:
 *  - camera shake (trauma-based, layered sine noise, optional horizontal-only "head shake"),
 *  - zoom punch, DARKNESS that can pulse with a heartbeat,
 *  - colour flashes / tints, a giant shadow sweeping over the screen (dragon pass),
 *  - haptics synced to the hits (heavy boom, heartbeat lub-dub, rumble, ticks).
 * Cues can be scheduled in the future (delayMs) so visuals, sound and haptics land together.
 */
object ChatImpact {
    private class Shake(val start: Long, val dur: Long, val amp: Float, val horizontal: Boolean, val freq: Float)
    private class Dark(val start: Long, val dur: Long, val strength: Float, val pulseMs: Long, val tint: Color)
    private class Flash(val start: Long, val dur: Long, val color: Color, val strength: Float)
    private class Punch(val start: Long, val dur: Long, val amount: Float)
    private class ShadowPass(val start: Long, val dur: Long, val yFrac: Float)

    private val shakes = CopyOnWriteArrayList<Shake>()
    private val darks = CopyOnWriteArrayList<Dark>()
    private val flashes = CopyOnWriteArrayList<Flash>()
    private val punches = CopyOnWriteArrayList<Punch>()
    private val shadows = CopyOnWriteArrayList<ShadowPass>()

    internal val frame = mutableLongStateOf(0L)
    internal val epoch = mutableIntStateOf(0)
    @Volatile private var activeUntil = 0L

    @Volatile private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    var hapticsEnabled = true

    fun attach(context: Context) {
        if (app == null) app = context.applicationContext
    }

    private fun now() = System.nanoTime()
    private fun ms(v: Long) = v * 1_000_000L

    private fun bump(endNs: Long) {
        if (endNs > activeUntil) activeUntil = endNs
        epoch.intValue++
    }

    // ------------------------------------------------------------------ primitives

    fun shake(amount: Float, durationMs: Long, delayMs: Long = 0, horizontal: Boolean = false, freq: Float = 1f) {
        val s = now() + ms(delayMs)
        shakes += Shake(s, ms(durationMs), amount, horizontal, freq)
        bump(s + ms(durationMs))
    }

    fun darkness(strength: Float, durationMs: Long, delayMs: Long = 0, pulseMs: Long = 0, tint: Color = Color.Black) {
        val s = now() + ms(delayMs)
        darks += Dark(s, ms(durationMs), strength, pulseMs, tint)
        bump(s + ms(durationMs))
    }

    fun flash(color: Color, strength: Float, durationMs: Long, delayMs: Long = 0) {
        val s = now() + ms(delayMs)
        flashes += Flash(s, ms(durationMs), color, strength)
        bump(s + ms(durationMs))
    }

    fun punch(amount: Float, durationMs: Long, delayMs: Long = 0) {
        val s = now() + ms(delayMs)
        punches += Punch(s, ms(durationMs), amount)
        bump(s + ms(durationMs))
    }

    fun shadowPass(durationMs: Long, delayMs: Long = 0, yFrac: Float = 0.35f) {
        val s = now() + ms(delayMs)
        shadows += ShadowPass(s, ms(durationMs), yFrac)
        bump(s + ms(durationMs))
    }

    enum class Haptic(val timings: LongArray, val amps: IntArray) {
        TICK(longArrayOf(0, 16), intArrayOf(0, 110)),
        /** One crisp 25 ms tap (arrow hit / shades snap) — the minimal-haptics default. */
        TAP(longArrayOf(0, 25), intArrayOf(0, 140)),
        /** One small, single buzz — the only vibration the Warden is allowed (user request). */
        PULSE(longArrayOf(0, 45), intArrayOf(0, 120)),
        HIT(longArrayOf(0, 28, 18, 50), intArrayOf(0, 255, 0, 150)),
        BOOM(longArrayOf(0, 40, 20, 90, 30, 160), intArrayOf(0, 255, 0, 230, 0, 120)),
        HEARTBEAT(longArrayOf(0, 45, 120, 70), intArrayOf(0, 220, 0, 150)),
        RUMBLE(longArrayOf(0, 90, 25, 130, 25, 220, 25, 160), intArrayOf(0, 80, 0, 140, 0, 230, 0, 110)),
        SOFT(longArrayOf(0, 24, 80, 24), intArrayOf(0, 70, 0, 50)),
        LAUGH(longArrayOf(0, 22, 55, 22, 55, 26), intArrayOf(0, 120, 0, 150, 0, 190)),
        CHARGE(longArrayOf(0, 60, 10, 60, 10, 60, 10, 60), intArrayOf(0, 40, 0, 80, 0, 130, 0, 200)),
        /** Warden Sonic Boom: navigator.vibrate([100, 40, 180]). */
        SONIC(longArrayOf(0, 100, 40, 180), intArrayOf(0, 255, 0, 255))
    }

    fun haptic(h: Haptic, delayMs: Long = 0) {
        if (!hapticsEnabled) return
        if (com.example.ui.cinema.Trailer.showing != null) return // no vibrations while the trailer plays
        val ctx = app ?: return
        main.postDelayed({ if (com.example.ui.cinema.Trailer.showing == null) vibrate(ctx, h) }, delayMs)
    }

    @Suppress("DEPRECATION")
    private fun vibrate(ctx: Context, h: Haptic) {
        runCatching {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (v == null || !v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= 26) {
                val effect = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(h.timings, h.amps, -1)
                else VibrationEffect.createWaveform(h.timings, -1)
                v.vibrate(effect)
            } else {
                v.vibrate(h.timings, -1)
            }
        }
    }

    // ------------------------------------------------------------------ cinematic presets

    /** Warden SONIC BOOM: darkness falls, the chest charges, then the blast tears through. */
    fun wardenBoom(chargeMs: Long = 840) {
        darkness(0.62f, chargeMs + 1300, pulseMs = 0)
        shake(0.10f, chargeMs, freq = 2.2f)                    // tremble while charging
        shake(1.0f, 760, delayMs = chargeMs)                    // the blast
        punch(0.06f, 420, delayMs = chargeMs)
        flash(Color(0xFFBFFFF9), 0.55f, 260, delayMs = chargeMs)
        flash(Color(0xFF2EF2E2), 0.25f, 700, delayMs = chargeMs + 60)
        haptic(Haptic.PULSE, chargeMs) // just the sound + one little buzz — no heavy rumble
    }

    /** Warden wakes: the world goes dark and throbs with its heartbeat. */
    fun wardenAwake(beats: Int = 5, beatMs: Long = 1_000) {
        darkness(0.5f, beats * beatMs + 600, pulseMs = beatMs, tint = Color(0xFF001014))
        for (i in 0 until beats) {
            val at = 300 + i * beatMs
            shake(0.32f, 240, delayMs = at)
            shake(0.18f, 200, delayMs = at + 170)
            punch(0.018f, 300, delayMs = at)
            if (i == 0) haptic(Haptic.PULSE, at) // one soft buzz, not a buzz per heartbeat
        }
    }

    /** Skeleton snipe: focus vignette while drawing, a tick on release, a CRACK on impact. */
    fun skeletonSnipe(releaseMs: Long = 420, hitMs: Long = 1_000) {
        darkness(0.3f, hitMs + 500)
        haptic(Haptic.TICK, releaseMs)
        shake(0.12f, 140, delayMs = releaseMs)
        shake(0.55f, 320, delayMs = hitMs)
        punch(0.03f, 260, delayMs = hitMs)
        flash(Color.White, 0.32f, 140, delayMs = hitMs)
        haptic(Haptic.HIT, hitMs)
    }

    /** Big pass: a huge shadow sweeps over, the roar rumbles the whole screen. */
    fun dragonRoar(durationMs: Long = 3_200) {
        shadowPass(durationMs, yFrac = 0.30f)
        darkness(0.28f, durationMs, tint = Color(0xFF12001E))
        flash(Color(0xFFB04DFF), 0.22f, 600, delayMs = 250)
        shake(0.55f, 1_300, delayMs = 220, freq = 0.8f)
        shake(0.25f, 900, delayMs = 1_600, freq = 0.7f)
        haptic(Haptic.RUMBLE, 200)
        haptic(Haptic.RUMBLE, 1_500)
    }

    fun capSquint() {
        shake(0.3f, 520, delayMs = 220, horizontal = true, freq = 0.55f)
        haptic(Haptic.TICK, 220); haptic(Haptic.TICK, 420)
    }

    fun laugh() {
        punch(0.035f, 260); punch(0.03f, 260, delayMs = 280); punch(0.025f, 260, delayMs = 560)
        shake(0.12f, 700, freq = 1.8f)
        haptic(Haptic.LAUGH)
    }

    fun respect() {
        flash(Color(0xFFFFD36B), 0.2f, 900, delayMs = 650)
        punch(0.02f, 500, delayMs = 650)
        haptic(Haptic.SOFT, 650)
    }

    fun support() {
        flash(Color(0xFF5AD8FF), 0.16f, 1_800)
        haptic(Haptic.SOFT, 100)
    }

    fun cool(atMs: Long = 900) {
        flash(Color.White, 0.18f, 160, delayMs = atMs)
        punch(0.03f, 320, delayMs = atMs)
        haptic(Haptic.TICK, atMs)
    }

    fun topicBreath() {
        flash(Color(0xFFE45CFF), 0.22f, 900, delayMs = 900)
        shake(0.35f, 700, delayMs = 900)
        haptic(Haptic.RUMBLE, 850)
    }

    /** Tiny recoil when you fire a message (the skeleton's bow). */
    fun recoil() {
        shake(0.07f, 120, delayMs = 200)
        haptic(Haptic.TICK, 200)
    }

    /** Someone @-mentioned you: the Warden's heart thumps. */
    fun thump() {
        shake(0.14f, 220)
        darkness(0.18f, 700, pulseMs = 700)
        haptic(Haptic.HEARTBEAT)
    }

    // ------------------------------------------------------------------ sampling

    data class Sample(val dx: Float, val dy: Float, val rot: Float, val scale: Float)

    private fun env(p: Float) = (1f - p).let { it * it }

    /** Camera transform at [t] (ns). [unit] = px per "1.0" of shake. */
    fun sample(t: Long, unit: Float): Sample {
        var dx = 0f; var dy = 0f; var rot = 0f; var scale = 1f
        val sec = t / 1e9f
        for (s in shakes) {
            if (t < s.start) continue
            val p = (t - s.start).toFloat() / s.dur
            if (p >= 1f) { shakes.remove(s); continue }
            val a = s.amp * env(p) * unit
            val f = s.freq
            dx += a * (sin(sec * 71f * f) * 0.6f + sin(sec * 113f * f + 1.3f) * 0.4f)
            if (!s.horizontal) {
                dy += a * (sin(sec * 89f * f + 0.7f) * 0.6f + sin(sec * 131f * f + 2.1f) * 0.4f)
                rot += s.amp * env(p) * 1.4f * sin(sec * 53f * f + 0.4f)
            }
        }
        for (pu in punches) {
            if (t < pu.start) continue
            val p = (t - pu.start).toFloat() / pu.dur
            if (p >= 1f) { punches.remove(pu); continue }
            // fast in, elastic-ish settle
            val k = if (p < 0.18f) p / 0.18f else exp(-(p - 0.18f) * 6f) * (1f - p)
            scale += pu.amount * k
        }
        return Sample(dx, dy, rot, scale)
    }

    internal fun isActive(t: Long) = t < activeUntil

    internal fun drawOverlay(scope: androidx.compose.ui.graphics.drawscope.DrawScope, t: Long) = with(scope) {
        // Darkness (vignette closing in, optionally throbbing like a heartbeat)
        var dark = 0f
        var tint = Color.Black
        for (d in darks) {
            if (t < d.start) continue
            val p = (t - d.start).toFloat() / d.dur
            if (p >= 1f) { darks.remove(d); continue }
            val inOut = when {
                p < 0.12f -> p / 0.12f
                p > 0.8f -> (1f - p) / 0.2f
                else -> 1f
            }
            var v = d.strength * inOut
            if (d.pulseMs > 0) {
                val beat = ((t - d.start) / 1_000_000L % d.pulseMs).toFloat() / d.pulseMs
                val lub = exp(-((beat - 0.08f) * 14f).let { it * it })
                val dub = 0.6f * exp(-((beat - 0.26f) * 14f).let { it * it })
                v *= 0.55f + 0.45f * (lub + dub)
            }
            if (v > dark) { dark = v; tint = d.tint }
        }
        if (dark > 0.001f) {
            val r = max(size.width, size.height) * 0.75f
            drawRect(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    0.35f to tint.copy(alpha = dark * 0.35f),
                    1f to tint.copy(alpha = (dark * 1.25f).coerceAtMost(0.96f)),
                    center = Offset(size.width / 2f, size.height * 0.45f),
                    radius = r
                )
            )
        }
        // Giant shadow passing overhead (dragon)
        for (sp in shadows) {
            if (t < sp.start) continue
            val p = (t - sp.start).toFloat() / sp.dur
            if (p >= 1f) { shadows.remove(sp); continue }
            val w = size.width * 1.6f
            val cx = -w / 2f + (size.width + w) * p
            val cy = size.height * (sp.yFrac + 0.25f * p)
            val a = sin(p * PI.toFloat()).coerceAtLeast(0f)
            drawOval(
                Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.55f * a), Color.Black.copy(alpha = 0.25f * a), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = w / 2f
                ),
                topLeft = Offset(cx - w / 2f, cy - size.height * 0.28f),
                size = Size(w, size.height * 0.56f)
            )
        }
        // Flashes / tints
        for (f in flashes) {
            if (t < f.start) continue
            val p = (t - f.start).toFloat() / f.dur
            if (p >= 1f) { flashes.remove(f); continue }
            val a = f.strength * (if (p < 0.1f) p / 0.1f else (1f - p) / 0.9f)
            drawRect(f.color.copy(alpha = a.coerceIn(0f, 1f)), blendMode = BlendMode.Screen)
        }
    }
}

/** Applies the impact camera (shake / rotation / zoom punch) to the content it wraps. */
fun Modifier.chatImpactCamera(): Modifier = this.graphicsLayer {
    val t = ChatImpact.frame.longValue.let { if (it == 0L) 0L else System.nanoTime() }
    if (t == 0L) return@graphicsLayer
    val s = ChatImpact.sample(t, unit = 14f * density)
    translationX = s.dx
    translationY = s.dy
    rotationZ = s.rot
    scaleX = s.scale
    scaleY = s.scale
}

/**
 * Drives the impact frame clock (only while something is playing) and draws darkness, flashes
 * and shadows on top of the thread. Place once, above the chat content.
 */
@Composable
fun ChatImpactHost(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ChatImpact.attach(context) }
    val epoch = ChatImpact.epoch.intValue
    LaunchedEffect(epoch) {
        while (ChatImpact.isActive(System.nanoTime() - 0L)) {
            withFrameNanos { ChatImpact.frame.longValue = it }
        }
        ChatImpact.frame.longValue = 0L
    }
    if (ChatImpact.frame.longValue == 0L) return
    Canvas(modifier = modifier.fillMaxSize()) {
        ChatImpact.frame.longValue
        ChatImpact.drawOverlay(this, System.nanoTime())
    }
}
