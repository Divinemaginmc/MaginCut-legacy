package com.example.ui.maginx

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.studio.absEditable
import com.example.ui.chat.ChatMarkdown
import kotlinx.coroutines.delay
import java.util.Calendar

/** v-2:5 MAGIN-X palette: calm graphite canvas (like Google's AI chat) with soft theme glows. */
object MaginXInk {
    val Graphite = Color(0xFF1F2125)
    val GraphiteDeep = Color(0xFF16171A)
    val Glass = Color(0xCC2B2D33)
    val GlassHigh = Color(0xE6363940)
    val Hairline = Color(0x22FFFFFF)
    val Text = Color(0xFFE8EAED)
    val TextLow = Color(0xFF9AA0A6)
    val Blue = Color(0xFF8AB4F8)
    val SendBlue = Color(0xFF4F8BFF)
    val Danger = Color(0xFFFF6B8B)
    /** Our own 4-colour mark (not Google's G): blue → violet → pink → amber. */
    val Orb = listOf(Color(0xFF4F8BFF), Color(0xFFA142F4), Color(0xFFFF4F8B), Color(0xFFFFB347), Color(0xFF4F8BFF))
}

/** Graphite canvas with two slow soft glows. */
@Composable
fun MaginXBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val tr = rememberInfiniteTransition(label = "mx_glow")
    val drift by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "mx_drift")
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MaginXInk.Graphite, MaginXInk.GraphiteDeep)))
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF4F8BFF).copy(alpha = 0.16f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(200f + 500f * drift, 260f),
                        radius = 900f
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFFA142F4).copy(alpha = 0.12f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(900f - 400f * drift, 1500f),
                        radius = 1000f
                    )
                )
        )
        content()
    }
}

/** MAGIN-X glass orb logo in the 4-colour gradient; spins faster while thinking. */
@Composable
fun MaginXOrb(size: Dp, busy: Boolean, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "mx_orb")
    val angle by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(if (busy) 1400 else 9000, easing = LinearEasing)), label = "mx_orb_a")
    val pulse by tr.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "mx_orb_p")
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(size).graphicsLayer {
        val s = if (busy) pulse else 1f
        scaleX = s; scaleY = s
    }) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = angle }
                .clip(CircleShape)
                .background(Brush.sweepGradient(MaginXInk.Orb))
        )
        Box(
            Modifier
                .padding(size * 0.12f)
                .fillMaxSize()
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), MaginXInk.Graphite.copy(alpha = 0.9f))))
        )
    }
}

/** Picks the greeting once per open: usually "What's on your mind?", sometimes personalised. */
fun maginXGreeting(name: String?, now: Long = System.currentTimeMillis(), roll: Int = (0..2).random()): String {
    val first = name?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.takeIf { it.isNotBlank() && !it.startsWith("Shadow_") }
    if (first == null || roll != 0) return "What's on your mind?"
    val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val part = when (h) { in 5..11 -> "Morning"; in 12..16 -> "Afternoon"; else -> "Evening" }
    return "$part, $first, what's on your mind?"
}

/** Big greeting that fades in letter by letter. */
@Composable
fun MaginXGreeting(text: String, modifier: Modifier = Modifier) {
    var shown by remember(text) { mutableIntStateOf(0) }
    LaunchedEffect(text) {
        while (shown < text.length) { delay(28); shown++ }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier.absEditable("maginx.greeting", "MAGIN-X greeting", text = true)
    ) {
        MaginXOrb(size = 64.dp, busy = false)
        Text(
            text = androidx.compose.ui.text.buildAnnotatedString {
                append(text.take(shown))
                pushStyle(androidx.compose.ui.text.SpanStyle(color = Color.Transparent))
                append(text.drop(shown))
                pop()
            },
            color = MaginXInk.Text,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

data class MaginXSuggestion(val label: String, val emoji: String, val threadId: String? = null)

/** 4 chips: up to 2 "continue" chips from recent chats, the rest from useful defaults. */
fun maginXSuggestions(recentTitles: List<Pair<String, String>>): List<MaginXSuggestion> {
    val recent = recentTitles.take(2).map { (id, title) -> MaginXSuggestion("Continue: $title", "↩", id) }
    val defaults = listOf(
        MaginXSuggestion("Summarise my recent memories", "🧠"),
        MaginXSuggestion("Plan my reminders for today", "⏰"),
        MaginXSuggestion("Give me strange mentor advice", "🥋"),
        MaginXSuggestion("Find me a funny meme", "🎞")
    )
    return (recent + defaults).take(4)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaginXSuggestionChips(
    items: List<MaginXSuggestion>,
    onPick: (MaginXSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.absEditable("maginx.chips", "MAGIN-X suggestions")
    ) {
        items.forEach { s ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaginXInk.Glass)
                    .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(50))
                    .clickable { onPick(s) }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(s.emoji, fontSize = 13.sp)
                Text(
                    s.label,
                    color = MaginXInk.Text,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 260.dp)
                )
            }
        }
    }
}

/** Your message: right-aligned glass bubble. */
@Composable
fun MaginXUserBubble(text: String) {
    Box(Modifier.fillMaxWidth()) {
        Text(
            text = text,
            color = MaginXInk.Text,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .wrapContentWidth(Alignment.End)
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                .background(MaginXInk.GlassHigh)
                .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                .padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}

/** MAGIN-X answer: full width, no bubble; headings, lists, code and tables rendered properly. */
@Composable
fun MaginXMarkdown(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { MaginXBlocks.parse(text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        blocks.forEach { b ->
            when (b) {
                is MaginXBlocks.Block.Heading -> Text(
                    ChatMarkdown.render(b.text),
                    color = MaginXInk.Text,
                    fontSize = when (b.level) { 1 -> 22.sp; 2 -> 19.sp; else -> 17.sp },
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                is MaginXBlocks.Block.Bullet -> Row(Modifier.padding(start = (b.indent * 16).dp)) {
                    Text("•", color = MaginXInk.Blue, fontSize = 16.sp, modifier = Modifier.width(18.dp))
                    Text(ChatMarkdown.render(b.text), color = MaginXInk.Text, fontSize = 16.sp, lineHeight = 23.sp)
                }
                is MaginXBlocks.Block.Numbered -> Row {
                    Text("${b.number}.", color = MaginXInk.Blue, fontSize = 16.sp, modifier = Modifier.width(26.dp))
                    Text(ChatMarkdown.render(b.text), color = MaginXInk.Text, fontSize = 16.sp, lineHeight = 23.sp)
                }
                is MaginXBlocks.Block.Code -> Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF111214))
                        .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    if (b.language.isNotBlank()) Text(b.language, color = MaginXInk.TextLow, fontSize = 11.sp)
                    Text(
                        b.code,
                        color = Color(0xFFCDE3FF),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        softWrap = false,
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    )
                }
                is MaginXBlocks.Block.Table -> Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(12.dp))
                        .horizontalScroll(rememberScrollState())
                ) {
                    b.rows.forEachIndexed { r, row ->
                        Row(Modifier.background(if (r == 0) MaginXInk.GlassHigh else Color.Transparent)) {
                            row.forEach { cell ->
                                Text(
                                    ChatMarkdown.render(cell),
                                    color = MaginXInk.Text,
                                    fontSize = 13.sp,
                                    fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.width(132.dp).padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
                is MaginXBlocks.Block.Quote -> Row {
                    Box(Modifier.width(3.dp).height(22.dp).background(MaginXInk.Blue))
                    Text(ChatMarkdown.render(b.text), color = MaginXInk.TextLow, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
                }
                MaginXBlocks.Block.Rule -> Box(Modifier.fillMaxWidth().height(1.dp).background(MaginXInk.Hairline))
                is MaginXBlocks.Block.Paragraph -> Text(
                    ChatMarkdown.render(b.text),
                    color = MaginXInk.Text,
                    fontSize = 16.sp,
                    lineHeight = 24.sp
                )
            }
        }
    }
}

/** Under each answer: Copy · Share · Save · Regenerate · 👍 / 👎. */
@Composable
fun MaginXAnswerActions(
    text: String,
    feedback: Int,
    canSave: Boolean,
    canRegenerate: Boolean,
    onSave: () -> Unit,
    onRegenerate: () -> Unit,
    onFeedback: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier.horizontalScroll(rememberScrollState())
    ) {
        MaginXIconAction("⧉", "Copy") {
            clipboard.setText(AnnotatedString(text))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
        }
        MaginXIconAction("↗", "Share") {
            runCatching {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, "Share MAGIN-X answer").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        if (canSave) MaginXIconAction("🔖", "Save", onClick = onSave)
        if (canRegenerate) MaginXIconAction("↻", "Regenerate", onClick = onRegenerate)
        MaginXIconAction("👍", "Good answer", selected = feedback == 1) { onFeedback(1) }
        MaginXIconAction("👎", "Bad answer", selected = feedback == -1) { onFeedback(-1) }
    }
}

@Composable
private fun MaginXIconAction(glyph: String, label: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (selected) MaginXInk.Blue.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClickLabel = label, onClick = onClick)
    ) {
        Text(glyph, color = if (selected) MaginXInk.Blue else MaginXInk.TextLow, fontSize = 16.sp)
    }
}
