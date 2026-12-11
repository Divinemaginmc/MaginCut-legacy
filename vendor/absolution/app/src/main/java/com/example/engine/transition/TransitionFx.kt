package com.example.engine.transition

import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.engine.Experimental
import com.example.engine.anim.AnimTier
import com.example.engine.anim.AnimationEngine
import com.example.engine.theme.ThemeEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** A transition with every rule applied (system / reduce motion / tier / Experimental), ready to draw. */
@Immutable
data class ResolvedTransition(
    val spec: TransitionSpec,
    val why: Downgrade,
    val dx: Int,
    val dy: Int,
    val tint: Color,
    val blur: Boolean,
) {
    /** The new screen goes under the old one (reverse playback, or effects like Page turn). */
    val newUnderOld: Boolean get() = spec.reverse != spec.kind.outgoingOnTop
}

/** One navigation step: which moment it is and which way it went (+1 forward / −1 back). */
@Immutable
data class NavStep(val moment: Moment, val dir: Int)

/**
 * Remembers the previous [target] and classifies each change into a [NavStep]. Read it during the same
 * composition that changes the target, so AnimatedContent and its children see the same step.
 */
@Composable
fun <T> rememberNavStep(target: T, initial: NavStep, classify: (from: T, to: T) -> NavStep): NavStep {
    val holder = remember { arrayOf<Any?>(target, initial) }
    if (holder[0] != target) {
        @Suppress("UNCHECKED_CAST")
        holder[1] = classify(holder[0] as T, target)
        holder[0] = target
    }
    return holder[1] as NavStep
}

/** Resolves the studio spec for [step] against the system, the app's Reduce motion, the quality tier and Experimental. */
@Composable
fun rememberResolvedTransition(step: NavStep, reducedMotion: Boolean, specOverride: TransitionSpec? = null): ResolvedTransition {
    val specs by TransitionEngine.specs.collectAsState()
    val sys by TransitionEngine.systemScale.collectAsState()
    val tier by AnimationEngine.tier.collectAsState()
    val flags by Experimental.on.collectAsState()
    val pal by ThemeEngine.palette.collectAsState()
    val ctx = LocalContext.current
    remember(step) { TransitionEngine.refreshSystemScale(ctx) }
    val raw = specOverride ?: specs[step.moment] ?: Presets.DELUXE.spec(step.moment)
    return remember(raw, sys, reducedMotion, tier, flags, pal, step.dir) {
        val (s, why) = TransitionRules.resolve(raw, sys, reducedMotion, tier == AnimTier.BATTERY, Experimental.CUBE_CURL.id in flags)
        val auto = if (step.dir >= 0) 1 else -1
        val dx = if (s.direction == TDirection.AUTO) auto else s.direction.dx
        val dy = if (s.direction == TDirection.AUTO) 0 else s.direction.dy
        val tint = when (s.color) {
            TColor.PRIMARY -> pal.primary
            TColor.ACCENT -> pal.accent
            TColor.BLACK -> Color.Black
            TColor.WHITE -> Color.White
        }
        val blur = Build.VERSION.SDK_INT >= 31 && (tier == AnimTier.ULTRA || tier == AnimTier.HIGH)
        ResolvedTransition(s, why, dx, dy, tint, blur)
    }
}

fun TransitionSpec.animationSpec(): FiniteAnimationSpec<Float> = when {
    kind == TransitionKind.CUT -> snap()
    easing == EasingMode.SPRING -> spring(dampingRatio = dampingRatio, stiffness = stiffness, visibilityThreshold = 0.002f)
    else -> tween(durationMs, easing = CubicBezierEasing(x1, y1, x2, y2))
}

private var zSeq = 0f

/**
 * `transitionSpec` for an AnimatedContent driven by the studio. Compose's built-in enter/exit are switched
 * off; each child animates itself with [absTransition] so every effect (clips, blur, slices, 3D) is possible.
 */
fun absContentTransform(r: ResolvedTransition): ContentTransform {
    val z = if (r.newUnderOld) { zSeq -= 1f; zSeq } else 1f
    return ContentTransform(EnterTransition.None, ExitTransition.None, targetContentZIndex = z, sizeTransform = SizeTransform(clip = false))
}

/**
 * Put this on the root of each AnimatedContent child. It adds an animation to the child's own enter/exit
 * transition (so AnimatedContent keeps the old screen until it finishes) and draws the effect. When idle it
 * adds nothing at all, so WebViews and video surfaces are never clipped or layered.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun AnimatedVisibilityScope.absTransition(r: ResolvedTransition, webSafe: Boolean = false): Modifier {
    val v = transition.animateFloat(transitionSpec = { r.spec.animationSpec() }, label = "abs_transition") {
        if (it == EnterExitState.Visible) 1f else 0f
    }
    val running by remember(transition) { derivedStateOf { transition.currentState != transition.targetState } }
    val path = remember { Path() }
    if (!running) return Modifier
    if (webSafe) return Modifier.webSafeFx(
        r,
        incoming = { transition.targetState == EnterExitState.Visible },
        progress = { if (transition.targetState == EnterExitState.Visible) v.value else 1f - v.value },
    )
    return Modifier.transitionFx(
        r,
        incoming = { transition.targetState == EnterExitState.Visible },
        progress = { if (transition.targetState == EnterExitState.Visible) v.value else 1f - v.value },
        path = path,
    )
}

/**
 * WebView-safe version of any transition, for screens that host a WebView (YouTube). Android can't draw a
 * WebView's GPU content through a shaped clip, a blur or an alpha layer; on many phones that kills the app
 * natively (no Kotlin exception, so no crash report). This keeps the motion — a push in the transition's
 * direction with a slight depth scale — using only translation and scale, which a WebView handles fine.
 */
fun Modifier.webSafeFx(r: ResolvedTransition, incoming: () -> Boolean, progress: () -> Float): Modifier = graphicsLayer {
    val t = progress()
    val inc = incoming()
    val (isIn, p) = if (r.spec.reverse) (!inc) to (1f - t) else inc to t
    val pc = p.c01()
    val dx = if (r.dx == 0 && r.dy == 0) 1 else r.dx
    val w = size.width; val h = size.height
    if (isIn) {
        translationX = dx * (1f - p) * w
        translationY = r.dy * (1f - p) * h
        val s = 0.94f + 0.06f * pc; scaleX = s; scaleY = s
    } else {
        translationX = -dx * p * w
        translationY = -r.dy * p * h
        val s = 1f - 0.06f * pc; scaleX = s; scaleY = s
    }
}

private fun Float.c01() = coerceIn(0f, 1f)
private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).c01(); return t * t * (3 - 2 * t) }
private fun hash(n: Float): Float { val s = sin(n * 12.9898f) * 43758.547f; return s - floor(s) }

/**
 * Draws [r]'s effect on one screen. [progress] is the eased transition time (0 → 1, may overshoot with
 * springs), [incoming] says whether this screen is the new one. Reverse playback swaps the roles and runs
 * time backwards, exactly like reversing a clip in an editor.
 */
fun Modifier.transitionFx(r: ResolvedTransition, incoming: () -> Boolean, progress: () -> Float, path: Path = Path()): Modifier {
    val k = r.spec.kind
    val i = r.spec.intensity
    fun role(): Pair<Boolean, Float> {
        val t = progress()
        val inc = incoming()
        return if (r.spec.reverse) (!inc) to (1f - t) else inc to t
    }
    return this
        .graphicsLayer {
            val (isIn, p) = role()
            val w = size.width; val h = size.height
            val pc = p.c01()
            when (k) {
                TransitionKind.CUT -> alpha = if (isIn == (p > 0f)) 1f else 0f
                TransitionKind.CROSS_DISSOLVE -> alpha = if (isIn) pc else 1f - smooth(0.55f, 1f, pc)
                TransitionKind.LIGHT_LEAK -> alpha = if (isIn) smooth(0.2f, 0.7f, pc) else 1f - smooth(0.7f, 1f, pc)
                TransitionKind.DIP_BLACK, TransitionKind.DIP_COLOR, TransitionKind.GLITCH_CUT ->
                    alpha = if (isIn) (if (p >= 0.5f) 1f else 0f) else (if (p < 0.5f) 1f else 0f)
                TransitionKind.PUSH -> {
                    translationX = if (isIn) r.dx * (1f - p) * w else -r.dx * p * w
                    translationY = if (isIn) r.dy * (1f - p) * h else -r.dy * p * h
                }
                TransitionKind.SLIDE_OVER -> {
                    translationX = if (isIn) r.dx * (1f - p) * w else -r.dx * pc * w * 0.3f
                    translationY = if (isIn) r.dy * (1f - p) * h else -r.dy * pc * h * 0.3f
                    if (isIn) shadowElevation = if (pc in 0.01f..0.99f) 24.dp.toPx() * (1f - pc) else 0f
                }
                TransitionKind.GLASS_SWIPE -> {
                    translationX = if (isIn) r.dx * (1f - p) * w * 0.35f else -r.dx * pc * w * 0.2f
                    translationY = if (isIn) r.dy * (1f - p) * h * 0.35f else -r.dy * pc * h * 0.2f
                    alpha = if (isIn) (pc * 1.6f).c01() else 1f - pc
                    blurOf(if (isIn) (1f - pc) * 26f * i else pc * 16f * i, r.blur)
                }
                TransitionKind.ZOOM_BLUR -> {
                    val s = if (isIn) 1f + 0.3f * i * (1f - p) else 1f - 0.15f * i * pc
                    scaleX = s; scaleY = s
                    alpha = if (isIn) (pc * 1.5f).c01() else 1f - pc
                    blurOf(if (isIn) (1f - pc) * 22f * i else pc * 14f * i, r.blur)
                }
                TransitionKind.CARD_MORPH -> {
                    transformOrigin = TransformOrigin(r.spec.origin.x, r.spec.origin.y)
                    if (isIn) {
                        val s = 0.78f + 0.22f * p
                        scaleX = s; scaleY = s
                        alpha = (pc * 2.2f).c01()
                        if (pc < 0.999f) { clip = true; shape = RoundedCornerShape((1f - pc) * 36.dp.toPx()) }
                    } else {
                        val s = 1f - 0.06f * pc; scaleX = s; scaleY = s
                    }
                }
                TransitionKind.LIQUID_MORPH, TransitionKind.INK_BLEED, TransitionKind.IRIS, TransitionKind.SHURIKEN_WIPE -> {
                    if (isIn) alpha = (0.45f + pc * 1.2f).c01()
                    else {
                        transformOrigin = TransformOrigin(r.spec.origin.x, r.spec.origin.y)
                        val s = 1f - 0.05f * i * pc; scaleX = s; scaleY = s
                    }
                }
                TransitionKind.CUBE -> {
                    cameraDistance = 14f * density
                    if (r.dy == 0) {
                        val d = r.dx.toFloat()
                        transformOrigin = if (isIn) TransformOrigin(if (d > 0) 0f else 1f, 0.5f) else TransformOrigin(if (d > 0) 1f else 0f, 0.5f)
                        translationX = if (isIn) d * (1f - p) * w else -d * p * w
                        rotationY = if (isIn) d * 90f * (1f - p) else -d * 90f * p
                    } else {
                        val d = r.dy.toFloat()
                        transformOrigin = if (isIn) TransformOrigin(0.5f, if (d > 0) 0f else 1f) else TransformOrigin(0.5f, if (d > 0) 1f else 0f)
                        translationY = if (isIn) d * (1f - p) * h else -d * p * h
                        rotationX = if (isIn) -d * 90f * (1f - p) else d * 90f * p
                    }
                }
                TransitionKind.PAGE_TURN -> if (!isIn) {
                    cameraDistance = 10f * density
                    val d = if (r.dx == 0) 1f else r.dx.toFloat()
                    transformOrigin = TransformOrigin(if (d > 0) 0f else 1f, 0.5f)
                    rotationY = -d * 100f * pc
                    alpha = if (abs(rotationY) < 90f) 1f else 0f
                }
            }
        }
        .drawWithContent {
            val (isIn, p) = role()
            val pc = p.c01()
            val w = size.width; val h = size.height
            val o = Offset(r.spec.origin.x * w, r.spec.origin.y * h)
            val reach = max(max(hypot(o.x, o.y), hypot(w - o.x, o.y)), max(hypot(o.x, h - o.y), hypot(w - o.x, h - o.y)))
            when {
                k == TransitionKind.LIQUID_MORPH && isIn && pc < 1f -> {
                    path.reset()
                    val base = reach * 1.12f * pc
                    val n = 56
                    for (j in 0..n) {
                        val a = (j.toFloat() / n) * 2f * PI.toFloat()
                        val rr = base * (1f + 0.07f * i * sin(5f * a + p * 7f) + 0.05f * i * sin(3f * a - p * 5f + 1.3f))
                        val x = o.x + cos(a) * rr; val y = o.y + sin(a) * rr
                        if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    clipPath(path) { this@drawWithContent.drawContent() }
                }
                k == TransitionKind.INK_BLEED && isIn && pc < 1f -> {
                    path.reset()
                    val main = reach * 1.03f * pc
                    path.addOval(Rect(o, main))
                    for (j in 0 until 6) {
                        val local = ((pc - j * 0.05f) / 0.75f).c01()
                        if (local <= 0f) continue
                        val a = j * 1.047f + 0.6f
                        val dist = reach * (0.18f + 0.22f * hash(j + 3f)) * local
                        val c = Offset(o.x + cos(a) * dist, o.y + sin(a) * dist)
                        path.addOval(Rect(c, reach * 0.42f * local * (0.6f + 0.6f * hash(j + 11f))))
                    }
                    clipPath(path) { this@drawWithContent.drawContent() }
                }
                k == TransitionKind.IRIS && isIn && pc < 1f -> {
                    path.reset(); path.addOval(Rect(o, reach * pc))
                    clipPath(path) { this@drawWithContent.drawContent() }
                    drawCircle(r.tint.copy(alpha = 0.8f * (1f - pc)), radius = reach * pc, center = o, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                }
                k == TransitionKind.SHURIKEN_WIPE && isIn && pc < 1f -> {
                    path.reset()
                    val s = reach * 2.9f * pc
                    val rot = pc * 2.36f
                    for (j in 0 until 8) {
                        val a = rot + j * (PI.toFloat() / 4f)
                        val rr = if (j % 2 == 0) s else s * 0.38f
                        val x = o.x + cos(a) * rr; val y = o.y + sin(a) * rr
                        if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    clipPath(path) { this@drawWithContent.drawContent() }
                }
                k == TransitionKind.DIP_BLACK || k == TransitionKind.DIP_COLOR -> {
                    drawContent()
                    val c = if (k == TransitionKind.DIP_BLACK) Color.Black else r.tint
                    val a = if (isIn) ((1f - pc) * 2f).c01() else (pc * 2f).c01()
                    if (a > 0f) drawRect(c, alpha = a)
                }
                k == TransitionKind.GLITCH_CUT -> glitch(pc, i, r.tint)
                k == TransitionKind.LIGHT_LEAK && isIn -> {
                    drawContent()
                    val env = sin(PI.toFloat() * pc) * (0.35f + 0.55f * i)
                    if (env > 0.01f) {
                        val x = -w * 0.6f + pc * w * 2.2f
                        drawRect(
                            Brush.linearGradient(
                                0f to Color.Transparent, 0.35f to r.tint.copy(alpha = 0.55f * env),
                                0.55f to Color(0xFFFFE2B0).copy(alpha = 0.7f * env), 0.8f to Color.Transparent,
                                start = Offset(x - w * 0.5f, 0f), end = Offset(x + w * 0.5f, h * 0.6f), tileMode = TileMode.Clamp,
                            ),
                        )
                    }
                }
                !isIn && (k == TransitionKind.SLIDE_OVER || k == TransitionKind.CARD_MORPH || k == TransitionKind.LIQUID_MORPH ||
                    k == TransitionKind.INK_BLEED || k == TransitionKind.IRIS || k == TransitionKind.SHURIKEN_WIPE) -> {
                    drawContent()
                    if (pc > 0f) drawRect(Color.Black, alpha = 0.45f * pc)
                }
                k == TransitionKind.PAGE_TURN -> {
                    drawContent()
                    if (!isIn) {
                        if (pc > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f * pc))))
                    } else if (pc < 1f) drawRect(Color.Black, alpha = 0.4f * (1f - pc))
                }
                else -> drawContent()
            }
        }
}

private fun androidx.compose.ui.graphics.GraphicsLayerScope.blurOf(radiusDp: Float, allowed: Boolean) {
    if (!allowed) return
    val px = radiusDp * density
    renderEffect = if (px >= 0.5f) BlurEffect(px, px, TileMode.Decal) else null
}

/** Glitch cut: the screen tears into sliding horizontal bands around the cut point, with colour flashes. */
private fun ContentDrawScope.glitch(p: Float, intensity: Float, tint: Color) {
    val a = (1f - abs(p - 0.5f) / 0.3f).c01() * (0.4f + 0.6f * intensity)
    if (a < 0.02f) { drawContent(); return }
    val w = size.width; val h = size.height
    val step = floor(p * 30f)
    val bands = 7
    for (b in 0 until bands) {
        val top = h * b / bands; val bottom = h * (b + 1) / bands
        val off = (hash(b * 31f + step) - 0.5f) * 2f * w * 0.09f * a
        clipRect(0f, top, w, bottom) {
            translate(left = off) { this@glitch.drawContent() }
            if (hash(b + step * 7f) > 0.68f) drawRect(tint.copy(alpha = 0.28f * a), topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(w, bottom - top))
        }
    }
}
