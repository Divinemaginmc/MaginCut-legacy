package com.example.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.AbsoluteMagin
import com.example.engine.anim.AnimTier
import com.example.engine.anim.AnimationEngine
import com.example.engine.studio.EditableText
import com.example.engine.studio.StudioEngine
import com.example.engine.studio.absEditable
import com.example.engine.text.AbsFonts
import com.example.engine.text.AbsText
import com.example.engine.text.TextTiming
import com.example.engine.theme.ThemeEngine
import com.example.engine.ui.NotchCutShape
import com.example.model.AppSettings
import com.example.ui.components.ProfileAvatar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val CURATED_ADVICE_POOL = listOf(
    "Absolution delivers raw speed, zero-distraction workflow, and frictionless memory recall.",
    "Save what matters in a single tap—Local AI indexes your notes, photos, and YouTube clips instantly.",
    "Every tap is intentional. No paywalls, no bloat—just pure utility designed to get things done.",
    "Turn today's fleeting thoughts into tomorrow's organized insights with offline recall self-reminders.",
    "True focus means absolute execution. Keep your studio clean and your ideas instantly searchable."
)

/**
 * The launch intro, cut like an edit: a video-editor shell (timecode, tracks, sweeping playhead)
 * plays "the project" in its viewer — emblem impact with flash + light sweep, the ABSOLUTION title
 * (Text engine), the greeting and the typed advice line — then a final cut zooms the viewer to full
 * screen and fades into the app. ~7 s at normal length; the Director's Welcome settings change the
 * effects, length and whether the editor shell is shown.
 *
 * Timing is a single clock `t` (timeline ms) advanced by one LaunchedEffect frame loop, so a tap
 * can never cancel or restart the sequence (first tap = 4× fast-forward, tap after the advice is
 * typed = cut to the end). Everything else is derived from `t`.
 */
@Composable
fun NeonInkWelcomeOverlay(
    displayName: String,
    avatarUri: String?,
    settings: AppSettings,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val adviceText = remember { CURATED_ADVICE_POOL.random() }
    val p by ThemeEngine.palette.collectAsState()
    val pack by StudioEngine.pack.collectAsState()
    val tier by AnimationEngine.tier.collectAsState()
    val cfg = pack.welcome
    val calm = settings.reducedMotion || tier == AnimTier.BATTERY

    // Timeline (ms). Beats scale with the configured length; typing speed does not.
    val L = cfg.length.scale
    val emblemAt = 250f * L
    val impactAt = emblemAt + 520f
    val titleAt = impactAt + 260f * L
    val greetAt = titleAt + 900f * L
    val typeAt = greetAt + 450f * L
    val typeEnd = typeAt + adviceText.length * 26f
    val cutAt = typeEnd + 1100f * L
    val endAt = cutAt + 620f

    var t by remember { mutableFloatStateOf(0f) }
    var fastForward by remember { mutableStateOf(false) }
    var dismissRequested by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    val alphaAnim = remember { Animatable(1f) }
    val currentOnComplete by rememberUpdatedState(onComplete)
    val speedNow by rememberUpdatedState(pack.motion.speed)

    val typedCount = ((t - typeAt) / 26f).toInt().coerceIn(0, adviceText.length)
    val typingDone = typedCount >= adviceText.length

    LaunchedEffect(adviceText) {
        var last = withFrameMillis { it }
        while (t < endAt && !dismissRequested) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0L, 64L).toFloat()
            last = now
            t = (t + dt * speedNow.coerceIn(0.25f, 3f) * (if (fastForward) 4f else 1f)).coerceAtMost(endAt)
        }
        alphaAnim.animateTo(0f, animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing))
        if (!completed) {
            completed = true
            currentOnComplete()
        }
    }

    fun seg(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    val chromeIn = TextTiming.expoOut(seg(0f, 600f))
    val cut = seg(cutAt, endAt)
    val cutE = cut * cut * (3f - 2f * cut)
    val showChrome = cfg.editorIntro
    val chromeAlpha = if (showChrome) chromeIn * (1f - cutE) else 0f
    // Impact: flash + tiny camera shake right as the emblem lands.
    val sinceImpact = t - impactAt
    val flash = if (calm || sinceImpact < 0f) 0f else (1f - sinceImpact / 260f).coerceIn(0f, 1f).let { it * it } * 0.55f
    val shake = if (calm || sinceImpact < 0f || sinceImpact > 300f) 0f else sin(sinceImpact / 14f) * (1f - sinceImpact / 300f) * 5f

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = alphaAnim.value }
            .background(p.bg)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                if (!typingDone) fastForward = true else dismissRequested = true
            }
            .testTag("neon_ink_welcome_overlay"),
    ) {
        // ── Ambient: drifting colour glows + scanlines ────────────────────────────────────────────
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val drift = if (calm) 0f else sin(t / 1800f) * 0.05f
            drawCircle(Brush.radialGradient(listOf(p.primary.copy(alpha = 0.32f), Color.Transparent), Offset(w * (0.18f + drift), h * 0.24f), w * 0.85f))
            drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.18f), Color.Transparent), Offset(w * (0.86f - drift), h * 0.8f), w * 0.75f))
            var y = 0f
            while (y < h) { drawRect(Color.Black.copy(alpha = 0.10f), Offset(0f, y), Size(w, 1.5f)); y += 5f }
        }

        Box(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        ) {
            // ── Editor shell: top bar ─────────────────────────────────────────────────────────────
            if (showChrome) EditorTopBar(t, chromeIn, chromeAlpha, p.primary, p.accent, Modifier.align(Alignment.TopCenter))

            // ── Viewer: the "project" being played ────────────────────────────────────────────────
            val viewerScale = (if (showChrome) 0.94f + 0.06f * cutE else 1f) * (1f + 0.04f * cutE)
            Box(
                Modifier.fillMaxSize()
                    .padding(top = if (showChrome) 64.dp else 0.dp, bottom = if (showChrome) 150.dp else 0.dp)
                    .graphicsLayer { scaleX = viewerScale; scaleY = viewerScale; translationX = shake * density; translationY = -shake * 0.6f * density },
                contentAlignment = Alignment.Center,
            ) {
                if (showChrome) {
                    // Viewer frame with safe-area corners, fading out on the final cut.
                    Canvas(Modifier.fillMaxSize().padding(horizontal = 12.dp).graphicsLayer { alpha = chromeAlpha }) {
                        drawRoundRect(Color.White.copy(alpha = 0.18f), style = Stroke(1.dp.toPx()), cornerRadius = CornerRadius(6.dp.toPx()))
                        val c = 18.dp.toPx(); val i = 10.dp.toPx(); val sw = 2.dp.toPx()
                        listOf(Offset(i, i) to Offset(1f, 1f), Offset(size.width - i, i) to Offset(-1f, 1f), Offset(i, size.height - i) to Offset(1f, -1f), Offset(size.width - i, size.height - i) to Offset(-1f, -1f))
                            .forEach { (o, d) -> drawLine(p.primary, o, o + Offset(c * d.x, 0f), sw); drawLine(p.primary, o, o + Offset(0f, c * d.y), sw) }
                    }
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.widthIn(max = 440.dp).padding(horizontal = 28.dp),
                ) {
                    // Emblem: punch-in from big + blurred to crisp, overshoot settle, then a light sweep.
                    val e = seg(emblemAt, impactAt)
                    val eScale = if (calm) 1f else 1f + 0.9f * (1f - TextTiming.expoOut(e)) + 0.06f * sin(PI.toFloat() * seg(impactAt, impactAt + 260f))
                    val sweep = seg(impactAt + 120f, impactAt + 900f)
                    val idleBob = if (calm) 0f else sin(t / 700f) * 3f
                    Image(
                        painter = painterResource(R.drawable.abs_logo_emblem),
                        contentDescription = "Absolution",
                        modifier = Modifier
                            .size(150.dp, 140.dp)
                            .absEditable("welcome.emblem", "Welcome emblem")
                            .graphicsLayer {
                                alpha = e.coerceAtLeast(0.001f); scaleX = eScale; scaleY = eScale; translationY = idleBob * density
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .then(if (!calm && e < 1f) Modifier.blur((16f * (1f - e)).dp) else Modifier)
                            .drawWithContent {
                                drawContent()
                                if (sweep in 0.001f..0.999f) {
                                    val x = -size.width + sweep * size.width * 3f
                                    drawRect(
                                        Brush.linearGradient(
                                            listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent),
                                            start = Offset(x - size.width * 0.35f, 0f), end = Offset(x + size.width * 0.35f, size.height),
                                        ),
                                        blendMode = BlendMode.SrcAtop,
                                    )
                                }
                            },
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.height(54.dp), contentAlignment = Alignment.Center) {
                        if (t >= titleAt) {
                            EditableText(
                                id = "welcome.title", label = "Welcome title", text = "ABSOLUTION",
                                style = TextStyle(fontFamily = AbsFonts.Hero, fontSize = 40.sp, color = Color.White, letterSpacing = 1.sp),
                                intro = if (calm) com.example.engine.text.TextEffect.NONE else cfg.titleIntro,
                                loop = if (calm) com.example.engine.text.TextEffect.NONE else cfg.titleLoop,
                            )
                        }
                    }
                    Text(
                        AbsoluteMagin.version.full().uppercase(),
                        style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 2.sp, color = p.accent),
                        modifier = Modifier.graphicsLayer { alpha = seg(titleAt + 300f, titleAt + 700f) },
                    )
                    Spacer(Modifier.height(22.dp))

                    // Greeting row: avatar ring + "WELCOME BACK / name".
                    val g = TextTiming.expoOut(seg(greetAt, greetAt + 520f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.absEditable("welcome.greet", "Welcome greeting")
                            .graphicsLayer { alpha = g; translationY = (1f - g) * 28f * density },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawArc(
                                    Brush.sweepGradient(listOf(p.primary, p.accent, p.accent2, p.primary)),
                                    startAngle = -90f + (if (calm) 0f else t / 6f), sweepAngle = 360f * g, useCenter = false,
                                    style = Stroke(2.4.dp.toPx()),
                                )
                            }
                            ProfileAvatar(
                                avatarUri = avatarUri, displayName = displayName, size = 44.dp, borderWidth = 0.dp,
                                borderColor = Color.Transparent, showBrandLogoFallback = false, contentDescription = "User profile picture",
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("WELCOME BACK", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 2.sp, color = p.primary))
                            if (t >= greetAt) {
                                AbsText(
                                    displayName.ifBlank { "Creator" },
                                    TextStyle(fontFamily = AbsFonts.Block, fontSize = 22.sp, color = Color.White),
                                    intro = if (calm) com.example.engine.text.TextEffect.NONE else cfg.greetFx,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))

                    // Advice card — typed line, cut-corner panel.
                    val a = TextTiming.expoOut(seg(typeAt - 250f, typeAt + 250f))
                    Column(
                        Modifier.fillMaxWidth()
                            .absEditable("welcome.advice", "Welcome advice card")
                            .graphicsLayer { alpha = a; scaleX = 0.96f + 0.04f * a; scaleY = 0.96f + 0.04f * a }
                            .background(Color(0xE60B0B12), NotchCutShape(12.dp))
                            .border(1.dp, Brush.linearGradient(listOf(p.primary, p.accent.copy(alpha = 0.6f))), NotchCutShape(12.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(6.dp).background(p.primary, CircleShape))
                            Spacer(Modifier.width(8.dp))
                            Text("ABSOLUTION · MEMORY VAULT", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.5.sp, color = p.primary))
                        }
                        Text(
                            text = adviceText.take(typedCount) + if (!typingDone && t >= typeAt) "▌" else "",
                            style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 15.sp, lineHeight = 22.sp, color = Color(0xFFF4F7FC)),
                        )
                        if (!typingDone) {
                            Text(
                                if (fastForward) "▶▶ 4×" else "Tap anywhere to speed up",
                                style = TextStyle(fontFamily = AbsFonts.Hud, fontSize = 10.sp, color = Color.White.copy(alpha = 0.45f)),
                                modifier = Modifier.align(Alignment.End),
                            )
                        }
                    }
                }
            }

            // ── Editor shell: timeline ────────────────────────────────────────────────────────────
            if (showChrome) {
                EditorTimeline(
                    t = t, endAt = endAt,
                    clips = listOf(
                        Clip(0, emblemAt, titleAt, "EMBLEM"),
                        Clip(0, titleAt, cutAt, "TITLE"),
                        Clip(1, greetAt, typeAt, "GREET"),
                        Clip(1, typeAt, typeEnd, "TYPE"),
                        Clip(2, impactAt - 60f, impactAt + 400f, "FLASH"),
                        Clip(2, cutAt, endAt, "CUT"),
                    ),
                    primary = p.primary, accent = p.accent, accent2 = p.accent2,
                    enter = chromeIn, alpha = chromeAlpha,
                    modifier = Modifier.align(Alignment.BottomCenter).absEditable("welcome.timeline", "Welcome timeline"),
                )
            } else {
                Text(
                    "made by absolution",
                    style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 2.5.sp, color = Color.White.copy(alpha = 0.28f)),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                )
            }
        }

        if (flash > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = flash }.background(Color.White))
    }
}

private data class Clip(val track: Int, val start: Float, val end: Float, val name: String)

private fun timecode(ms: Float): String {
    val total = ms.toInt().coerceAtLeast(0)
    val s = total / 1000; val f = (total % 1000) * 30 / 1000
    return "00:00:%02d:%02d".format(s, f)
}

@Composable
private fun EditorTopBar(t: Float, enter: Float, alpha: Float, primary: Color, accent: Color, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
            .graphicsLayer { this.alpha = alpha; translationY = -(1f - enter) * 40f * density }
            .background(Color(0xCC0A0A10), NotchCutShape(8.dp)).border(1.dp, Color.White.copy(alpha = 0.12f), NotchCutShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { this.alpha = if ((t / 450f).toInt() % 2 == 0) 1f else 0.3f }.background(Color(0xFFFF3B3B), CircleShape))
        Spacer(Modifier.width(8.dp))
        Text("ABSOLUTION.PROJ", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.5.sp, color = Color.White))
        Spacer(Modifier.weight(1f))
        Text("4K · 120", style = TextStyle(fontFamily = AbsFonts.Hud, fontSize = 10.sp, color = accent), modifier = Modifier.padding(end = 10.dp))
        Text(
            timecode(t),
            style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.Black),
            modifier = Modifier.background(primary, NotchCutShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun EditorTimeline(
    t: Float, endAt: Float, clips: List<Clip>,
    primary: Color, accent: Color, accent2: Color,
    enter: Float, alpha: Float, modifier: Modifier,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 8.sp, color = Color.Black)
    val trackStyle = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 8.sp, color = Color.White.copy(alpha = 0.55f))
    Canvas(
        modifier.fillMaxWidth().height(138.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .graphicsLayer { this.alpha = alpha; translationY = (1f - enter) * 60f * density },
    ) {
        val w = size.width; val h = size.height
        drawRoundRect(Color(0xCC0A0A10), cornerRadius = CornerRadius(8.dp.toPx()))
        drawRoundRect(Color.White.copy(alpha = 0.12f), cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1f))
        val left = 44.dp.toPx(); val right = w - 8.dp.toPx(); val span = right - left
        val rulerH = 16.dp.toPx(); val trackH = (h - rulerH - 8.dp.toPx()) / 4f
        fun xOf(ms: Float) = left + span * (ms / endAt).coerceIn(0f, 1f)
        // Ruler ticks every 250 ms, labels every second.
        var ms = 0f
        while (ms <= endAt) {
            val x = xOf(ms); val major = (ms.toInt() % 1000) == 0
            drawLine(Color.White.copy(alpha = if (major) 0.5f else 0.2f), Offset(x, rulerH - (if (major) 8f else 4f) * density), Offset(x, rulerH), 1f)
            if (major) label(measurer, "${(ms / 1000).toInt()}s", Offset(x + 2f, 1f), trackStyle)
            ms += 250f
        }
        val names = listOf("V1", "V2", "FX", "A1")
        val colors = listOf(primary, accent, accent2)
        for (i in 0 until 4) {
            val top = rulerH + 4.dp.toPx() + i * trackH
            label(measurer, names[i], Offset(8.dp.toPx(), top + trackH / 2f - 5.dp.toPx()), trackStyle)
            drawLine(Color.White.copy(alpha = 0.06f), Offset(left, top + trackH), Offset(right, top + trackH), 1f)
        }
        // Clips light up as the playhead reaches them (dim ahead of it, like an editor in playback).
        clips.forEach { c ->
            val top = rulerH + 4.dp.toPx() + c.track * trackH + 2f
            val x0 = xOf(c.start); val x1 = xOf(c.end).coerceAtLeast(x0 + 6f)
            val lit = t >= c.start
            val col = colors[c.track % colors.size]
            drawRoundRect(col.copy(alpha = if (lit) 0.95f else 0.28f), Offset(x0, top), Size(x1 - x0, trackH - 4f), CornerRadius(3.dp.toPx()))
            if (x1 - x0 > 30.dp.toPx()) label(measurer, c.name, Offset(x0 + 4f, top + 2f), labelStyle)
        }
        // Audio waveform on A1 (deterministic), brighter behind the playhead.
        val aTop = rulerH + 4.dp.toPx() + 3 * trackH; val mid = aTop + trackH / 2f
        var x = left
        while (x < right) {
            val k = (x - left) / span
            val amp = (abs(sin(k * 53f)) * 0.6f + abs(sin(k * 17f + 1.3f)) * 0.4f) * (trackH * 0.42f)
            drawLine(accent.copy(alpha = if (x < xOf(t)) 0.85f else 0.25f), Offset(x, mid - amp), Offset(x, mid + amp), 1.6f)
            x += 3f
        }
        // Playhead.
        val ph = xOf(t)
        drawLine(Color.White, Offset(ph, 0f), Offset(ph, h), 2f)
        drawCircle(primary, 5.dp.toPx(), Offset(ph, 5.dp.toPx()))
    }
}

private fun DrawScope.label(measurer: androidx.compose.ui.text.TextMeasurer, text: String, at: Offset, style: TextStyle) {
    val maxW = (size.width - at.x).toInt()
    if (maxW <= 0) return
    drawText(measurer, text, at, style)
}
