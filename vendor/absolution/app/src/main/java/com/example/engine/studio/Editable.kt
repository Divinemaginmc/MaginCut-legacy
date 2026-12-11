package com.example.engine.studio

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.zIndex
import com.example.engine.anim.AbsMotionScale
import com.example.engine.anim.AnimTier
import com.example.engine.anim.AnimationEngine
import com.example.engine.text.AbsText
import com.example.engine.text.TextEffect
import com.example.engine.theme.AbsPalette
import com.example.engine.theme.ThemeEngine
import com.example.engine.transition.TColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun AbsPalette.of(t: TColor): Color = when (t) {
    TColor.PRIMARY -> primary; TColor.ACCENT -> accent; TColor.BLACK -> Color.Black; TColor.WHITE -> Color.White
}

/**
 * Makes a UI element editable by the Absolution Director (Theme engine admin level).
 *
 * Applies the owner's override for [id] (placement, look, glow, enter animation, idle loop, touch feedback)
 * and, only while the live editor is open, reports the element's on-screen bounds so it can be selected.
 * The same [id] may be used by many elements at once (every memory card, every chat bubble): they form a
 * group that shares one style. With no override and the editor closed it costs one map lookup and adds
 * nothing to the layout or draw tree.
 */
fun Modifier.absEditable(id: String, label: String, text: Boolean = false): Modifier = composed {
    val pack by StudioEngine.pack.collectAsState()
    val editing by StudioEngine.editing.collectAsState()
    val replay by StudioEngine.replay.collectAsState()
    val tier by AnimationEngine.tier.collectAsState()
    val s = pack.style(id)
    val motionOn = tier != AnimTier.BATTERY && AbsMotionScale.scaleFactor > 0f
    val key = remember(id) { StudioEngine.newInstanceKey(id) }
    remember(id, label) { StudioEngine.noteLabel(id, label); true }

    DisposableEffect(key, editing) { onDispose { StudioEngine.unregister(key) } }

    // The element's own timeline clock (ms since it appeared): drives the enter animation, keyframes and the
    // enter sound, exactly as the Director's timeline shows them. Restarts on "Replay".
    val clipEnd = StudioTimeline.clipEnd(s)
    val clocked = s.enter != EnterFx.NONE || s.keys.isNotEmpty()
    val clock = remember(id) { Animatable(if (clocked) 0f else clipEnd.toFloat()) }
    LaunchedEffect(id, s.enter, s.enterDelayMs, s.enterMs, s.keys, s.sfx, replay, motionOn) {
        if (!editing && s.sfx != null) launch { delay(s.enterDelayMs.toLong()); StudioEngine.cue(id, s.sfx) }
        if (!clocked || !motionOn || clipEnd <= 0) { clock.snapTo(clipEnd.toFloat()); return@LaunchedEffect }
        clock.snapTo(0f)
        clock.animateTo(clipEnd.toFloat(), tween(clipEnd, easing = LinearEasing))
    }
    // Idle loop (only composed when one is set and motion is allowed; in the editor the playhead drives it).
    val idleOn = s.idle != IdleFx.NONE && pack.motion.idle && motionOn && !editing
    val phase: State<Float> = if (idleOn) {
        rememberInfiniteTransition(label = "abs_idle_$id").animateFloat(
            0f, 1f, infiniteRepeatable(tween(s.idlePeriodMs, easing = LinearEasing), RepeatMode.Restart), label = "phase",
        )
    } else remember { mutableFloatStateOf(0f) }
    // Touch feedback: fast attack on press, springy overshoot on release ("crispy").
    val pressOn = s.press != PressFx.NONE && motionOn && !editing
    val press = remember(id) { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val pal by ThemeEngine.palette.collectAsState()
    val needsLayer = s.movesOrLooks || s.enter != EnterFx.NONE || s.idle != IdleFx.NONE || pressOn
    val hiddenNow = s.hidden && !editing

    var m: Modifier = Modifier
    if (editing) m = m.onGloballyPositioned { StudioEngine.register(id, key, label, it.boundsInRoot(), text) }
    if (s.z != 0) m = m.zIndex(s.z.toFloat())
    if (pressOn) {
        m = m.pointerInput(s.press) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                scope.launch { press.animateTo(1f, tween(90)) }
                waitForUpOrCancellation(pass = PointerEventPass.Initial)
                scope.launch { press.animateTo(0f, spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMedium)) }
            }
        }
    }
    if (needsLayer) {
        m = m.graphicsLayer {
            // In the timeline editor the shared playhead decides the frame (scrub / play); otherwise the own clock.
            val ph = StudioEngine.playheadMs.floatValue
            val scrub = editing && ph >= 0f
            val t = if (scrub) ph else clock.value
            val idleXf = when {
                scrub && s.idle != IdleFx.NONE && pack.motion.idle -> StudioMotion.idle(s.idle, StudioTimeline.idlePhase(s, t), s.idleAmount)
                idleOn -> StudioMotion.idle(s.idle, phase.value, s.idleAmount)
                else -> Xf.ID
            }
            val xf = StudioMotion.enter(s.enter, StudioMotion.eased(s.enterCurve, StudioTimeline.enterProgress(s, t))) *
                idleXf * StudioTimeline.keyAt(s.keys, t) *
                StudioMotion.press(s.press, if (pressOn) press.value else 0f)
            translationX = (s.dx + xf.tx) * density
            translationY = (s.dy + xf.ty) * density
            val sc = s.scale * xf.scale
            scaleX = if (s.flipX) -sc else sc
            scaleY = if (s.flipY) -sc else sc
            rotationZ = s.rotation + xf.rot
            rotationX = xf.rotX
            if (xf.rotX != 0f) cameraDistance = 12f * density
            alpha = (s.alpha * xf.alpha).coerceIn(0f, 1f) * (if (s.hidden) (if (editing) 0.25f else 0f) else 1f)
            val blurPx = (s.blur + xf.blur) * density
            if (Build.VERSION.SDK_INT >= 31) renderEffect = if (blurPx >= 0.5f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
        }
    }
    // Neon glow: stacked soft rounded plates behind the content (no blur pass, so it's cheap on any GPU).
    if (s.glow > 0f) {
        val c = pal.of(s.glowColor)
        val g = s.glow
        m = m.drawBehind {
            val r = minOf(size.height / 2f, 24f * density)
            val reach = (6f + 18f * g) * density
            for (i in 5 downTo 1) {
                val k = reach * i / 5f
                drawRoundRect(
                    color = c, alpha = 0.16f * g * (1.15f - i / 5f),
                    topLeft = Offset(-k, -k), size = Size(size.width + 2 * k, size.height + 2 * k),
                    cornerRadius = CornerRadius(r + k),
                )
            }
        }
    }
    s.tint?.let { t ->
        val c = pal.of(t)
        // Its own offscreen layer so the tint only colours the content (and doesn't clip the glow).
        m = m.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent { drawContent(); drawRect(c, alpha = s.tintAmount, blendMode = BlendMode.SrcAtop) }
    }
    // Hidden elements don't take touches either.
    if (hiddenNow) m = m.pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    }
    this.then(m)
}

/** Text drawn by the Text engine that the Director can also restyle (effect and size are editable per element). */
@Composable
fun EditableText(
    id: String,
    label: String,
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    intro: TextEffect = TextEffect.NONE,
    loop: TextEffect = TextEffect.NONE,
    startDelayMs: Int = 0,
    onIntroDone: (() -> Unit)? = null,
) {
    val pack by StudioEngine.pack.collectAsState()
    val st = pack.style(id)
    val fx = st.textFx
    val sized = if (st.textScale != 1f && style.fontSize.isSpecified) style.copy(fontSize = style.fontSize * st.textScale) else style
    AbsText(
        text, sized, modifier.absEditable(id, label, text = true),
        intro = if (fx?.intro == true) fx else if (fx == TextEffect.NONE) TextEffect.NONE else intro,
        loop = if (fx?.loops == true) fx else if (fx == TextEffect.NONE) TextEffect.NONE else loop,
        startDelayMs = startDelayMs, onIntroDone = onIntroDone,
    )
}
