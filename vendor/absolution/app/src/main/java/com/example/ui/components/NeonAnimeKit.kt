package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Shared palette for the Nexus surfaces (Magin AI, Settings, Profile, HUD, nav), taken from the
 * Dezmo "NEXUS" reference: deep wine glass, hot magenta, soft pink and crisp white.
 * Legacy names (Cyan, Lime, Violet) are kept so call sites stay valid; they now map onto the
 * pink/white Nexus range.
 */
object NeonInk {
    val Bg = Color(0xFF14040D)
    val BgDeep = Color(0xFF0C0207)
    val Wine = Color(0xFF5A0F33)
    val Panel = Color(0xFF24081A)
    val PanelHigh = Color(0xFF330C25)
    val PanelGlass = Color(0xD12A0A1E)
    val Hairline = Color(0x29FFFFFF)
    val Magenta = Color(0xFFFF2E9A)
    val Violet = Color(0xFFC04BFF)
    val Cyan = Color(0xFFFF8AC8)
    val Lime = Color(0xFFFFE3F1)
    val Amber = Color(0xFFFFB347)
    val TextHigh = Color(0xFFFFF2F8)
    val TextLow = Color(0xFFE2AACB)

    val AccentBrush: Brush get() = Brush.linearGradient(listOf(Magenta, Cyan, Color.White))
    val SendBrush: Brush get() = Brush.linearGradient(listOf(Magenta, Color(0xFFFF5CB8)))
}

/** Angular Nexus panel: top-start and bottom-end corners chamfered, the others nearly square. */
fun nexusCutShape(cut: Dp = 14.dp, soft: Dp = 2.dp): androidx.compose.foundation.shape.CornerBasedShape =
    androidx.compose.foundation.shape.CutCornerShape(topStart = cut, topEnd = soft, bottomEnd = cut, bottomStart = soft)

/**
 * Motion language: everything eases out like ink settling on paper. No overshoot or bouncy
 * springs, which made the old transitions read as stiff and mechanical.
 */
object InkMotion {
    /** easeOutQuint: fast start, long silky settle. */
    val EaseOut: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    /** Gentle accelerate for exits. */
    val EaseIn: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    /** Symmetric, for breathing/looping motion. */
    val EaseInOut: Easing = CubicBezierEasing(0.45f, 0f, 0.55f, 1f)

    const val REVEAL_MS = 520
}

/**
 * Ready-made ink transitions for AnimatedVisibility / AnimatedContent: content drifts in and
 * settles like ink (fade + small lift + slight scale), and leaves with a quick soft sink.
 */
object InkTransitions {
    fun enter(lift: Int = 6): androidx.compose.animation.EnterTransition =
        androidx.compose.animation.fadeIn(tween(300, easing = InkMotion.EaseOut)) +
            androidx.compose.animation.slideInVertically(tween(480, easing = InkMotion.EaseOut)) { it / lift } +
            androidx.compose.animation.scaleIn(tween(480, easing = InkMotion.EaseOut), initialScale = 0.96f)

    fun exit(drop: Int = 10): androidx.compose.animation.ExitTransition =
        androidx.compose.animation.fadeOut(tween(200, easing = InkMotion.EaseIn)) +
            androidx.compose.animation.slideOutVertically(tween(240, easing = InkMotion.EaseIn)) { it / drop } +
            androidx.compose.animation.scaleOut(tween(240, easing = InkMotion.EaseIn), targetScale = 0.98f)

    /** Rising from below (toasts, bottom bars). */
    fun riseIn(): androidx.compose.animation.EnterTransition =
        androidx.compose.animation.fadeIn(tween(280, easing = InkMotion.EaseOut)) +
            androidx.compose.animation.slideInVertically(tween(520, easing = InkMotion.EaseOut)) { it / 2 } +
            androidx.compose.animation.scaleIn(tween(520, easing = InkMotion.EaseOut), initialScale = 0.92f)

    fun sinkOut(): androidx.compose.animation.ExitTransition =
        androidx.compose.animation.fadeOut(tween(260, easing = InkMotion.EaseIn)) +
            androidx.compose.animation.slideOutVertically(tween(300, easing = InkMotion.EaseIn)) { it / 3 } +
            androidx.compose.animation.scaleOut(tween(300, easing = InkMotion.EaseIn), targetScale = 0.95f)

    /** Inline sections that push content around (banners, hints, expandable rows). */
    fun expand(): androidx.compose.animation.EnterTransition =
        androidx.compose.animation.fadeIn(tween(320, delayMillis = 60, easing = InkMotion.EaseOut)) +
            androidx.compose.animation.expandVertically(tween(440, easing = InkMotion.EaseOut), expandFrom = Alignment.Top)

    fun shrink(): androidx.compose.animation.ExitTransition =
        androidx.compose.animation.fadeOut(tween(160, easing = InkMotion.EaseIn)) +
            androidx.compose.animation.shrinkVertically(tween(280, easing = InkMotion.EaseIn), shrinkTowards = Alignment.Top)

    /** Cross-fade with a drift, for AnimatedContent swaps. */
    fun swap(up: Boolean = true): androidx.compose.animation.ContentTransform {
        val dir = if (up) 1 else -1
        val enter = androidx.compose.animation.fadeIn(tween(320, delayMillis = 40, easing = InkMotion.EaseOut)) +
            androidx.compose.animation.slideInVertically(tween(440, easing = InkMotion.EaseOut)) { dir * it / 6 }
        val exit = androidx.compose.animation.fadeOut(tween(160, easing = InkMotion.EaseIn)) +
            androidx.compose.animation.slideOutVertically(tween(200, easing = InkMotion.EaseIn)) { -dir * it / 10 }
        return enter togetherWith exit
    }
}

/**
 * An organic "ink drop" clip shape: a circle whose edge wobbles like wet ink, grown from [origin]
 * (fractions of the box) to cover the whole box at progress = 1.
 */
class InkBlobShape(
    private val progress: Float,
    private val origin: Offset = Offset(0.5f, 0.5f),
    private val seed: Float = 0f
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cx = size.width * origin.x
        val cy = size.height * origin.y
        val maxR = hypot(
            maxOf(cx, size.width - cx).toDouble(),
            maxOf(cy, size.height - cy).toDouble()
        ).toFloat() * 1.12f
        val r = maxR * progress.coerceIn(0f, 1f)
        val path = Path()
        val steps = 72
        // The wobble fades out as the drop spreads, so the final edge is clean.
        val wobble = r * 0.07f * (1f - progress).coerceIn(0f, 1f)
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * 2f * PI.toFloat()
            val n = sin(a * 3f + seed) * 0.6f + sin(a * 7f + seed * 1.7f) * 0.4f
            val rr = r + wobble * n
            val x = cx + rr * kotlin.math.cos(a)
            val y = cy + rr * sin(a)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/**
 * Reveals [content] with a spreading ink drop the first time it is composed (per [key]).
 * The clip is dropped once the reveal completes so WebViews / video surfaces aren't clipped.
 */
@Composable
fun InkRevealBox(
    key: Any?,
    modifier: Modifier = Modifier,
    origin: Offset = Offset(0.5f, 0.92f),
    enabled: Boolean = true,
    durationMillis: Int = InkMotion.REVEAL_MS,
    content: @Composable BoxScope.() -> Unit
) {
    val progress = remember(key) { Animatable(if (enabled) 0f else 1f) }
    val seed = remember(key) { (key.hashCode() % 628) / 100f }
    LaunchedEffect(key, enabled) {
        if (enabled) progress.animateTo(1f, tween(durationMillis, easing = InkMotion.EaseOut))
        else progress.snapTo(1f)
    }
    val p = progress.value
    Box(
        modifier = modifier.then(
            if (p < 0.999f) {
                Modifier.graphicsLayer {
                    clip = true
                    shape = InkBlobShape(p, origin, seed)
                    alpha = (0.35f + p * 1.3f).coerceAtMost(1f)
                }
            } else Modifier
        ),
        content = content
    )
}

/** Fades + lifts content in once (per [key]) with the ink easing: used for chat bubbles and cards. */
@Composable
fun InkRiseIn(
    key: Any?,
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    content: @Composable BoxScope.() -> Unit
) {
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        t.animateTo(1f, tween(460, delayMillis = delayMillis, easing = InkMotion.EaseOut))
    }
    Box(
        modifier = modifier.graphicsLayer {
            val v = t.value
            alpha = v
            translationY = (1f - v) * 14.dp.toPx()
            val s = 0.97f + 0.03f * v
            scaleX = s
            scaleY = s
        },
        content = content
    )
}

/** Dark, edge-to-edge Material colour scheme matching the neon-anime references. */
@Composable
fun NeonAnimeTheme(content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val scheme = remember(base) {
        darkColorScheme(
            primary = NeonInk.Magenta,
            onPrimary = Color.White,
            primaryContainer = Color(0xFF5C0F38),
            onPrimaryContainer = NeonInk.TextHigh,
            secondary = NeonInk.Cyan,
            onSecondary = Color(0xFF3A0020),
            secondaryContainer = Color(0xFF4A0D2E),
            onSecondaryContainer = NeonInk.TextHigh,
            tertiary = NeonInk.Violet,
            onTertiary = Color(0xFF1C0030),
            background = NeonInk.Bg,
            onBackground = NeonInk.TextHigh,
            surface = NeonInk.Panel,
            onSurface = NeonInk.TextHigh,
            surfaceVariant = NeonInk.PanelHigh,
            onSurfaceVariant = NeonInk.TextLow,
            surfaceContainerLowest = NeonInk.BgDeep,
            surfaceContainerLow = Color(0xFF1C0614),
            surfaceContainer = NeonInk.Panel,
            surfaceContainerHigh = NeonInk.PanelHigh,
            surfaceContainerHighest = Color(0xFF3E1030),
            outline = Color(0x55FFFFFF),
            outlineVariant = NeonInk.Hairline,
            error = Color(0xFFFF6B8B),
            errorContainer = Color(0xFF42091A),
            onErrorContainer = Color(0xFFFFD9E0),
            inverseSurface = NeonInk.TextHigh,
            inverseOnSurface = NeonInk.Bg,
            scrim = Color.Black
        )
    }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides NeonInk.TextHigh,
            content = content
        )
    }
}

/**
 * Near-black canvas with slowly drifting neon ink glows and an optional anime art banner at the
 * top that dissolves into the dark (like the reference profile/landing screens).
 */
@Composable
fun NeonAnimeBackdrop(
    modifier: Modifier = Modifier,
    @DrawableRes bannerRes: Int? = null,
    bannerHeight: Dp = 260.dp,
    bannerAlpha: Float = 0.55f,
    content: @Composable BoxScope.() -> Unit
) {
    val drift = rememberInfiniteTransition(label = "neon_backdrop_drift")
    val t by drift.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Restart),
        label = "neon_backdrop_t"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2A0619), NeonInk.Bg, NeonInk.BgDeep)))
    ) {
        if (bannerRes != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bannerHeight)
            ) {
                Image(
                    painter = painterResource(bannerRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = bannerAlpha,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to NeonInk.Bg.copy(alpha = 0.25f),
                                0.55f to NeonInk.Bg.copy(alpha = 0.55f),
                                1f to NeonInk.Bg
                            )
                        )
                )
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val a = t * 2f * PI.toFloat()
            fun glow(color: Color, cx: Float, cy: Float, r: Float) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(color, Color.Transparent),
                        center = Offset(cx, cy),
                        radius = r
                    ),
                    radius = r,
                    center = Offset(cx, cy)
                )
            }
            val w = size.width
            val h = size.height
            glow(NeonInk.Magenta.copy(alpha = 0.22f), w * (0.12f + 0.06f * sin(a)), h * (0.30f + 0.04f * sin(a * 2f)), w * 0.80f)
            glow(NeonInk.Violet.copy(alpha = 0.10f), w * (0.92f + 0.05f * sin(a + 2f)), h * (0.62f + 0.05f * sin(a + 1f)), w * 0.70f)
            glow(NeonInk.Magenta.copy(alpha = 0.14f), w * (0.40f + 0.08f * sin(a + 4f)), h * (0.96f + 0.02f * sin(a * 2f + 3f)), w * 0.75f)
            // Fine diagonal speed lines, like the Nexus poster.
            val step = 46.dp.toPx()
            var x = -h
            while (x < w) {
                drawLine(
                    color = Color.White.copy(alpha = 0.025f),
                    start = Offset(x, h),
                    end = Offset(x + h * 0.55f, 0f),
                    strokeWidth = 1f
                )
                x += step
            }
        }
        content()
    }
}

/** Glass card with a hairline gradient rim that brightens to [accent] when given. */
@Composable
fun NeonGlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    corner: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = nexusCutShape(corner.coerceAtMost(18.dp))
    val markerColor = accent ?: NeonInk.Magenta
    val rim = if (accent != null) {
        Brush.linearGradient(listOf(accent.copy(alpha = 0.75f), Color.White.copy(alpha = 0.06f), accent.copy(alpha = 0.25f)))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f)))
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(NeonInk.PanelGlass)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.035f), Color.Transparent)
                )
            )
            .border(BorderStroke(1.dp, rim), shape)
            .nexusCornerMarkers(markerColor)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Small Nexus HUD details drawn over a panel: a filled triangle tick in the top-start corner and
 * a short bright bar along the bottom-end edge (as on the Dezmo info cards).
 */
fun Modifier.nexusCornerMarkers(color: Color = NeonInk.Magenta): Modifier = this.drawWithContent {
    drawContent()
    val t = 7.dp.toPx()
    val inset = 5.dp.toPx()
    val tri = Path().apply {
        moveTo(inset + t * 1.6f, inset)
        lineTo(inset + t * 2.6f, inset)
        lineTo(inset + t * 1.6f, inset + t)
        close()
    }
    drawPath(tri, color.copy(alpha = 0.95f))
    val barW = size.width * 0.18f
    drawRect(
        color = Color.White.copy(alpha = 0.85f),
        topLeft = Offset(size.width - barW - 18.dp.toPx(), size.height - 3.dp.toPx()),
        size = Size(barW, 1.5.dp.toPx())
    )
}

/** Round gradient orb holding an icon, used for list leading icons and headers. */
@Composable
fun NeonIconOrb(
    icon: ImageVector,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    contentDescription: String? = null
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(nexusCutShape(size * 0.26f, 2.dp))
            .background(Brush.linearGradient(colors.map { it.copy(alpha = 0.24f) }))
            .border(1.dp, Brush.linearGradient(colors.map { it.copy(alpha = 0.75f) }), nexusCutShape(size * 0.26f, 2.dp))
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = colors.first(), modifier = Modifier.size(iconSize))
    }
}

/** Big bold title where one word glows in the accent gradient ("Magin **AI**"). */
@Composable
fun NeonAccentTitle(
    lead: String,
    accent: String,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 26.sp,
    accentBrush: Brush = Brush.linearGradient(listOf(Color.White, NeonInk.Cyan, NeonInk.Magenta))
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = NeonInk.TextHigh)) { append(lead) }
            withStyle(SpanStyle(brush = accentBrush)) { append(accent) }
        },
        style = TextStyle(
            fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            lineHeight = fontSize * 1.1f,
            letterSpacing = (-0.3).sp
        ),
        modifier = modifier
    )
}

/** Three ink drops that swell in sequence: a soft "thinking" indicator. */
@Composable
fun InkTypingDots(modifier: Modifier = Modifier, color: Color = NeonInk.Magenta) {
    val tr = rememberInfiniteTransition(label = "ink_typing")
    val t by tr.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "ink_typing_t"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        repeat(3) { i ->
            val phase = ((t - i * 0.18f) % 1f + 1f) % 1f
            val k = InkMotion.EaseInOut.transform(if (phase < 0.5f) phase * 2f else (1f - phase) * 2f)
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer {
                        val s = 0.6f + 0.5f * k
                        scaleX = s
                        scaleY = s
                        alpha = 0.35f + 0.65f * k
                    }
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(Color.White, color)))
            )
        }
    }
}

/** Small rounded label chip in the reference style. */
@Composable
fun NeonChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(nexusCutShape(6.dp, 1.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.55f), nexusCutShape(6.dp, 1.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text.uppercase(),
            color = color,
            fontSize = 10.sp,
            fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            maxLines = 1
        )
    }
}

// ─────────────────────────────── Nexus HUD pieces ───────────────────────────────

/** Row of white angular chevrons ( ›››› ) used as decorative HUD accents. */
@Composable
fun NexusChevrons(
    modifier: Modifier = Modifier,
    count: Int = 4,
    color: Color = Color.White,
    pointRight: Boolean = true
) {
    Canvas(modifier = modifier.size(width = (count * 9 + 4).dp, height = 12.dp)) {
        val h = size.height
        val stepX = 9.dp.toPx()
        val depth = 5.dp.toPx()
        val thick = 2.6.dp.toPx()
        for (i in 0 until count) {
            val x0 = i * stepX
            val alphaK = 0.35f + 0.65f * ((i + 1f) / count)
            val p = Path().apply {
                if (pointRight) {
                    moveTo(x0, 0f); lineTo(x0 + thick, 0f); lineTo(x0 + thick + depth, h / 2f)
                    lineTo(x0 + thick, h); lineTo(x0, h); lineTo(x0 + depth, h / 2f); close()
                } else {
                    val xr = size.width - x0
                    moveTo(xr, 0f); lineTo(xr - thick, 0f); lineTo(xr - thick - depth, h / 2f)
                    lineTo(xr - thick, h); lineTo(xr, h); lineTo(xr - depth, h / 2f); close()
                }
            }
            drawPath(p, color.copy(alpha = color.alpha * alphaK))
        }
    }
}

/** "[ DANGER ]" style bracket tag with diagonal hazard stripes behind the label. */
@Composable
fun NexusDangerTag(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = NeonInk.Magenta
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Text("[", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = com.example.ui.theme.ChakraPetchFontFamily)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .drawWithContent {
                    val step = 7.dp.toPx()
                    var x = -size.height
                    while (x < size.width) {
                        drawLine(
                            color = color.copy(alpha = 0.55f),
                            start = Offset(x, size.height),
                            end = Offset(x + size.height, 0f),
                            strokeWidth = 2.5.dp.toPx()
                        )
                        x += step
                    }
                    drawContent()
                }
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = text.uppercase(),
                color = Color.White,
                fontSize = 11.sp,
                fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
                fontWeight = FontWeight.Bold,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                letterSpacing = 1.6.sp
            )
        }
        Text("]", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = com.example.ui.theme.ChakraPetchFontFamily)
    }
}

/** Small uppercase HUD kicker ("LVL UP", "LVL-20") with a pink tick before it. */
@Composable
fun NexusKicker(text: String, modifier: Modifier = Modifier, color: Color = NeonInk.TextHigh) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(
            Modifier
                .size(width = 3.dp, height = 12.dp)
                .background(NeonInk.Magenta)
        )
        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        Text(
            text = text.uppercase(),
            color = color,
            fontSize = 11.sp,
            fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )
    }
}

/** Solid hot-pink "JOIN TO BETA" style button: cut corners and a white bar on the leading edge. */
@Composable
fun NexusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val shape = nexusCutShape(10.dp, 1.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(NeonInk.Magenta, Color(0xFFFF4FB0))))
            .clickable(enabled = enabled, onClick = onClick)
            .height(46.dp)
    ) {
        Box(
            Modifier
                .size(width = 6.dp, height = 46.dp)
                .background(Color.White)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
            }
            Text(
                text = text.uppercase(),
                color = Color.White,
                fontSize = 14.sp,
                fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
                fontWeight = FontWeight.Bold,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                letterSpacing = 1.2.sp
            )
            androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
            NexusChevrons(count = 3, color = Color.White)
        }
    }
}
