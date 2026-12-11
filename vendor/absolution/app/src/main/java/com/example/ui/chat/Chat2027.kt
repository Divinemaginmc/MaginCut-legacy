package com.example.ui.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ⚑ LANDMARK — Messages "2027" kit (v-2:6).
 * One place for the redesigned Messages look: tokens, story-ring avatars, the white chat wallpaper
 * and the grouping rules. MessagesScreen only uses these (no raw colours for the new pieces).
 */
object Msg27 {
    val Paper = Color(0xFFFFFFFF)
    val PaperTint = Color(0xFFF5F6FA)
    val Ink = Color(0xFF111827)
    val TextMid = Color(0xFF4B5563)
    val TextLow = Color(0xFF8A94A6)
    val Hairline = Color(0x140F172A)
    val Separator = Color(0x0F0F172A)
    val Glass = Color(0xF2FFFFFF)
    val GlassDim = Color(0xE6F4F5F9)
    val Accent = Color(0xFF7C4DFF)
    val Accent2 = Color(0xFFF2338F)
    val Online = Color(0xFF22C55E)
    val Danger = Color(0xFFE5304F)
    /** My bubbles: one smooth accent gradient, no border. */
    val MineBrush: Brush get() = Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFF6D4AFF), Color(0xFFE0459B)))
    /** Story ring (unread / online): warm → pink → violet, like the owner's references. */
    val Ring = listOf(Color(0xFFFFB347), Color(0xFFF2338F), Color(0xFF7C4DFF), Color(0xFF22D3EE), Color(0xFFFFB347))
}

/** v-2:6 grouping + date rules (pure, unit-tested). */
object ChatGrouping {
    /** Consecutive messages from the same sender within 3 minutes share one group. */
    const val GROUP_WINDOW_MS = 3 * 60_000L

    fun startsGroup(prevSender: String?, prevAt: Long?, sender: String, at: Long, newDay: Boolean): Boolean =
        newDay || prevSender == null || prevAt == null || prevSender != sender || at - prevAt > GROUP_WINDOW_MS

    /**
     * For a list of (sender, time, dayLabel) returns (first, last) flags per item.
     * `last` = the next item starts a new group (or there is none): only that one shows the time.
     */
    fun flags(items: List<Triple<String, Long, String>>): List<Pair<Boolean, Boolean>> {
        val first = BooleanArray(items.size)
        for (i in items.indices) {
            val p = items.getOrNull(i - 1)
            val cur = items[i]
            first[i] = startsGroup(p?.first, p?.second, cur.first, cur.second, p == null || p.third != cur.third)
        }
        return items.indices.map { i -> first[i] to (i == items.lastIndex || first[i + 1]) }
    }
}

/**
 * Avatar with an animated gradient story ring when there's something new (unread) or the person is online;
 * a still hairline ring otherwise. Online also gets a green dot with a white edge.
 */
@Composable
fun StoryAvatar(
    name: String,
    size: Dp,
    online: Boolean,
    hasNew: Boolean,
    isRoom: Boolean = false,
    modifier: Modifier = Modifier
) {
    val base = neonColorFor(name)
    val active = hasNew || online
    val spin = if (active) {
        val tr = rememberInfiniteTransition(label = "story_ring")
        val a by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(if (hasNew) 3200 else 7000, easing = LinearEasing)), label = "story_spin")
        a
    } else 0f
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size)) {
        Canvas(Modifier.size(size).rotate(spin)) {
            val stroke = this.size.minDimension * (if (active) 0.075f else 0.03f)
            val r = this.size.minDimension / 2f - stroke / 2f
            if (active) {
                drawCircle(brush = Brush.sweepGradient(if (hasNew) Msg27.Ring else listOf(Msg27.Online, Color(0xFF22D3EE), Msg27.Online)), radius = r, style = Stroke(stroke))
            } else {
                drawCircle(color = Msg27.Hairline, radius = r, style = Stroke(stroke))
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.82f)
                .clip(if (isRoom) RoundedCornerShape(size * 0.24f) else CircleShape)
                .background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.72f))))
        ) {
            Text(
                text = if (isRoom) "#" else initialsOf(name),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.32f).sp
            )
        }
        if (online) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.27f)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(size * 0.045f)
                    .clip(CircleShape)
                    .background(Msg27.Online)
            )
        }
    }
}

/** Clean white chat wallpaper: very faint dot grid + two soft accent glows in the corners. */
fun Modifier.messagesWallpaper(white: Boolean): Modifier =
    if (!white) this.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.32f))))
    else this
        .background(Msg27.Paper)
        .drawBehind {
            val step = 22.dp.toPx()
            val dot = 0.9.dp.toPx()
            var y = step / 2
            while (y < size.height) {
                var x = step / 2
                while (x < size.width) {
                    drawCircle(Color(0x0D0F172A), radius = dot, center = Offset(x, y))
                    x += step
                }
                y += step
            }
            drawCircle(
                Brush.radialGradient(listOf(Msg27.Accent2.copy(alpha = 0.07f), Color.Transparent), center = Offset(0f, 0f), radius = size.width * 0.9f),
                radius = size.width * 0.9f, center = Offset(0f, 0f)
            )
            drawCircle(
                Brush.radialGradient(listOf(Msg27.Accent.copy(alpha = 0.08f), Color.Transparent), center = Offset(size.width, size.height), radius = size.width),
                radius = size.width, center = Offset(size.width, size.height)
            )
        }

/** Small floating glass chip, e.g. a date separator ("Today") or a status label. */
@Composable
fun GlassChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = Msg27.TextMid,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Msg27.Glass)
            .border(1.dp, Msg27.Hairline, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    )
}
