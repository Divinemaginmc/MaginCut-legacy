package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.model.ActionPulseEvent
import com.example.model.CodexEntryHighlight
import com.example.model.HudTone
import com.example.ui.theme.GoogleBlue
import com.example.ui.theme.IchigoCrimson
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.IchigoGold
import com.example.ui.theme.IchigoViolet
import com.example.ui.theme.PlayfairDisplayFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ensures full-screen Dialog windows keep system status and navigation bars hidden
 * cleanly using WindowInsetsControllerCompat sticky transient bars.
 */
@Composable
fun ImmersiveDialogSystemBarsEffect() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * Small crisp 4-point Gemini-style sparkle bot emblem drawn smoothly on Canvas.
 */
@Composable
fun GeminiSparkleBotIcon(
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.46f
        val cy = h * 0.52f
        val r = w * 0.42f

        val mainSpark = Path().apply {
            moveTo(cx, cy - r)
            quadraticTo(cx, cy, cx + r, cy)
            quadraticTo(cx, cy, cx, cy + r)
            quadraticTo(cx, cy, cx - r, cy)
            quadraticTo(cx, cy, cx, cy - r)
            close()
        }
        drawPath(
            path = mainSpark,
            brush = Brush.linearGradient(
                colors = listOf(GoogleBlue, IchigoCyan, IchigoViolet, primary),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )

        val sx = w * 0.80f
        val sy = h * 0.22f
        val sr = w * 0.16f
        val miniSpark = Path().apply {
            moveTo(sx, sy - sr)
            quadraticTo(sx, sy, sx + sr, sy)
            quadraticTo(sx, sy, sx, sy + sr)
            quadraticTo(sx, sy, sx - sr, sy)
            quadraticTo(sx, sy, sx, sy - sr)
            close()
        }
        drawPath(path = miniSpark, color = IchigoCyan)
    }
}

/** Colours for the full-screen tab transition veil. */
private data class HudVisualPalette(
    /** Gradient stops of the veil, top → bottom. */
    val veil: List<Color>,
    /** Peak opacity of the veil (purple ≈ opaque, white is deliberately translucent). */
    val veilAlpha: Float,
    val glow: Color,
    val accent: Color,
    val titleColor: Color,
    val subtitleColor: Color,
    val chevronColor: Color
)

private val PurpleVeil = HudVisualPalette(
    veil = listOf(Color(0xFF2B0A4F), Color(0xFF4A0F7E), Color(0xFF6E1A8F), Color(0xFF3A0B55)),
    veilAlpha = 0.97f,
    glow = Color(0xFFFF2E9A),
    accent = Color(0xFFFF4FB0),
    titleColor = Color.White,
    subtitleColor = Color(0xFFE9D3FF),
    chevronColor = Color.White
)

private val WhiteVeil = HudVisualPalette(
    veil = listOf(Color(0xFFFFFFFF), Color(0xFFFFF5FA), Color(0xFFFDEBF5), Color(0xFFFFFFFF)),
    veilAlpha = 0.80f,
    glow = Color(0xFFFF8AC8),
    accent = Color(0xFFE0207F),
    titleColor = Color(0xFF1A0611),
    subtitleColor = Color(0xFF5A2A45),
    chevronColor = Color(0xFFE0207F)
)

/** Plus ("place") opens with the white translucent veil; every other tab/screen gets the purple one. */
private fun paletteForTone(tone: HudTone): HudVisualPalette = when (tone) {
    HudTone.PLUS_WHITE -> WhiteVeil
    HudTone.YOUTUBE_RED,
    HudTone.MEMORIES_PURPLE,
    HudTone.DEFAULT -> PurpleVeil
}

/**
 * Full-screen Nexus transition shown when a tab or major screen opens (Plus, Memory, Watch,
 * Messages, Settings, Magin AI).
 *
 * Replaces the small circular ink-splash HUD. The whole screen is covered:
 *  1. A colour wash rises from the bottom with a soft, wavy ink edge and fills the screen
 *     (purple, or white + translucent for Plus).
 *  2. A Nexus-style title ("OPENING" kicker, huge bold-italic name, chevrons, subtitle and a thin
 *     loading bar) lifts in.
 *  3. The veil fades away to reveal the new screen.
 * If [isHoldingUntilReady] (YouTube still loading) the veil stays and the bar sweeps until ready
 * (max 12s). Tapping the veil skips it.
 */
@Composable
fun NeonIchigoActionHud(
    event: ActionPulseEvent?,
    reducedMotion: Boolean = false,
    majorDurationSeconds: Int = 5,
    minorDurationSeconds: Int = 5,
    minorDismissable: Boolean = false,
    isHoldingUntilReady: Boolean = false,
    onFinished: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (event == null) return

    val holdReadyState by rememberUpdatedState(isHoldingUntilReady)
    val palette = remember(event.tone) { paletteForTone(event.tone) }
    val wash = remember(event.id) { Animatable(0f) }
    val title = remember(event.id) { Animatable(0f) }
    val bar = remember(event.id) { Animatable(0f) }
    val master = remember(event.id) { Animatable(1f) }
    val seed = remember(event.id) { ((event.id % 1000L).toFloat() / 1000f) * 6.28f }
    var skipRequested by remember(event.id) { androidx.compose.runtime.mutableStateOf(false) }

    LaunchedEffect(event.id, reducedMotion) {
        if (reducedMotion) {
            wash.snapTo(1f); title.snapTo(1f); bar.snapTo(1f)
            delay(520L)
        } else {
            launch { wash.animateTo(1f, tween(420, easing = InkMotion.EaseOut)) }
            launch { delay(150L); title.animateTo(1f, tween(460, easing = InkMotion.EaseOut)) }
            launch { delay(180L); bar.animateTo(1f, tween(620, easing = InkMotion.EaseInOut)) }
            var waitedIntro = 0L
            while (waitedIntro < 820L && !skipRequested) { delay(20L); waitedIntro += 20L }
        }
        var waited = 0L
        if (holdReadyState && !skipRequested) {
            val sweep = launch {
                while (true) {
                    bar.snapTo(0f)
                    bar.animateTo(1f, tween(900, easing = InkMotion.EaseInOut))
                }
            }
            while (holdReadyState && !skipRequested && waited < 12_000L) {
                delay(100L)
                waited += 100L
            }
            sweep.cancel()
        }
        master.animateTo(0f, tween(if (reducedMotion) 200 else 380, easing = InkMotion.EaseIn))
        onFinished(event.id)
    }

    val fade = master.value.coerceIn(0f, 1f)
    val w = wash.value
    val tp = title.value
    val (kicker, headline) = remember(event.titleAbove) { splitHudTitle(event.titleAbove) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = fade }
            // The veil covers the whole screen, so it owns touches while visible; a tap skips it.
            .pointerInput(event.id) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.changes.any { it.pressed }) skipRequested = true
                        e.changes.forEach { it.consume() }
                    }
                }
            }
            .testTag("neon_ichigo_action_hud")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            // Rising ink edge: wavy while moving, flat (and off-screen) once the screen is covered.
            val amp = 26.dp.toPx() * (1f - w).coerceIn(0f, 1f) + 2.dp.toPx()
            val edgeY = height * (1f - w) - amp * 1.2f * w
            val veilPath = Path().apply {
                moveTo(0f, height)
                lineTo(0f, edgeY)
                val steps = 36
                for (k in 0..steps) {
                    val x = width * k / steps
                    val u = k.toFloat() / steps * 2f * PI.toFloat()
                    val y = edgeY + amp * (sin(u * 1.5f + seed) * 0.65f + sin(u * 3.2f + seed * 1.7f) * 0.35f)
                    lineTo(x, y)
                }
                lineTo(width, height)
                close()
            }
            drawPath(
                path = veilPath,
                brush = Brush.verticalGradient(palette.veil),
                alpha = palette.veilAlpha
            )
            // Soft pink bloom behind the title + a low glow, like the Nexus poster lighting.
            if (w > 0.05f) {
                drawRect(
                    brush = Brush.radialGradient(
                        listOf(palette.glow.copy(alpha = 0.34f * w), Color.Transparent),
                        center = Offset(width * 0.5f, height * 0.46f),
                        radius = width * 0.95f
                    )
                )
                // Diagonal speed lines.
                val step = 38.dp.toPx()
                var x = -height
                val lineColor = palette.titleColor.copy(alpha = 0.05f * w)
                while (x < width) {
                    drawLine(lineColor, Offset(x, height), Offset(x + height * 0.55f, 0f), strokeWidth = 1.2f)
                    x += step
                }
            }
            // Bright leading edge of the wash while it rises.
            if (w in 0.02f..0.98f) {
                drawLine(
                    color = palette.glow.copy(alpha = 0.85f * (1f - w)),
                    start = Offset(0f, edgeY),
                    end = Offset(width, edgeY),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .graphicsLayer {
                    alpha = tp
                    translationY = (1f - tp) * 22.dp.toPx() - (1f - fade) * 18.dp.toPx()
                }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NexusChevrons(count = 3, color = palette.chevronColor, pointRight = false)
                Spacer(Modifier.size(10.dp))
                Text(
                    text = kicker,
                    color = palette.accent,
                    fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 3.sp
                )
                Spacer(Modifier.size(10.dp))
                NexusChevrons(count = 3, color = palette.chevronColor)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = headline,
                color = palette.titleColor,
                fontFamily = com.example.ui.theme.ChakraPetchFontFamily,
                fontWeight = FontWeight.Bold,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                fontSize = 46.sp,
                lineHeight = 48.sp,
                letterSpacing = (-0.5).sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.drawWithContent {
                    clipRect(right = size.width * (0.15f + 0.85f * tp)) { this@drawWithContent.drawContent() }
                }
            )
            if (event.messageBelow.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = event.messageBelow,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.subtitleColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 300.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            // Thin Nexus loading bar with a bright sweeping head.
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(3.dp)
                    .background(palette.titleColor.copy(alpha = 0.16f))
                    .drawWithContent {
                        val p = bar.value
                        drawRect(
                            brush = Brush.horizontalGradient(listOf(palette.accent.copy(alpha = 0.2f), palette.accent)),
                            size = androidx.compose.ui.geometry.Size(size.width * p, size.height)
                        )
                        drawRect(
                            color = palette.titleColor,
                            topLeft = Offset((size.width * p - 10.dp.toPx()).coerceAtLeast(0f), 0f),
                            size = androidx.compose.ui.geometry.Size(10.dp.toPx(), size.height)
                        )
                    }
            )
        }
    }
}

/** "Opening Memory" → ("OPENING", "MEMORY"); anything else → ("NOW LOADING", TITLE). */
private fun splitHudTitle(raw: String): Pair<String, String> {
    val t = raw.trim()
    val idx = t.indexOf(' ')
    val first = if (idx > 0) t.substring(0, idx) else ""
    return if (first.equals("Opening", ignoreCase = true) || first.equals("Loading", ignoreCase = true)) {
        first.uppercase() to t.substring(idx + 1).trim().uppercase()
    } else {
        "NOW LOADING" to t.uppercase()
    }
}
