package com.example.ui.chat

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** Dark cyberpunk glass palette shared by Messages, New Chat, Chat Room and Discover Users. */
object ChatNeon {
    val Obsidian = Color(0xFF0A0510)
    val Plum = Color(0xFF1A0A22)
    val PlumDeep = Color(0xFF12061A)
    val Glass = Color(0x14FFFFFF)
    val GlassStrong = Color(0x22FFFFFF)
    val GlassBorder = Color(0x26FFFFFF)
    val Pink = Color(0xFFFF2E9A)
    val PinkSoft = Color(0xFFFF7AC1)
    val Cyan = Color(0xFF22E5FF)
    val Violet = Color(0xFF9B5CFF)
    val White = Color(0xFFFFFFFF)
    val TextMid = Color(0xFFD9CBE6)
    val TextLow = Color(0xFF9C8BAD)
    val XpGreen = Color(0xFF7DFF3A)
    val Danger = Color(0xFFFF4D6D)

    // Block-texture colours (pixel bubble textures)
    val SculkDeep = Color(0xFF07161C)
    val Sculk = Color(0xFF0D2F38)
    val SculkGlow = Color(0xFF2EF2E2)
    val ObsidianBlock = Color(0xFF140C1F)
    val ObsidianFleck = Color(0xFF3B2160)

    val background: Brush
        get() = Brush.verticalGradient(listOf(Color(0xFF1C0A26), PlumDeep, Obsidian))
}

/** Rectangle with stepped "pixel" corners (retro block look). */
class PixelCornerShape(private val step: Dp = 4.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val s = with(density) { step.toPx() }.coerceAtMost(minOf(size.width, size.height) / 4f)
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(s, 0f); lineTo(w - s, 0f); lineTo(w - s, s); lineTo(w, s)
            lineTo(w, h - s); lineTo(w - s, h - s); lineTo(w - s, h); lineTo(s, h)
            lineTo(s, h - s); lineTo(0f, h - s); lineTo(0f, s); lineTo(s, s); close()
        }
        return Outline.Generic(p)
    }
}

/** Frosted dark glass panel. */
fun Modifier.neonGlass(shape: Shape, border: Color = ChatNeon.GlassBorder, fill: Color = ChatNeon.Glass): Modifier =
    this.clip(shape).background(fill).border(BorderStroke(1.dp, border), shape)

private val avatarColors = listOf(
    Color(0xFFFF2E9A), Color(0xFF22E5FF), Color(0xFF9B5CFF), Color(0xFFFFB020),
    Color(0xFF2EF2A0), Color(0xFFFF5D5D), Color(0xFF5D8BFF)
)

fun neonColorFor(key: String): Color = avatarColors[abs(key.hashCode()) % avatarColors.size]

/**
 * Initials avatar with a gradient ring; when [online] the ring glows and breathes (Discord-style
 * status ring) and an XP-green dot sits on the edge.
 */
@Composable
fun NeonAvatar(
    name: String,
    size: Dp,
    online: Boolean,
    isRoom: Boolean = false,
    modifier: Modifier = Modifier
) {
    val base = neonColorFor(name)
    val transition = rememberInfiniteTransition(label = "avatar_ring")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ring_pulse"
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing)),
        label = "ring_spin"
    )
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = size.toPx() * 0.07f
            val r = this.size.minDimension / 2f - stroke
            if (online) {
                // soft outer glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(ChatNeon.XpGreen.copy(alpha = 0.40f * pulse), Color.Transparent),
                        center = center,
                        radius = this.size.minDimension / 2f
                    ),
                    radius = this.size.minDimension / 2f
                )
            }
            rotateIfNeeded(if (online) spin else 0f) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        if (online) listOf(ChatNeon.XpGreen, ChatNeon.Cyan, ChatNeon.Pink, ChatNeon.XpGreen)
                        else listOf(ChatNeon.Pink.copy(alpha = 0.7f), ChatNeon.Violet.copy(alpha = 0.7f), ChatNeon.Cyan.copy(alpha = 0.7f), ChatNeon.Pink.copy(alpha = 0.7f))
                    ),
                    radius = r,
                    style = Stroke(width = stroke)
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.80f)
                .clip(if (isRoom) RoundedCornerShape(size * 0.24f) else CircleShape)
                .background(Brush.linearGradient(listOf(base.copy(alpha = 0.95f), base.copy(alpha = 0.55f), ChatNeon.Plum)))
        ) {
            Text(
                text = if (isRoom) "#" else initialsOf(name),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.34f).sp
            )
        }
        if (online) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.26f)
                    .clip(CircleShape)
                    .background(ChatNeon.Obsidian)
                    .padding(size * 0.045f)
                    .clip(CircleShape)
                    .background(ChatNeon.XpGreen)
            )
        }
    }
}

private fun DrawScope.rotateIfNeeded(degrees: Float, block: DrawScope.() -> Unit) {
    if (degrees == 0f) block() else rotate(degrees) { block() }
}

fun initialsOf(name: String): String {
    val parts = name.trim().removePrefix("#").removePrefix("@").split(' ', '_', '.', '-').filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

private val badgeEmoji = mapOf(
    "Shinobi" to "🥷", "Gamer" to "🎮", "Otaku" to "🌸", "Creator" to "🎨",
    "Builder" to "⛏", "Legend" to "👑", "Sculk" to "🌀", "Owner" to "👑", "You" to "✦"
)

fun badgeLabel(badge: String): String = "${badgeEmoji[badge] ?: "✦"} ${badge.uppercase()}"

/** Discord-style role badge next to a username. */
@Composable
fun RoleBadge(badge: String, modifier: Modifier = Modifier) {
    val color = when (badge) {
        "Owner", "Legend" -> Color(0xFFFFC233)
        "Gamer", "Builder" -> ChatNeon.XpGreen
        "Otaku", "Creator" -> ChatNeon.PinkSoft
        "Sculk" -> ChatNeon.SculkGlow
        else -> ChatNeon.Cyan
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.16f))
            .border(BorderStroke(0.8.dp, color.copy(alpha = 0.55f)), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(badgeLabel(badge), color = color, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
    }
}

/**
 * Click-to-reveal user id: masked by default, "Reveal ID" shows the abs_… id with a one-tap copy
 * button (toast via [onCopied]).
 */
@Composable
fun RevealIdRow(
    userId: String?,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
    startRevealed: Boolean = false,
    testTag: String = "reveal_id"
) {
    val clipboard = LocalClipboardManager.current
    var revealed by rememberSaveable(userId) { mutableStateOf(startRevealed) }
    val id = userId?.takeIf { it.isNotBlank() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.testTag(testTag)
    ) {
        Surface(
            onClick = { if (id != null) revealed = !revealed },
            enabled = id != null,
            shape = RoundedCornerShape(50),
            color = ChatNeon.Glass,
            border = BorderStroke(1.dp, (if (revealed) ChatNeon.Cyan else ChatNeon.Pink).copy(alpha = 0.55f))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = if (revealed) ChatNeon.Cyan else ChatNeon.PinkSoft,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when {
                        id == null -> "ID not shared yet"
                        revealed -> id
                        else -> "Reveal ID"
                    },
                    color = if (revealed) ChatNeon.White else ChatNeon.TextMid,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = if (revealed) FontFamily.Monospace else FontFamily.Default
                )
            }
        }
        AnimatedVisibility(
            visible = revealed && id != null,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            Surface(
                onClick = {
                    if (id != null) {
                        clipboard.setText(AnnotatedString(id))
                        onCopied("ID copied: $id")
                    }
                },
                shape = CircleShape,
                color = ChatNeon.Cyan.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, ChatNeon.Cyan.copy(alpha = 0.7f)),
                modifier = Modifier.size(30.dp).testTag("${testTag}_copy")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy ID", tint = ChatNeon.Cyan, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

/** Three bouncing neon dots (animated typing indicator). */
@Composable
fun TypingDots(color: Color = ChatNeon.Cyan, dotSize: Dp = 7.dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "typing_phase"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(dotSize * 0.6f), verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        repeat(3) { i ->
            val local = ((phase - i * 0.18f) % 1f + 1f) % 1f
            val lift = if (local < 0.5f) kotlin.math.sin(local * 2f * Math.PI.toFloat()) else 0f
            Box(
                modifier = Modifier
                    .padding(bottom = dotSize * 0.9f * lift.coerceAtLeast(0f))
                    .size(dotSize)
                    .drawBehind {
                        drawCircle(color.copy(alpha = 0.35f), radius = this.size.minDimension * 0.9f)
                        drawCircle(color.copy(alpha = 0.55f + 0.45f * lift.coerceAtLeast(0f)))
                    }
            )
        }
    }
}

/** Persisted sound / haptics / wallpaper toggles for chat. */
object ChatFxPrefs {
    private const val PREFS = "absolution_chat_fx"
    fun sound(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("sound", true)
    fun setSound(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("sound", on).apply()
    /** Chat haptics: "minimal" (default — a single light tap on hits only) or off. */
    fun haptics(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("mob_haptics", true)
    fun setHaptics(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("mob_haptics", on).apply()
    /** v-2:6: Messages uses the clean white wallpaper by default; off = the app wallpaper shows through. */
    fun whiteWallpaper(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("white_wallpaper", true)
    fun setWhiteWallpaper(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("white_wallpaper", on).apply()
}

/** True when the message is just an image / GIF link (memes) and should render as a picture. */
fun isImageMessage(text: String): Boolean {
    val t = text.trim()
    if (t.contains(' ') || t.contains('\n') || !(t.startsWith("https://") || t.startsWith("http://"))) return false
    val path = t.substringBefore('?').lowercase()
    if (path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") || path.endsWith(".webp") || path.endsWith(".gif")) return true
    if (isVideoLink(t)) return true
    val host = runCatching { android.net.Uri.parse(t).host?.lowercase() }.getOrNull() ?: return false
    return host == "i.redd.it" || host == "i.imgur.com" || host == "i.imgflip.com" || host == "preview.redd.it" ||
        host.endsWith(".klipy.com") || host.endsWith(".giphy.com")
}

/** Direct video file link (mp4 / webm / gifv) — rendered as a poster frame with a ▶ badge. */
fun isVideoLink(text: String): Boolean {
    val t = text.trim()
    if (t.contains(' ') || t.contains('\n') || !(t.startsWith("https://") || t.startsWith("http://"))) return false
    val path = t.substringBefore('?').lowercase()
    return path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".gifv") || path.endsWith(".m4v") || path.endsWith(".mov")
}

/** Inbox preview text for a message body. */
fun previewText(text: String): String = when {
    com.example.social.SocialTokens.isToken(text) -> com.example.social.SocialTokens.preview(text) ?: "✨ Card"
    isVideoLink(text) -> "🎬 Video"
    isImageMessage(text) -> if (text.substringBefore('?').lowercase().endsWith(".gif")) "🎞️ GIF" else "🖼️ Meme"
    else -> text
}
