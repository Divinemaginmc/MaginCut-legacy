package com.example.engine.transition

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Transition Studio data model: pure Kotlin (no Android / Compose), so it is unit-tested on the JVM.
 * Everything the studio edits is a [TransitionSpec] per [Moment]; a [TransitionPreset] is one spec per moment.
 */

/** Where in the app a transition plays. Only `live` moments are wired to real screens so far. */
enum class Moment(val label: String, val hint: String, val live: Boolean = true) {
    TAB("Tab switch", "Plus · Memory · Watch · Messages"),
    OPEN_CHAT("Open chat", "Inbox → conversation"),
    BACK("Back", "Conversation → inbox"),
}

/** The effects library (like a video editor's transitions bin). */
enum class TransitionKind(
    val label: String,
    val group: String,
    /** Uses direction (push-like). */
    val directional: Boolean = false,
    /** Grows from an origin point (reveal-like). */
    val hasOrigin: Boolean = false,
    /** Uses the dip colour. */
    val hasColor: Boolean = false,
    /** Blur / slice / 3D work: swapped for a lighter one on the Battery tier. */
    val heavy: Boolean = false,
    /** Needs Experimental → "Cube & page-curl transitions". */
    val experimental: Boolean = false,
    /** The old screen animates above the new one. */
    val outgoingOnTop: Boolean = false,
) {
    CUT("Cut", "Basic"),
    CROSS_DISSOLVE("Cross dissolve", "Basic"),
    DIP_BLACK("Dip to black", "Basic"),
    DIP_COLOR("Dip to colour", "Basic", hasColor = true),
    PUSH("Push", "Motion", directional = true),
    SLIDE_OVER("Slide over", "Motion", directional = true),
    GLASS_SWIPE("Glass swipe", "Motion", directional = true, heavy = true),
    ZOOM_BLUR("Zoom blur", "Motion", heavy = true),
    CARD_MORPH("Card morph", "Motion", hasOrigin = true),
    LIQUID_MORPH("Liquid morph", "Reveal", hasOrigin = true),
    INK_BLEED("Ink bleed", "Reveal", hasOrigin = true),
    IRIS("Iris", "Reveal", hasOrigin = true),
    SHURIKEN_WIPE("Shuriken wipe", "Reveal", hasOrigin = true),
    GLITCH_CUT("Glitch cut", "Stylized", hasColor = true, heavy = true),
    LIGHT_LEAK("Light leak", "Stylized", hasColor = true),
    CUBE("Cube", "3D", directional = true, heavy = true, experimental = true),
    PAGE_TURN("Page turn", "3D", directional = true, heavy = true, experimental = true, outgoingOnTop = true);

    companion object {
        fun parse(s: String?): TransitionKind? = entries.firstOrNull { it.name == s }
    }
}

/** "Comes from" side for directional effects. AUTO = follows navigation (next tab from the right, back from the left). */
enum class TDirection(val label: String, val dx: Int, val dy: Int) {
    AUTO("Auto", 0, 0), FROM_RIGHT("→ in", 1, 0), FROM_LEFT("← in", -1, 0), FROM_BOTTOM("↑ in", 0, 1), FROM_TOP("↓ in", 0, -1);
}

enum class TOrigin(val label: String, val x: Float, val y: Float) {
    NAV("Nav bar", 0.5f, 0.96f), CENTER("Centre", 0.5f, 0.5f), TOP("Top", 0.5f, 0.04f), CORNER("Corner", 0.94f, 0.94f);
}

enum class TColor(val label: String) { PRIMARY("Theme"), ACCENT("Accent"), BLACK("Black"), WHITE("White") }

enum class EasingMode { CURVE, SPRING }

/** Named Bézier curves offered as one-tap presets in the curve editor. */
enum class CurvePreset(val label: String, val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    LINEAR("Linear", 0f, 0f, 1f, 1f),
    EASE("Ease", 0.25f, 0.1f, 0.25f, 1f),
    EASE_OUT("Ease out", 0f, 0f, 0.2f, 1f),
    EASE_IN_OUT("In-out", 0.65f, 0f, 0.35f, 1f),
    DELUXE("Deluxe", 0.2f, 0.85f, 0.15f, 1f),
    OVERSHOOT("Overshoot", 0.34f, 1.45f, 0.64f, 1f),
}

data class TransitionSpec(
    val kind: TransitionKind = TransitionKind.CROSS_DISSOLVE,
    val durationMs: Int = 400,
    val easing: EasingMode = EasingMode.CURVE,
    val x1: Float = 0.2f, val y1: Float = 0.85f, val x2: Float = 0.15f, val y2: Float = 1f,
    /** Spring stiffness (Compose units, 50–1500). */
    val stiffness: Float = 380f,
    /** 0 = no bounce, 0.8 = very bouncy (damping ratio = 1 − bounce). */
    val bounce: Float = 0.15f,
    val direction: TDirection = TDirection.AUTO,
    val origin: TOrigin = TOrigin.NAV,
    /** 0–1: blur amount, scale distance, glitch jitter, leak strength… */
    val intensity: Float = 0.6f,
    val color: TColor = TColor.PRIMARY,
    /** Play the effect backwards (the old screen leaves the way a new one would arrive). */
    val reverse: Boolean = false,
) {
    val dampingRatio: Float get() = (1f - bounce).coerceIn(0.2f, 1f)

    /** Length of the transition clip on the timeline (spring: time until it settles). */
    val lengthMs: Int get() = when {
        kind == TransitionKind.CUT -> 0
        easing == EasingMode.SPRING -> Easings.springSettleMs(stiffness, dampingRatio)
        else -> durationMs
    }

    fun clamped(): TransitionSpec = copy(
        durationMs = durationMs.coerceIn(MIN_MS, MAX_MS),
        x1 = x1.coerceIn(0f, 1f), x2 = x2.coerceIn(0f, 1f),
        y1 = y1.coerceIn(-0.6f, 1.6f), y2 = y2.coerceIn(-0.6f, 1.6f),
        stiffness = stiffness.coerceIn(50f, 1500f),
        bounce = bounce.coerceIn(0f, 0.8f),
        intensity = intensity.coerceIn(0f, 1f),
    )

    fun withCurve(c: CurvePreset) = copy(easing = EasingMode.CURVE, x1 = c.x1, y1 = c.y1, x2 = c.x2, y2 = c.y2)

    /** Eased progress at raw time fraction [f] (0–1 of [lengthMs]). Used by the preview monitor. */
    fun eased(f: Float): Float = when {
        kind == TransitionKind.CUT -> if (f > 0f) 1f else 0f
        easing == EasingMode.SPRING -> Easings.spring(f * lengthMs / 1000f, stiffness, dampingRatio)
        else -> Easings.cubicBezier(f, x1, y1, x2, y2)
    }

    companion object {
        const val MIN_MS = 100
        const val MAX_MS = 1200
    }
}

data class TransitionPreset(val name: String, val specs: Map<Moment, TransitionSpec>, val builtIn: Boolean = false) {
    fun spec(m: Moment): TransitionSpec = specs[m] ?: Presets.DELUXE.specs.getValue(m)
}

object Presets {
    private val deluxeCurve = CurvePreset.DELUXE

    val DELUXE = TransitionPreset(
        "Deluxe", mapOf(
            Moment.TAB to TransitionSpec(TransitionKind.LIQUID_MORPH, 520, origin = TOrigin.NAV, intensity = 0.6f).withCurve(deluxeCurve),
            Moment.OPEN_CHAT to TransitionSpec(TransitionKind.GLASS_SWIPE, 420, easing = EasingMode.SPRING, stiffness = 420f, bounce = 0.12f, intensity = 0.5f),
            Moment.BACK to TransitionSpec(TransitionKind.SLIDE_OVER, 340, reverse = true).withCurve(CurvePreset.EASE_OUT),
        ), builtIn = true,
    )
    val CLASSIC_INK = TransitionPreset(
        "Classic ink", mapOf(
            Moment.TAB to TransitionSpec(TransitionKind.INK_BLEED, 520, origin = TOrigin.NAV).withCurve(CurvePreset.EASE_OUT),
            Moment.OPEN_CHAT to TransitionSpec(TransitionKind.SLIDE_OVER, 380, easing = EasingMode.SPRING, stiffness = 300f, bounce = 0.14f),
            Moment.BACK to TransitionSpec(TransitionKind.SLIDE_OVER, 260, reverse = true).withCurve(CurvePreset.EASE),
        ), builtIn = true,
    )
    val CINEMATIC = TransitionPreset(
        "Cinematic", mapOf(
            Moment.TAB to TransitionSpec(TransitionKind.LIGHT_LEAK, 680, intensity = 0.75f, color = TColor.ACCENT).withCurve(CurvePreset.EASE_IN_OUT),
            Moment.OPEN_CHAT to TransitionSpec(TransitionKind.ZOOM_BLUR, 560, intensity = 0.7f).withCurve(deluxeCurve),
            Moment.BACK to TransitionSpec(TransitionKind.DIP_BLACK, 480).withCurve(CurvePreset.EASE_IN_OUT),
        ), builtIn = true,
    )
    val SNAPPY = TransitionPreset(
        "Snappy", mapOf(
            Moment.TAB to TransitionSpec(TransitionKind.PUSH, 240).withCurve(CurvePreset.EASE_OUT),
            Moment.OPEN_CHAT to TransitionSpec(TransitionKind.PUSH, 260, easing = EasingMode.SPRING, stiffness = 900f, bounce = 0.05f),
            Moment.BACK to TransitionSpec(TransitionKind.PUSH, 220).withCurve(CurvePreset.EASE_OUT),
        ), builtIn = true,
    )
    val SMOOTH = TransitionPreset(
        "Smooth", mapOf(
            Moment.TAB to TransitionSpec(TransitionKind.CROSS_DISSOLVE, 380).withCurve(CurvePreset.EASE_IN_OUT),
            Moment.OPEN_CHAT to TransitionSpec(TransitionKind.SLIDE_OVER, 440).withCurve(deluxeCurve),
            Moment.BACK to TransitionSpec(TransitionKind.SLIDE_OVER, 380, reverse = true).withCurve(deluxeCurve),
        ), builtIn = true,
    )
    val MINIMAL = TransitionPreset(
        "Minimal", mapOf(
            Moment.TAB to TransitionSpec(TransitionKind.CROSS_DISSOLVE, 160).withCurve(CurvePreset.EASE),
            Moment.OPEN_CHAT to TransitionSpec(TransitionKind.CROSS_DISSOLVE, 180).withCurve(CurvePreset.EASE),
            Moment.BACK to TransitionSpec(TransitionKind.CROSS_DISSOLVE, 160).withCurve(CurvePreset.EASE),
        ), builtIn = true,
    )

    val BUILT_IN = listOf(DELUXE, CLASSIC_INK, CINEMATIC, SNAPPY, SMOOTH, MINIMAL)
    const val MAX_CUSTOM = 8
}

/** Why a transition was changed from what the studio says (shown under the preview). */
enum class Downgrade(val note: String) {
    NONE(""),
    SYSTEM_OFF("Android \"Remove animations\" is on: screens cut instantly."),
    REDUCED("Reduce motion is on: a short dissolve is used."),
    BATTERY("Battery quality: a lighter version of this effect plays."),
    EXPERIMENTAL_OFF("Turn on Experimental → Cube & page-curl transitions to use this one. Push plays meanwhile."),
}

object TransitionRules {
    /**
     * What actually plays. [systemScale] = Android animator duration scale (0 = "Remove animations"),
     * [reducedMotion] = the app's own setting, [battery] = Animation engine tier is BATTERY.
     */
    fun resolve(spec: TransitionSpec, systemScale: Float, reducedMotion: Boolean, battery: Boolean, experimental3d: Boolean): Pair<TransitionSpec, Downgrade> {
        if (systemScale == 0f) return spec.copy(kind = TransitionKind.CUT) to Downgrade.SYSTEM_OFF
        if (reducedMotion) return TransitionSpec(TransitionKind.CROSS_DISSOLVE, 160).withCurve(CurvePreset.EASE) to Downgrade.REDUCED
        var s = spec.clamped()
        var why = Downgrade.NONE
        if (s.kind.experimental && !experimental3d) { s = s.copy(kind = TransitionKind.PUSH); why = Downgrade.EXPERIMENTAL_OFF }
        if (battery && s.kind.heavy) {
            s = s.copy(kind = lighter(s.kind))
            if (why == Downgrade.NONE) why = Downgrade.BATTERY
        }
        return s to why
    }

    fun lighter(k: TransitionKind): TransitionKind = when (k) {
        TransitionKind.GLASS_SWIPE -> TransitionKind.SLIDE_OVER
        TransitionKind.ZOOM_BLUR -> TransitionKind.CARD_MORPH
        TransitionKind.GLITCH_CUT -> TransitionKind.DIP_COLOR
        TransitionKind.CUBE, TransitionKind.PAGE_TURN -> TransitionKind.PUSH
        else -> k
    }
}

/** Plain-text codec for prefs: `kind=PUSH;ms=240;…`, moments joined with `|`, presets with `\n`. */
object TransitionCodec {
    fun encode(s: TransitionSpec): String = listOf(
        "kind=${s.kind.name}", "ms=${s.durationMs}", "ease=${s.easing.name}",
        "bz=${s.x1}:${s.y1}:${s.x2}:${s.y2}", "k=${s.stiffness}", "b=${s.bounce}",
        "dir=${s.direction.name}", "org=${s.origin.name}", "int=${s.intensity}", "col=${s.color.name}", "rev=${s.reverse}",
    ).joinToString(";")

    fun decode(raw: String?, fallback: TransitionSpec = TransitionSpec()): TransitionSpec {
        if (raw.isNullOrBlank()) return fallback
        val m = raw.split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()
        val bz = m["bz"]?.split(':')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 }
        return TransitionSpec(
            kind = TransitionKind.parse(m["kind"]) ?: fallback.kind,
            durationMs = m["ms"]?.toIntOrNull() ?: fallback.durationMs,
            easing = EasingMode.entries.firstOrNull { it.name == m["ease"] } ?: fallback.easing,
            x1 = bz?.get(0) ?: fallback.x1, y1 = bz?.get(1) ?: fallback.y1, x2 = bz?.get(2) ?: fallback.x2, y2 = bz?.get(3) ?: fallback.y2,
            stiffness = m["k"]?.toFloatOrNull() ?: fallback.stiffness,
            bounce = m["b"]?.toFloatOrNull() ?: fallback.bounce,
            direction = TDirection.entries.firstOrNull { it.name == m["dir"] } ?: fallback.direction,
            origin = TOrigin.entries.firstOrNull { it.name == m["org"] } ?: fallback.origin,
            intensity = m["int"]?.toFloatOrNull() ?: fallback.intensity,
            color = TColor.entries.firstOrNull { it.name == m["col"] } ?: fallback.color,
            reverse = m["rev"]?.toBooleanStrictOrNull() ?: fallback.reverse,
        ).clamped()
    }

    fun encodePreset(p: TransitionPreset): String =
        clean(p.name) + "|" + Moment.entries.joinToString("|") { m -> m.name + "@" + encode(p.spec(m)) }

    fun decodePreset(raw: String?): TransitionPreset? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split('|')
        val name = parts.first().trim().ifBlank { return null }
        val specs = parts.drop(1).mapNotNull { seg ->
            val at = seg.indexOf('@'); if (at <= 0) return@mapNotNull null
            val m = Moment.entries.firstOrNull { it.name == seg.substring(0, at) } ?: return@mapNotNull null
            m to decode(seg.substring(at + 1), Presets.DELUXE.spec(m))
        }.toMap()
        return TransitionPreset(name, Moment.entries.associateWith { specs[it] ?: Presets.DELUXE.spec(it) })
    }

    fun encodePresets(list: List<TransitionPreset>) = list.joinToString("\n") { encodePreset(it) }
    fun decodePresets(raw: String?): List<TransitionPreset> = raw.orEmpty().lines().mapNotNull { decodePreset(it) }

    /** Preset names can't contain the separators. */
    fun clean(name: String) = name.replace(Regex("[|@;=\\n]"), " ").trim().take(24)
}

object Easings {
    /** CSS-style cubic Bézier (P0 = 0,0 · P3 = 1,1): solve x(t) = f by Newton + bisection, return y(t). */
    fun cubicBezier(f: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        if (f <= 0f) return 0f
        if (f >= 1f) return 1f
        fun bx(t: Float) = 3 * (1 - t) * (1 - t) * t * x1 + 3 * (1 - t) * t * t * x2 + t * t * t
        fun by(t: Float) = 3 * (1 - t) * (1 - t) * t * y1 + 3 * (1 - t) * t * t * y2 + t * t * t
        fun dx(t: Float) = 3 * (1 - t) * (1 - t) * x1 + 6 * (1 - t) * t * (x2 - x1) + 3 * t * t * (1 - x2)
        var t = f
        repeat(8) {
            val err = bx(t) - f
            if (abs(err) < 1e-5f) return by(t)
            val d = dx(t)
            if (abs(d) < 1e-6f) return@repeat
            t = (t - err / d).coerceIn(0f, 1f)
        }
        var lo = 0f; var hi = 1f; t = f
        repeat(30) {
            val x = bx(t)
            if (abs(x - f) < 1e-5f) return by(t)
            if (x < f) lo = t else hi = t
            t = (lo + hi) / 2f
        }
        return by(t)
    }

    /** Position of a unit spring (mass 1) released at 0 towards 1, after [seconds]. Matches Compose's spring(). */
    fun spring(seconds: Float, stiffness: Float, damping: Float): Float {
        if (seconds <= 0f) return 0f
        val w = sqrt(stiffness.toDouble())
        val z = damping.toDouble()
        val t = seconds.toDouble()
        val x = when {
            z < 1.0 -> {
                val wd = w * sqrt(1 - z * z)
                1 - exp(-z * w * t) * (cos(wd * t) + (z * w / wd) * sin(wd * t))
            }
            z == 1.0 -> 1 - exp(-w * t) * (1 + w * t)
            else -> {
                val s = w * sqrt(z * z - 1)
                val r1 = -z * w + s; val r2 = -z * w - s
                1 - (r2 * exp(r1 * t) - r1 * exp(r2 * t)) / (r2 - r1)
            }
        }
        return x.toFloat()
    }

    /** Time until the spring stays within 0.1 % of rest (what the timeline shows as the clip length). */
    fun springSettleMs(stiffness: Float, damping: Float): Int {
        var lastOutside = 0
        var ms = 0
        while (ms <= 4000) {
            if (abs(1f - spring(ms / 1000f, stiffness, damping)) > 0.001f) lastOutside = ms
            ms += 4
        }
        return (lastOutside + 4).coerceIn(60, 4000)
    }
}
