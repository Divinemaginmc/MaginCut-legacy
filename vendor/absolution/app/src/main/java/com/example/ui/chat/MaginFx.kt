package com.example.ui.chat

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================ small UI pieces

/** Neon cyan "AI" badge for MAGIN-X. */
@Composable
fun MaginAiBadge(modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "ai_badge")
    val glow by tr.animateFloat(0.45f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "ai_badge_glow")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .drawBehind {
                drawRoundRect(
                    Brush.radialGradient(listOf(ChatNeon.Cyan.copy(alpha = 0.55f * glow), Color.Transparent), radius = size.maxDimension),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height),
                    topLeft = Offset(-6f, -6f),
                    size = Size(size.width + 12f, size.height + 12f)
                )
            }
            .clip(RoundedCornerShape(50))
            .background(Brush.linearGradient(listOf(ChatNeon.Cyan, Color(0xFF7CF9FF))))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text("AI", color = ChatNeon.Obsidian, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
    }
}

/** Little pixel MAGIN-X crest avatar (rotating neon ring). */
@Composable
fun MaginAvatar(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "magin_avatar")
    val angle by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "magin_avatar_angle")
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = angle }
                .clip(CircleShape)
                .background(Brush.sweepGradient(listOf(ChatNeon.Cyan, ChatNeon.Violet, ChatNeon.Pink, ChatNeon.Cyan)))
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(2.dp)
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF0E2A3A), ChatNeon.Obsidian)))
        ) {
            Text("X", color = ChatNeon.Cyan, fontWeight = FontWeight.Black, fontSize = (size.value * 0.42f).sp)
        }
    }
}

/** Glowing "MAGIN-X THINKING…" pulse. */
@Composable
fun MaginThinkingPulse(label: String = "MAGIN-X THINKING...", modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "magin_thinking")
    val pulse by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "magin_thinking_pulse")
    val glow = 0.5f + 0.5f * sin(pulse * 2f * PI.toFloat())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .drawBehind {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(ChatNeon.Cyan.copy(alpha = 0.10f + 0.18f * glow), ChatNeon.Violet.copy(alpha = 0.10f + 0.14f * glow))),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())
                )
                // scanning bar
                val x = size.width * pulse
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, ChatNeon.Cyan.copy(alpha = 0.55f), Color.Transparent), startX = x - 40.dp.toPx(), endX = x + 40.dp.toPx()),
                    topLeft = Offset(x - 40.dp.toPx(), size.height - 2.dp.toPx()),
                    size = Size(80.dp.toPx(), 2.dp.toPx())
                )
            }
            .border(BorderStroke(1.dp, ChatNeon.Cyan.copy(alpha = 0.35f + 0.5f * glow)), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Box(
            Modifier
                .size(9.dp)
                .graphicsLayer { scaleX = 0.8f + 0.5f * glow; scaleY = 0.8f + 0.5f * glow }
                .clip(CircleShape)
                .background(ChatNeon.Cyan)
        )
        Spacer(Modifier.width(9.dp))
        Text(label, color = ChatNeon.Cyan.copy(alpha = 0.7f + 0.3f * glow), fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
    }
}

/** Temporary verdict stamp shown on a bubble ("🔥 THAT'S HOT", "😎 CERTIFIED COOL"…). */
@Composable
fun RefereeBadgeChip(badge: RefereeBadge, modifier: Modifier = Modifier) {
    val scale = remember(badge.text) { Animatable(2.2f) }
    val alpha = remember(badge.text) { Animatable(0f) }
    LaunchedEffect(badge.text) {
        launch { alpha.animateTo(1f, tween(160)) }
        scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium))
    }
    val remaining = badge.expiresAt - System.currentTimeMillis()
    val fade = if (remaining < 12_000L) (remaining / 12_000f).coerceIn(0.2f, 1f) else 1f
    val colors = when (badge.event) {
        RefereeEvent.ROAST_WIN -> listOf(Color(0xFFFF3D00), Color(0xFFFFB300))
        RefereeEvent.COOL_VIBE -> listOf(ChatNeon.Cyan, ChatNeon.Violet)
        RefereeEvent.CAP_DETECTED -> listOf(Color(0xFF3A6BFF), Color(0xFFFF3D6E))
        RefereeEvent.HYPE_LAUGH -> listOf(Color(0xFFFFC928), Color(0xFFFF6A1A))
        RefereeEvent.RESPECT -> listOf(Color(0xFFD8D8CF), Color(0xFFE23A2E))
        RefereeEvent.EMOTIONAL_SUPPORT -> listOf(Color(0xFF5AD8FF), Color(0xFF2E8FD6))
        else -> listOf(ChatNeon.Pink, ChatNeon.Violet)
    }
    val tr = rememberInfiniteTransition(label = "badge_glow")
    val glow by tr.animateFloat(0.4f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "badge_glow_v")
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value * fade
                rotationZ = -4f
            }
            .drawBehind {
                drawRoundRect(
                    Brush.radialGradient(listOf(colors[0].copy(alpha = 0.6f * glow), Color.Transparent), radius = size.maxDimension * 0.8f),
                    topLeft = Offset(-10f, -10f),
                    size = Size(size.width + 20f, size.height + 20f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height)
                )
            }
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(badge.text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp, maxLines = 1)
    }
}

/** Translucent "MAGIN-X Arrow Note" pinned under the target message (correction / fact / comeback). */
@Composable
fun ArrowNoteCard(note: ArrowNote, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .widthIn(max = 290.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ChatNeon.SculkDeep.copy(alpha = 0.72f))
            .border(1.dp, ChatNeon.SculkGlow.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text("🏹", fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Column {
            Text("MAGIN-X ARROW NOTE", color = ChatNeon.SculkGlow, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
            Text(note.text, color = ChatNeon.White.copy(alpha = 0.92f), fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** Purple Dragon-Breath divider marking a topic shift. */
@Composable
fun TopicShiftDivider(modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "topic_divider")
    val shimmer by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "topic_shimmer")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .drawBehind {
                val y = size.height / 2
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFB04DFF), Color(0xFFE45CFF), Color(0xFFB04DFF), Color.Transparent)),
                    topLeft = Offset(0f, y - 1.5.dp.toPx()),
                    size = Size(size.width, 3.dp.toPx())
                )
                val x = size.width * shimmer
                drawCircle(Color(0xFFFFB8FF).copy(alpha = 0.8f), radius = 3.dp.toPx(), center = Offset(x, y), blendMode = BlendMode.Plus)
            }
    ) {
        Text(
            "  ✦ NEW TOPIC ✦  ",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Brush.linearGradient(listOf(Color(0xFF6A1FB0), Color(0xFFB04DFF))))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** Mood pill: 😎 Chill / 🔥 Hyped / 🧢 Sus / 💀 Menace — morphs when the vibe changes. */
@Composable
fun MoodPill(mood: ChatMood?, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = mood,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.4f) + fadeIn(tween(160))) togetherWith
                (scaleOut(tween(140), targetScale = 1.6f) + fadeOut(tween(140)))
        },
        label = "mood_pill",
        modifier = modifier
    ) { m ->
        val (bg, label) = when (m) {
            ChatMood.CHILL -> listOf(ChatNeon.Cyan, ChatNeon.Violet) to "😎 Chill"
            ChatMood.HYPED -> listOf(Color(0xFFFF3D00), Color(0xFFFFB300)) to "🔥 Hyped"
            ChatMood.SUS -> listOf(Color(0xFF3A6BFF), Color(0xFF9B5CFF)) to "🧢 Sus"
            ChatMood.MENACE -> listOf(Color(0xFF3B0A2A), Color(0xFFFF2E9A)) to "💀 Menace"
            null -> listOf(Color(0xFF6E7FA3), Color(0xFF8E8CC9)) to "✦ Vibe: scanning"
        }
        Text(
            label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Brush.linearGradient(bg))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/** "👁️ AI Referee: ON/OFF" pill. */
@Composable
fun RefereePill(enabled: Boolean, elected: Boolean, thinking: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "ref_pill")
    val blink by tr.animateFloat(0.3f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "ref_blink")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) Color(0xFF0098C9).copy(alpha = 0.16f) else Color(0x667A88A6))
            .border(1.dp, if (enabled) ChatNeon.Cyan.copy(alpha = 0.7f) else Color(0x997A88A6), RoundedCornerShape(50))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text("👁️", fontSize = 11.sp)
        Spacer(Modifier.width(4.dp))
        Text(
            "AI Referee: ${if (enabled) "ON" else "OFF"}",
            color = if (enabled) Color(0xFF0098C9) else Color(0xFF3E4C6B),
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (enabled && (thinking || elected)) {
            Spacer(Modifier.width(5.dp))
            Box(
                Modifier
                    .size(6.dp)
                    .graphicsLayer { alpha = if (thinking) blink else 0.9f }
                    .clip(CircleShape)
                    .background(if (thinking) ChatNeon.XpGreen else ChatNeon.Cyan)
            )
        }
    }
}

/** MAGIN-X one-liner banner (hype, roast, joke or pep talk). */
@Composable
fun RefereeBannerCard(banner: RefereeBanner, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val accent = when (banner.event) {
        RefereeEvent.ARGUMENT -> ChatNeon.SculkGlow
        RefereeEvent.CAP_DETECTED -> Color(0xFF6B8CFF)
        RefereeEvent.HYPE_LAUGH -> Color(0xFFFFC928)
        RefereeEvent.EMOTIONAL_SUPPORT -> Color(0xFF5AD8FF)
        else -> ChatNeon.Cyan
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(ChatNeon.PlumDeep.copy(alpha = 0.94f), Color(0xFF0B1E2A).copy(alpha = 0.94f))))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        MaginAvatar(size = 26.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MAGIN-X", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Spacer(Modifier.width(5.dp))
                MaginAiBadge()
            }
            Text(banner.text, color = ChatNeon.White, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

/** The shared "MAGIN EXCLUSIVE" glowing badge on images MAGIN-X brings. */
@Composable
fun MaginExclusiveBadge(modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "exclusive")
    val glow by tr.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "exclusive_glow")
    Text(
        "✦ MAGIN EXCLUSIVE",
        color = Color.White,
        fontSize = 10.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 1.5.sp,
        modifier = modifier
            .drawBehind {
                drawRoundRect(
                    Brush.radialGradient(listOf(ChatNeon.Cyan.copy(alpha = 0.7f * glow), Color.Transparent), radius = size.maxDimension * 0.8f),
                    topLeft = Offset(-12f, -12f),
                    size = Size(size.width + 24f, size.height + 24f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height)
                )
            }
            .clip(RoundedCornerShape(50))
            .background(Brush.linearGradient(listOf(ChatNeon.Pink, ChatNeon.Violet, ChatNeon.Cyan)))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** Small row of temporary vibe emoji (e.g. 😎) next to a sender name. */
@Composable
fun VibeTagText(tag: VibeTag?, modifier: Modifier = Modifier) {
    if (tag == null) return
    val bob = rememberInfiniteTransition(label = "vibe_tag").animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "vibe_bob")
    Text(
        tag.emoji,
        fontSize = 12.sp,
        modifier = modifier.graphicsLayer { translationY = -2.dp.toPx() * bob.value }
    )
}

/** Horizontal arrangement helper used by the referee bar. */
internal val RefereeBarArrangement = Arrangement.spacedBy(8.dp)
