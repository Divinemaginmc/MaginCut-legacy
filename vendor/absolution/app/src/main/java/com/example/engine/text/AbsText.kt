package com.example.engine.text

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.example.engine.anim.AbsMotionScale
import com.example.engine.anim.AnimTier
import com.example.engine.anim.AnimationEngine
import com.example.engine.studio.StudioEngine
import com.example.engine.theme.ThemeEngine
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/**
 * **Text engine**: text with an intro (letters arrive once) and/or a loop (keeps running).
 *
 *     AbsText("ABSOLUTION", heroStyle, intro = TextEffect.SPLIT_RISE, loop = TextEffect.CHROME)
 *
 * One frame clock per text, read inside draw/graphicsLayer lambdas (no recomposition per frame except the
 * typewriter/decode text itself). Follows Motion Lab speed, and on the Battery tier or with text effects
 * off it shows the final frame (chrome stays as a still gradient).
 */
@Composable
fun AbsText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    intro: TextEffect = TextEffect.NONE,
    loop: TextEffect = TextEffect.NONE,
    play: Boolean = true,
    startDelayMs: Int = 0,
    accent: Color? = null,
    accent2: Color? = null,
    maxLines: Int = 1,
    onIntroDone: (() -> Unit)? = null,
) {
    val pal by ThemeEngine.palette.collectAsState()
    val tier by AnimationEngine.tier.collectAsState()
    val pack by StudioEngine.pack.collectAsState()
    val a1 = accent ?: pal.primary
    val a2 = accent2 ?: pal.accent
    val live = pack.motion.textFx && tier != AnimTier.BATTERY && AbsMotionScale.scaleFactor > 0f
    val introFx = if (intro.intro) intro else TextEffect.NONE
    val loopFx = if (loop.loops) loop else TextEffect.NONE
    val introEnd = TextTiming.introMs(introFx, text.length)
    val clock = rememberFxClock(text to introFx, introEnd, loopFx != TextEffect.NONE, live && play, startDelayMs, onIntroDone)

    val effStyle = if (loopFx == TextEffect.NEON) style.copy(shadow = Shadow(a1, Offset.Zero, 22f), color = Color.White) else style
    val loopMod = Modifier.loopFx(loopFx, clock, introEnd, a1, a2, live)

    when (introFx) {
        TextEffect.SPLIT_RISE, TextEffect.KINETIC_POP -> Row(modifier.then(loopMod)) {
            text.forEachIndexed { i, ch -> Letter(ch, i, effStyle, introFx, loopFx, clock, introEnd) }
        }
        TextEffect.TYPEWRITER, TextEffect.SCRAMBLE -> Box(modifier.then(loopMod)) {
            Text(text, style = effStyle, maxLines = maxLines, modifier = Modifier.graphicsLayer { alpha = 0f })
            val shown by remember(text, introFx) {
                derivedStateOf {
                    val ms = clock.value
                    if (ms >= introEnd) text
                    else if (introFx == TextEffect.TYPEWRITER) text.take(TextTiming.typed(ms.coerceAtLeast(0f), text.length)) + (if ((ms / 260f).toInt() % 2 == 0) "▌" else "")
                    else TextTiming.scramble(text, ms.coerceAtLeast(0f))
                }
            }
            Text(shown, style = effStyle, maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Clip)
        }
        else -> if (loopFx == TextEffect.WAVE) {
            Row(modifier.then(loopMod)) { text.forEachIndexed { i, ch -> Letter(ch, i, effStyle, TextEffect.NONE, loopFx, clock, introEnd) } }
        } else {
            Text(text, style = effStyle, maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Ellipsis, modifier = modifier.then(loopMod))
        }
    }
}

/** ms since the text started (negative during the start delay). Stops after the intro unless [loops]. */
@Composable
private fun rememberFxClock(key: Any, introEnd: Float, loops: Boolean, live: Boolean, delayMs: Int, onIntroDone: (() -> Unit)?): State<Float> {
    val ms = remember(key) { mutableFloatStateOf(if (live) -delayMs.toFloat() else introEnd) }
    val done by rememberUpdatedState(onIntroDone)
    LaunchedEffect(key, live, loops) {
        if (!live) { ms.floatValue = maxOf(ms.floatValue, introEnd); done?.invoke(); return@LaunchedEffect }
        var last = 0L
        var fired = ms.floatValue >= introEnd
        if (fired) done?.invoke()
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val sf = AbsMotionScale.scaleFactor
                    ms.floatValue += if (sf <= 0f) 1e6f else (now - last) / 1_000_000f / sf
                }
                last = now
            }
            if (!fired && ms.floatValue >= introEnd) { fired = true; done?.invoke() }
            if (!loops && fired) break
        }
    }
    return ms
}

@Composable
private fun Letter(ch: Char, i: Int, style: TextStyle, intro: TextEffect, loop: TextEffect, clock: State<Float>, introEnd: Float) {
    val base = Modifier.graphicsLayer {
        val ms = clock.value
        val lt = if (ms >= introEnd) 1f else TextTiming.letter(ms, i)
        when (intro) {
            TextEffect.SPLIT_RISE -> {
                translationY = (1f - TextTiming.expoOut(lt)) * size.height * 1.05f
                alpha = if (lt <= 0f) 0f else 1f
            }
            TextEffect.KINETIC_POP -> {
                val s = TextTiming.springOut(lt)
                scaleX = s; scaleY = s
                rotationZ = (1f - lt) * -16f
                translationY = (1f - TextTiming.expoOut(lt)) * size.height * 0.25f
                alpha = (lt * 3f).coerceAtMost(1f)
            }
            else -> {}
        }
        if (loop == TextEffect.WAVE) {
            val t = (ms - introEnd).coerceAtLeast(0f) / 1000f
            translationY += sin(t * 2f * PI.toFloat() / 1.4f + i * 0.55f) * size.height * 0.07f
        }
    }
    // Split rise reveals each letter from below its own baseline (a mask), like editor title templates.
    Box(if (intro == TextEffect.SPLIT_RISE) Modifier.clipToBounds() else Modifier) {
        Text(ch.toString(), style = style, maxLines = 1, softWrap = false, modifier = base)
    }
}

private fun hash(n: Float): Float { val s = sin(n * 12.9898f) * 43758.547f; return s - floor(s) }

/** Whole-text loop effects drawn over the glyphs (chrome / shimmer: SrcAtop gradient; glitch: RGB split). */
private fun Modifier.loopFx(fx: TextEffect, clock: State<Float>, introEnd: Float, a1: Color, a2: Color, live: Boolean): Modifier = when (fx) {
    TextEffect.CHROME -> this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val t = if (live) (clock.value - introEnd).coerceAtLeast(0f) / 1000f else 0.35f
            val w = size.width.coerceAtLeast(1f)
            val shift = ((t / 3.2f) % 1f) * w * 2f - w
            drawRect(
                Brush.linearGradient(
                    0f to Color(0xFFF4F6FF), 0.18f to Color(0xFF9AA3B8), 0.32f to Color.White,
                    0.46f to lerpColor(a1, Color.White, 0.35f), 0.58f to Color(0xFF5B6075), 0.72f to Color.White,
                    0.86f to lerpColor(a2, Color.White, 0.25f), 1f to Color(0xFFE8ECF8),
                    start = Offset(shift, 0f), end = Offset(shift + w, size.height * 1.4f), tileMode = TileMode.Mirror,
                ),
                blendMode = BlendMode.SrcAtop,
            )
            // Specular line riding along the top of the glyphs.
            drawRect(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.55f), 0.22f to Color.Transparent, 1f to Color.Transparent),
                blendMode = BlendMode.SrcAtop,
            )
        }
    TextEffect.SHIMMER -> this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (!live) return@drawWithContent
            val t = (clock.value - introEnd).coerceAtLeast(0f) / 1000f
            val cyc = (t % 2.6f) / 1.1f
            if (cyc <= 1f) {
                val w = size.width
                val x = -w * 0.3f + cyc * w * 1.6f
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.9f), 1f to Color.Transparent,
                        start = Offset(x - w * 0.18f, 0f), end = Offset(x + w * 0.18f, size.height),
                    ),
                    blendMode = BlendMode.SrcAtop,
                )
            }
        }
    TextEffect.NEON -> this.graphicsLayer {
        if (!live) return@graphicsLayer
        val k = floor(clock.value / 70f)
        val r = hash(k)
        alpha = if (r > 0.94f) 0.35f else if (r > 0.9f) 0.75f else 1f
    }
    TextEffect.GLITCH -> this.drawWithContent {
        val t = clock.value.coerceAtLeast(0f)
        val cycle = t % 1900f
        if (!live || cycle > 240f) { drawContent(); return@drawWithContent }
        val step = floor(t / 40f)
        val amp = size.height * 0.09f
        val dx = (hash(step) - 0.5f) * 2f * amp
        val bounds = Rect(-amp * 2, -amp, size.width + amp * 2, size.height + amp)
        drawIntoCanvas { c ->
            c.saveLayer(bounds, Paint().apply { colorFilter = ColorFilter.tint(Color(0xFFFF2A6D), BlendMode.SrcIn); alpha = 0.85f })
            translate(left = dx) { this@drawWithContent.drawContent() }
            c.restore()
            c.saveLayer(bounds, Paint().apply { colorFilter = ColorFilter.tint(Color(0xFF2BF5FF), BlendMode.SrcIn); alpha = 0.85f })
            translate(left = -dx) { this@drawWithContent.drawContent() }
            c.restore()
        }
        // Main glyphs torn into 3 bands.
        val h = size.height
        for (b in 0 until 3) {
            val off = (hash(step * 3f + b) - 0.5f) * amp * 1.4f
            clipRect(0f - amp * 2, h * b / 3f, size.width + amp * 2, h * (b + 1) / 3f) { translate(left = off) { this@drawWithContent.drawContent() } }
        }
    }
    else -> this
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t,
)
