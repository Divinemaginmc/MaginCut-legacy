package com.example.engine.studio

import com.example.engine.text.TextEffect
import com.example.engine.transition.CurvePreset
import com.example.engine.transition.Easings
import com.example.engine.transition.TColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/*
 * Absolution Director (Theme engine admin level): the data it edits. Pure Kotlin, JVM unit-tested.
 * Every editable UI element has an id; an [ElementStyle] overrides its placement, look and motion.
 * A [StudioPack] is the whole design (all elements + Motion Lab + welcome), which the owner can publish.
 */

/** How an element arrives when it appears. */
enum class EnterFx(val label: String) {
    NONE("None"), FADE("Fade"), RISE("Rise"), DROP("Drop"), POP("Pop"), SLIDE_LEFT("Slide ←"), SLIDE_RIGHT("Slide →"),
    ZOOM("Zoom"), BLUR_IN("Blur in"), FLIP("Flip"), SWING("Swing");
}

/** A loop that keeps playing while the element is on screen. */
enum class IdleFx(val label: String) {
    NONE("None"), FLOAT("Float"), PULSE("Pulse"), BREATHE("Breathe"), SWAY("Sway"), SPIN("Spin"), WOBBLE("Wobble"), BLINK("Blink");
}

/** Touch feedback: how an element reacts while a finger is on it (the "crispy" press). */
enum class PressFx(val label: String) {
    NONE("None"), SQUISH("Squish"), POP("Pop"), TILT("Tilt"), SINK("Sink");
}

/** A transform in dp / degrees, composed onto the element's graphics layer. */
data class Xf(
    val alpha: Float = 1f, val tx: Float = 0f, val ty: Float = 0f, val scale: Float = 1f,
    val rot: Float = 0f, val rotX: Float = 0f, val rotY: Float = 0f, val blur: Float = 0f,
) {
    operator fun times(o: Xf) = Xf(alpha * o.alpha, tx + o.tx, ty + o.ty, scale * o.scale, rot + o.rot, rotX + o.rotX, rotY + o.rotY, blur + o.blur)
    companion object { val ID = Xf() }
}

data class ElementStyle(
    // Placement (dp, ×, degrees)
    val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f, val rotation: Float = 0f,
    // Look
    val alpha: Float = 1f, val hidden: Boolean = false, val z: Int = 0,
    val tint: TColor? = null, val tintAmount: Float = 0.35f, val blur: Float = 0f,
    // Motion
    val enter: EnterFx = EnterFx.NONE, val enterDelayMs: Int = 0, val enterMs: Int = 520, val enterCurve: CurvePreset = CurvePreset.DELUXE,
    val idle: IdleFx = IdleFx.NONE, val idleAmount: Float = 0.5f, val idlePeriodMs: Int = 2400,
    // Text engine (only for elements drawn with AbsText)
    val textFx: TextEffect? = null,
    // Phase 5: mirror, neon glow, touch feedback, text size
    val flipX: Boolean = false, val flipY: Boolean = false,
    val glow: Float = 0f, val glowColor: TColor = TColor.PRIMARY,
    val press: PressFx = PressFx.NONE,
    val textScale: Float = 1f,
    // v-2:1 timeline editor: keyframed motion (times on the screen's timeline) and a sound on enter.
    val keys: List<Keyframe> = emptyList(),
    /** Name of a ui.chat.Sfx sound played when the element's enter animation starts (null = silent). */
    val sfx: String? = null,
) {
    val isDefault: Boolean get() = this == DEFAULT
    val movesOrLooks: Boolean get() = dx != 0f || dy != 0f || scale != 1f || rotation != 0f || alpha != 1f || hidden || tint != null || blur > 0f || flipX || flipY || keys.isNotEmpty()

    fun clamped() = copy(
        dx = dx.coerceIn(-600f, 600f), dy = dy.coerceIn(-1200f, 1200f), scale = scale.coerceIn(0.2f, 4f),
        rotation = ((rotation + 540f) % 360f) - 180f, alpha = alpha.coerceIn(0f, 1f), z = z.coerceIn(-9, 9),
        tintAmount = tintAmount.coerceIn(0f, 1f), blur = blur.coerceIn(0f, 24f),
        enterDelayMs = enterDelayMs.coerceIn(0, 3000), enterMs = enterMs.coerceIn(80, 2500),
        idleAmount = idleAmount.coerceIn(0f, 1f), idlePeriodMs = idlePeriodMs.coerceIn(300, 8000),
        glow = glow.coerceIn(0f, 1f), textScale = textScale.coerceIn(0.5f, 2.5f),
        keys = keys.map { it.clamped() }.distinctBy { it.t }.sortedBy { it.t }.take(StudioTimeline.MAX_KEYS),
        sfx = sfx?.filter { it.isLetterOrDigit() || it == '_' }?.take(40)?.ifBlank { null },
    )

    companion object { val DEFAULT = ElementStyle() }
}

/** Animation engine admin controls. [speed] scales every animation in the app (2 = twice as fast). */
data class MotionLab(
    val speed: Float = 1f,
    val idle: Boolean = true,
    /** 3D stage frame cap: 0 = follow quality tier. */
    val stageFps: Int = 0,
    val textFx: Boolean = true,
) {
    fun clamped() = copy(speed = speed.coerceIn(0.25f, 3f), stageFps = if (stageFps in STAGE_FPS) stageFps else 0)
    /** Compose MotionDurationScale factor (durations are multiplied by it). */
    val durationScale: Float get() = 1f / speed.coerceIn(0.25f, 3f)
    companion object { val STAGE_FPS = listOf(0, 30, 45, 60, 90, 120) }
}

enum class WelcomeLength(val label: String, val scale: Float) { SHORT("Short", 0.7f), NORMAL("Normal", 1f), LONG("Long", 1.35f) }

data class WelcomeConfig(
    val titleIntro: TextEffect = TextEffect.SPLIT_RISE,
    val titleLoop: TextEffect = TextEffect.CHROME,
    val greetFx: TextEffect = TextEffect.SCRAMBLE,
    val length: WelcomeLength = WelcomeLength.NORMAL,
    val editorIntro: Boolean = true,
)

/**
 * Theme engine admin: app-wide colour overrides on top of the user's Deluxe palette. Null = keep the palette's
 * colour. Colours are opaque ARGB ints.
 */
data class ThemeTweak(
    val primary: Int? = null,
    val accent: Int? = null,
    val accent2: Int? = null,
    val bg: Int? = null,
) {
    val isDefault: Boolean get() = this == ThemeTweak()
}

/** Colour maths for the Director's colour picker (pure, no Android). */
object ColorMath {
    /** h 0–360, s/v 0–1 → opaque ARGB. */
    fun hsv(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val vv = v.coerceIn(0f, 1f)
        val c = vv * s.coerceIn(0f, 1f)
        val x = c * (1f - abs(hh % 2f - 1f))
        val m = vv - c
        val (r, g, b) = when (hh.toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** ARGB → [h 0–360, s 0–1, v 0–1]. */
    fun toHsv(argb: Int): FloatArray {
        val r = (argb shr 16 and 0xFF) / 255f; val g = (argb shr 8 and 0xFF) / 255f; val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, if (max == 0f) 0f else d / max, max)
    }

    fun hex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

    /** "#RRGGBB" / "RRGGBB" → opaque ARGB, else null. */
    fun parse(s: String?): Int? {
        val t = s?.trim()?.removePrefix("#") ?: return null
        if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return (0xFF shl 24) or t.toInt(16)
    }

    /** Relative luminance 0–1 (for picking readable ink on a colour). */
    fun luminance(argb: Int): Float {
        fun lin(c: Int): Float { val f = c / 255.0; return (if (f <= 0.03928) f / 12.92 else Math.pow((f + 0.055) / 1.055, 2.4)).toFloat() }
        return 0.2126f * lin(argb shr 16 and 0xFF) + 0.7152f * lin(argb shr 8 and 0xFF) + 0.0722f * lin(argb and 0xFF)
    }

    /** Swatches offered by the picker (hot, neon and cool picks that match the reference designs). */
    val SWATCHES: List<Int> = listOf(
        0xFFFF1F8F, 0xFFFF3DA8, 0xFFFF2A5F, 0xFFFF7A1A, 0xFFFFD23F, 0xFF39FF88,
        0xFF00E5C7, 0xFF39E6FF, 0xFF2A7BFF, 0xFF2A2BFF, 0xFF9D5CFF, 0xFFFFFFFF,
    ).map { it.toInt() }

    /** Dark backgrounds that keep white text readable. */
    val BG_SWATCHES: List<Int> = listOf(
        0xFF120310, 0xFF07070B, 0xFF0A0F1F, 0xFF0B1A12, 0xFF1A0A2E, 0xFF1F0A0A,
    ).map { it.toInt() }
}

data class StudioPack(
    val elements: Map<String, ElementStyle> = emptyMap(),
    val motion: MotionLab = MotionLab(),
    val welcome: WelcomeConfig = WelcomeConfig(),
    val theme: ThemeTweak = ThemeTweak(),
) {
    fun style(id: String): ElementStyle = elements[id] ?: ElementStyle.DEFAULT
    fun with(id: String, s: ElementStyle): StudioPack {
        val c = s.clamped()
        return copy(elements = if (c.isDefault) elements - id else elements + (id to c))
    }
    val editedCount: Int get() = elements.size
}

/** Pure animation maths for element motion. All functions return identity at the end / at amount 0. */
object StudioMotion {
    fun enter(fx: EnterFx, t: Float): Xf {
        if (fx == EnterFx.NONE || t >= 1f) return Xf.ID
        val c = t.coerceIn(0f, 1.3f)
        val inv = 1f - c
        val a = t.coerceIn(0f, 1f).let { (it * 1.6f).coerceAtMost(1f) }
        return when (fx) {
            EnterFx.NONE -> Xf.ID
            EnterFx.FADE -> Xf(alpha = t.coerceIn(0f, 1f))
            EnterFx.RISE -> Xf(alpha = a, ty = 36f * inv)
            EnterFx.DROP -> Xf(alpha = a, ty = -48f * inv)
            EnterFx.POP -> Xf(alpha = a, scale = 0.4f + 0.6f * c)
            EnterFx.SLIDE_LEFT -> Xf(alpha = a, tx = 90f * inv)
            EnterFx.SLIDE_RIGHT -> Xf(alpha = a, tx = -90f * inv)
            EnterFx.ZOOM -> Xf(alpha = a, scale = 1.6f - 0.6f * c)
            EnterFx.BLUR_IN -> Xf(alpha = a, blur = 18f * inv.coerceAtLeast(0f), scale = 1.06f - 0.06f * c)
            EnterFx.FLIP -> Xf(alpha = if (c < 0.5f) c * 2f else 1f, rotX = 90f * inv)
            EnterFx.SWING -> Xf(alpha = a, rot = -14f * inv, ty = 12f * inv)
        }
    }

    /** [phase] = seconds × speed / period, any real number; [amount] 0–1. */
    fun idle(fx: IdleFx, phase: Float, amount: Float): Xf {
        if (fx == IdleFx.NONE || amount <= 0f) return Xf.ID
        val s = sin(phase * 2f * PI.toFloat())
        return when (fx) {
            IdleFx.NONE -> Xf.ID
            IdleFx.FLOAT -> Xf(ty = -8f * amount * s)
            IdleFx.PULSE -> Xf(scale = 1f + 0.08f * amount * abs(s))
            IdleFx.BREATHE -> Xf(scale = 1f + 0.035f * amount * s, alpha = 1f - 0.18f * amount * (0.5f + 0.5f * s))
            IdleFx.SWAY -> Xf(rot = 6f * amount * s)
            IdleFx.SPIN -> Xf(rot = ((phase * amount) % 1f) * 360f)
            IdleFx.WOBBLE -> Xf(rot = 3f * amount * sin(phase * 4f * PI.toFloat()), scale = 1f + 0.03f * amount * s)
            IdleFx.BLINK -> Xf(alpha = 1f - amount * 0.7f * (if ((phase % 1f + 1f) % 1f < 0.12f) 1f else 0f))
        }
    }

    /** [p] = press amount (0 released … 1 fully pressed; overshoots below 0 on the release spring). */
    fun press(fx: PressFx, p: Float): Xf {
        if (fx == PressFx.NONE || p == 0f) return Xf.ID
        return when (fx) {
            PressFx.NONE -> Xf.ID
            PressFx.SQUISH -> Xf(scale = 1f - 0.08f * p)
            PressFx.POP -> Xf(scale = 1f + 0.07f * p)
            PressFx.TILT -> Xf(rotX = 10f * p, scale = 1f - 0.03f * p)
            PressFx.SINK -> Xf(ty = 3f * p, scale = 1f - 0.02f * p, alpha = 1f - 0.12f * p.coerceIn(0f, 1f))
        }
    }

    /** Eased enter progress for raw t (0–1) with the element's curve. */
    fun eased(curve: CurvePreset, t: Float): Float = Easings.cubicBezier(t, curve.x1, curve.y1, curve.x2, curve.y2)
}

/**
 * One keyframe: at [t] ms on the screen's timeline the element sits at this offset (dp), scale, rotation and
 * opacity, on top of its base placement. Between keyframes the motion is eased; before the first and after the
 * last it holds.
 */
data class Keyframe(val t: Int, val dx: Float = 0f, val dy: Float = 0f, val scale: Float = 1f, val rot: Float = 0f, val alpha: Float = 1f) {
    fun clamped() = copy(
        t = t.coerceIn(0, StudioTimeline.MAX_MS), dx = dx.coerceIn(-600f, 600f), dy = dy.coerceIn(-1200f, 1200f),
        scale = scale.coerceIn(0.1f, 4f), rot = rot.coerceIn(-720f, 720f), alpha = alpha.coerceIn(0f, 1f),
    )
}

/** Timeline maths for the CapCut-style Director (pure, unit-tested). Times are ms from the screen appearing. */
object StudioTimeline {
    const val MAX_MS = 15_000
    const val MAX_KEYS = 24
    const val SNAP_MS = 50
    const val MIN_ENTER_MS = 80
    const val MAX_ENTER_MS = 2_500

    /** Keyframe motion at [t] (identity when there are no keys). Smooth in-out between keys, hold at the ends. */
    fun keyAt(keys: List<Keyframe>, t: Float): Xf {
        if (keys.isEmpty()) return Xf.ID
        val first = keys.first(); val last = keys.last()
        if (keys.size == 1 || t <= first.t) return first.xf()
        if (t >= last.t) return last.xf()
        val i = keys.indexOfLast { it.t <= t }.coerceIn(0, keys.size - 2)
        val a = keys[i]; val b = keys[i + 1]
        val span = (b.t - a.t).coerceAtLeast(1)
        val u = ((t - a.t) / span).coerceIn(0f, 1f)
        val e = u * u * (3f - 2f * u)
        fun mix(x: Float, y: Float) = x + (y - x) * e
        return Xf(alpha = mix(a.alpha, b.alpha), tx = mix(a.dx, b.dx), ty = mix(a.dy, b.dy), scale = mix(a.scale, b.scale), rot = mix(a.rot, b.rot))
    }

    private fun Keyframe.xf() = Xf(alpha = alpha, tx = dx, ty = dy, scale = scale, rot = rot)

    /** Raw (un-eased) enter progress of [s] at timeline time [t]. */
    fun enterProgress(s: ElementStyle, t: Float): Float =
        if (s.enter == EnterFx.NONE) 1f else ((t - s.enterDelayMs) / s.enterMs.coerceAtLeast(1)).coerceIn(0f, 1f)

    /** Idle loop phase at [t]: the loop starts when the enter animation ends. */
    fun idlePhase(s: ElementStyle, t: Float): Float {
        val start = if (s.enter == EnterFx.NONE) 0 else s.enterDelayMs + s.enterMs
        return ((t - start).coerceAtLeast(0f)) / s.idlePeriodMs.coerceAtLeast(1)
    }

    /** Where the element's clip ends on the timeline (enter end, or its last keyframe). */
    fun clipEnd(s: ElementStyle): Int = maxOf(
        if (s.enter == EnterFx.NONE) 0 else s.enterDelayMs + s.enterMs,
        s.keys.lastOrNull()?.t ?: 0,
    )

    /** Timeline length shown for these styles: the latest event + a tail, at least 2 s. */
    fun length(styles: Collection<ElementStyle>, extraMs: Int = 0): Int =
        (maxOf(styles.maxOfOrNull { clipEnd(it) } ?: 0, extraMs) + 800).coerceIn(2_000, MAX_MS)

    fun snap(ms: Float, step: Int = SNAP_MS): Int = ((ms / step).let { kotlin.math.round(it) } * step).toInt().coerceIn(0, MAX_MS)

    /** Index of the keyframe within [tolMs] of [t], or -1. */
    fun keyNear(keys: List<Keyframe>, t: Float, tolMs: Float = 40f): Int =
        keys.withIndex().filter { abs(it.value.t - t) <= tolMs }.minByOrNull { abs(it.value.t - t) }?.index ?: -1

    /** Add (or replace) a keyframe at [t] holding the motion the element has there right now. */
    fun addKey(s: ElementStyle, t: Int): ElementStyle {
        val now = keyAt(s.keys, t.toFloat())
        val k = Keyframe(t, now.tx, now.ty, now.scale, now.rot, now.alpha)
        return s.copy(keys = (s.keys.filter { it.t != t } + k).sortedBy { it.t }).clamped()
    }

    /**
     * Edit the element's motion "at" time [t]: with no keyframes this is the base placement ([base]); once it has
     * keyframes it edits (creating if needed) the keyframe at [t], so dragging on the preview animates (CapCut).
     */
    fun editAt(s: ElementStyle, t: Int, base: (ElementStyle) -> ElementStyle, key: (Keyframe) -> Keyframe): ElementStyle {
        if (s.keys.isEmpty()) return base(s)
        val withKey = if (keyNear(s.keys, t.toFloat(), 1f) >= 0) s else addKey(s, t)
        return withKey.copy(keys = withKey.keys.map { if (it.t == t) key(it) else it }).clamped()
    }

    /** Toggle a keyframe at [t]: removes the one there (within [tolMs]) or adds a new one. */
    fun toggleKey(s: ElementStyle, t: Int, tolMs: Float = 40f): ElementStyle {
        val i = keyNear(s.keys, t.toFloat(), tolMs)
        return if (i >= 0) removeKey(s, i) else addKey(s, t)
    }

    /** Move keyframe [index] to time [t] (snapped; replaces any key already there). */
    fun moveKey(s: ElementStyle, index: Int, t: Float): ElementStyle {
        val k = s.keys.getOrNull(index) ?: return s
        val nt = snap(t)
        return s.copy(keys = s.keys.filterIndexed { i, o -> i != index && o.t != nt } + k.copy(t = nt)).clamped()
    }

    fun removeKey(s: ElementStyle, index: Int): ElementStyle =
        if (index !in s.keys.indices) s else s.copy(keys = s.keys.filterIndexed { i, _ -> i != index })

    /** Move the clip: new start delay (snapped). */
    fun moveClip(s: ElementStyle, delayMs: Float): ElementStyle = s.copy(enterDelayMs = snap(delayMs).coerceIn(0, 3_000))

    /** Trim the clip's right edge: new duration (snapped). */
    fun trimEnd(s: ElementStyle, durMs: Float): ElementStyle =
        s.copy(enterMs = snap(durMs, 10).coerceIn(MIN_ENTER_MS, MAX_ENTER_MS))

    /** Trim the left edge: the end stays put, the start moves. */
    fun trimStart(s: ElementStyle, startMs: Float): ElementStyle {
        val end = s.enterDelayMs + s.enterMs
        val start = snap(startMs).coerceIn(0, end - MIN_ENTER_MS).coerceAtMost(3_000)
        return s.copy(enterDelayMs = start, enterMs = (end - start).coerceIn(MIN_ENTER_MS, MAX_ENTER_MS))
    }

    /** "00:01.25" style timecode. */
    fun timecode(ms: Int): String {
        val m = ms.coerceAtLeast(0)
        val sec = m / 1000; val cs = (m % 1000) / 10
        return "%02d:%02d.%02d".format(sec / 60, sec % 60, cs)
    }
}

/** Undo / redo stack (CapCut-style), capped. */
class History<T>(private val limit: Int = 80) {
    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    /** Record [before] as an undo point (call before applying a change). */
    fun record(before: T) {
        if (undo.lastOrNull() == before) return
        undo.addLast(before)
        while (undo.size > limit) undo.removeFirst()
        redo.clear()
    }

    fun undo(current: T): T? = undo.removeLastOrNull()?.also { redo.addLast(current) }
    fun redo(current: T): T? = redo.removeLastOrNull()?.also { undo.addLast(current) }
    fun clear() { undo.clear(); redo.clear() }
}

/** Text codec for prefs / clipboard / publishing. Unknown keys are ignored, bad values fall back. */
object StudioCodec {
    private const val HEADER = "absolution-studio-pack/1"

    fun cleanId(id: String) = id.lowercase().filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }.take(48)

    fun encodeStyle(s: ElementStyle): String {
        val d = ElementStyle.DEFAULT
        val parts = mutableListOf<String>()
        fun f(k: String, v: Float, dv: Float) { if (v != dv) parts += "$k=$v" }
        fun i(k: String, v: Int, dv: Int) { if (v != dv) parts += "$k=$v" }
        f("dx", s.dx, d.dx); f("dy", s.dy, d.dy); f("sc", s.scale, d.scale); f("rot", s.rotation, d.rotation)
        f("a", s.alpha, d.alpha); if (s.hidden) parts += "hid=1"; i("z", s.z, d.z)
        s.tint?.let { parts += "tint=${it.name}" }; f("ta", s.tintAmount, d.tintAmount); f("bl", s.blur, d.blur)
        if (s.enter != d.enter) parts += "in=${s.enter.name}"; i("ind", s.enterDelayMs, d.enterDelayMs); i("inms", s.enterMs, d.enterMs)
        if (s.enterCurve != d.enterCurve) parts += "inc=${s.enterCurve.name}"
        if (s.idle != d.idle) parts += "idle=${s.idle.name}"; f("ida", s.idleAmount, d.idleAmount); i("idp", s.idlePeriodMs, d.idlePeriodMs)
        s.textFx?.let { parts += "tx=${it.name}" }
        if (s.flipX) parts += "fx=1"
        if (s.flipY) parts += "fy=1"
        f("gl", s.glow, d.glow); if (s.glowColor != d.glowColor) parts += "glc=${s.glowColor.name}"
        if (s.press != d.press) parts += "pr=${s.press.name}"
        f("ts", s.textScale, d.textScale)
        if (s.keys.isNotEmpty()) parts += "kf=" + s.keys.joinToString("|") { "${it.t}:${it.dx}:${it.dy}:${it.scale}:${it.rot}:${it.alpha}" }
        s.sfx?.let { parts += "sfx=$it" }
        return parts.joinToString(";")
    }

    fun decodeStyle(raw: String): ElementStyle {
        val m = raw.split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()
        val d = ElementStyle.DEFAULT
        fun f(k: String, dv: Float) = m[k]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: dv
        fun i(k: String, dv: Int) = m[k]?.toIntOrNull() ?: dv
        return ElementStyle(
            dx = f("dx", d.dx), dy = f("dy", d.dy), scale = f("sc", d.scale), rotation = f("rot", d.rotation),
            alpha = f("a", d.alpha), hidden = m["hid"] == "1", z = i("z", d.z),
            tint = TColor.entries.firstOrNull { it.name == m["tint"] }, tintAmount = f("ta", d.tintAmount), blur = f("bl", d.blur),
            enter = EnterFx.entries.firstOrNull { it.name == m["in"] } ?: d.enter, enterDelayMs = i("ind", d.enterDelayMs), enterMs = i("inms", d.enterMs),
            enterCurve = CurvePreset.entries.firstOrNull { it.name == m["inc"] } ?: d.enterCurve,
            idle = IdleFx.entries.firstOrNull { it.name == m["idle"] } ?: d.idle, idleAmount = f("ida", d.idleAmount), idlePeriodMs = i("idp", d.idlePeriodMs),
            textFx = TextEffect.parse(m["tx"]),
            flipX = m["fx"] == "1", flipY = m["fy"] == "1",
            glow = f("gl", d.glow), glowColor = TColor.entries.firstOrNull { it.name == m["glc"] } ?: d.glowColor,
            press = PressFx.entries.firstOrNull { it.name == m["pr"] } ?: d.press, textScale = f("ts", d.textScale),
            keys = m["kf"]?.split('|')?.mapNotNull { k ->
                val v = k.split(':')
                val t = v.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                fun g(i: Int, dv: Float) = v.getOrNull(i)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: dv
                Keyframe(t, g(1, 0f), g(2, 0f), g(3, 1f), g(4, 0f), g(5, 1f))
            } ?: emptyList(),
            sfx = m["sfx"],
        ).clamped()
    }

    fun encode(p: StudioPack): String = buildString {
        appendLine(HEADER)
        val m = p.motion
        appendLine("motion=speed=${m.speed};idle=${m.idle};fps=${m.stageFps};text=${m.textFx}")
        val w = p.welcome
        appendLine("welcome=ti=${w.titleIntro.name};tl=${w.titleLoop.name};gr=${w.greetFx.name};len=${w.length.name};ed=${w.editorIntro}")
        val t = p.theme
        if (!t.isDefault) appendLine("theme=" + listOfNotNull(
            t.primary?.let { "p=${ColorMath.hex(it)}" }, t.accent?.let { "a=${ColorMath.hex(it)}" },
            t.accent2?.let { "a2=${ColorMath.hex(it)}" }, t.bg?.let { "bg=${ColorMath.hex(it)}" },
        ).joinToString(";"))
        p.elements.toSortedMap().forEach { (id, s) -> appendLine("el:${cleanId(id)}=${encodeStyle(s)}") }
    }.trimEnd()

    /** Returns null if [raw] isn't a studio pack at all. */
    fun decode(raw: String?): StudioPack? {
        val lines = raw?.trim()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return null
        if (lines.firstOrNull() != HEADER) return null
        var motion = MotionLab(); var welcome = WelcomeConfig(); var theme = ThemeTweak(); val els = LinkedHashMap<String, ElementStyle>()
        fun kv(s: String) = s.split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        for (l in lines.drop(1)) {
            when {
                l.startsWith("motion=") -> kv(l.removePrefix("motion=")).let { m ->
                    motion = MotionLab(
                        speed = m["speed"]?.toFloatOrNull() ?: 1f, idle = m["idle"]?.toBooleanStrictOrNull() ?: true,
                        stageFps = m["fps"]?.toIntOrNull() ?: 0, textFx = m["text"]?.toBooleanStrictOrNull() ?: true,
                    ).clamped()
                }
                l.startsWith("welcome=") -> kv(l.removePrefix("welcome=")).let { m ->
                    val d = WelcomeConfig()
                    welcome = WelcomeConfig(
                        titleIntro = TextEffect.parse(m["ti"])?.takeIf { it.intro || it == TextEffect.NONE } ?: d.titleIntro,
                        titleLoop = TextEffect.parse(m["tl"])?.takeIf { it.loops || it == TextEffect.NONE } ?: d.titleLoop,
                        greetFx = TextEffect.parse(m["gr"]) ?: d.greetFx,
                        length = WelcomeLength.entries.firstOrNull { it.name == m["len"] } ?: d.length,
                        editorIntro = m["ed"]?.toBooleanStrictOrNull() ?: d.editorIntro,
                    )
                }
                l.startsWith("theme=") -> kv(l.removePrefix("theme=")).let { m ->
                    theme = ThemeTweak(ColorMath.parse(m["p"]), ColorMath.parse(m["a"]), ColorMath.parse(m["a2"]), ColorMath.parse(m["bg"]))
                }
                l.startsWith("el:") -> {
                    val eq = l.indexOf('=')
                    if (eq > 3) {
                        val id = cleanId(l.substring(3, eq))
                        val s = decodeStyle(l.substring(eq + 1))
                        if (id.isNotEmpty() && !s.isDefault) els[id] = s
                    }
                }
            }
        }
        return StudioPack(els, motion, welcome, theme)
    }
}

/**
 * ⚑ LANDMARK Director hide (v-2:2): pure maths for the small Director icon shown while the Director is
 * hidden. It snaps to the nearest left/right edge and never sits under the status bar, the navigation
 * bar / keyboard, or the app's own bottom dock. Positions are px of the icon's top-left corner.
 */
internal object DirectorFab {
    data class Pos(val x: Float, val y: Float)

    fun snap(x: Float, y: Float, size: Float, screenW: Float, screenH: Float, topInset: Float, bottomInset: Float, margin: Float): Pos {
        val left = margin
        val right = (screenW - size - margin).coerceAtLeast(left)
        val nx = if (x + size / 2f < screenW / 2f) left else right
        val minY = topInset + margin
        val maxY = (screenH - bottomInset - size - margin).coerceAtLeast(minY)
        return Pos(nx, y.coerceIn(minY, maxY))
    }

    /** Saved as fractions so a rotation / different screen still lands sensibly. */
    fun toFraction(p: Pos, screenW: Float, screenH: Float): Pair<Float, Float> =
        (if (screenW > 0f) p.x / screenW else 1f).coerceIn(0f, 1f) to (if (screenH > 0f) p.y / screenH else 0.6f).coerceIn(0f, 1f)

    fun fromFraction(fx: Float, fy: Float, screenW: Float, screenH: Float): Pos = Pos(fx * screenW, fy * screenH)
}
