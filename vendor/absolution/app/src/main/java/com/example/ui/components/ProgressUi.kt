package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.social.Identity
import com.example.social.Skins
import com.example.social.XpLedger
import com.example.ui.theme.ChakraPetchFontFamily

private val XpGreen = Color(0xFF7DFF3A)
private val XpGreenDeep = Color(0xFF2E8A10)
private val XpTrack = Color(0xFF14240C)

/**
 * Experience bar: 18 segments, bright green fill, level number floating above
 * the middle in outlined green (like the vanilla HUD). Levels 1–100.
 */
@Composable
fun XpBar(xp: Int, modifier: Modifier = Modifier, height: Dp = 10.dp, showNumbers: Boolean = true) {
    val level = XpLedger.levelFor(xp)
    val target = XpLedger.progressFor(xp)
    val p by animateFloatAsState(target, tween(700), label = "xp")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (showNumbers) {
            Text(
                level.toString(),
                style = TextStyle(
                    color = XpGreen, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    shadow = Shadow(Color.Black, Offset(2f, 2f), 0f)
                )
            )
        }
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val segs = 18
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (segs - 1)) / segs
            drawRect(Color.Black, Offset(-1.dp.toPx(), -1.dp.toPx()), Size(size.width + 2.dp.toPx(), size.height + 2.dp.toPx()))
            for (i in 0 until segs) {
                val x = i * (w + gap)
                drawRect(XpTrack, Offset(x, 0f), Size(w, size.height))
                val segStart = i / segs.toFloat()
                val fill = ((p - segStart) * segs).coerceIn(0f, 1f)
                if (fill > 0f) {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFB9FF5C), XpGreen, XpGreenDeep)), Offset(x, 0f), Size(w * fill, size.height))
                }
            }
        }
        if (showNumbers) {
            val next = if (level >= XpLedger.MAX_LEVEL) "MAX" else "${xp - XpLedger.xpForLevel(level)} / ${XpLedger.xpForLevel(level + 1) - XpLedger.xpForLevel(level)} XP"
            Text(next, color = Color(0xFFB7A6C8), fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** My own level, live. */
@Composable
fun MyXpBar(modifier: Modifier = Modifier) {
    val xp by XpLedger.xp.collectAsState()
    XpBar(xp, modifier)
}

/** Settings → 🟢 Progression & Skins: XP bar, lifetime Aura, bubble skins, Skeleton arrow colours. */
@Composable
fun ProgressSkinsCard() {
    val context = LocalContext.current
    val xp by XpLedger.xp.collectAsState()
    val bubble by Skins.bubble.collectAsState()
    val arrow by Skins.arrow.collectAsState()
    val level = XpLedger.levelFor(xp)
    val aura = Identity.lifetimeAura(context)
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xE60E1A0A), Color(0xE60B0614))))
            .border(1.dp, XpGreen.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("settings_progress_skins")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🟢 PROGRESSION & SKINS", color = XpGreen, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            Text("✨ $aura Aura", color = Color(0xFFFFD24D), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        XpBar(xp, Modifier.fillMaxWidth())
        Text("XP comes from chatting, roast wins, trivia, arcade matches and Aura. Higher levels unlock skins.", color = Color(0xFFB7A6C8), fontSize = 12.sp)

        Text("Chat bubble skin", color = Color(0xFFF4ECFA), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Skins.BUBBLES, key = { it.id }) { sk ->
                val unlocked = level >= sk.unlockLevel
                val on = bubble == sk.id
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(92.dp)
                        .alpha(if (unlocked) 1f else 0.5f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) Color(0x337DFF3A) else Color(0x12FFFFFF))
                        .border(BorderStroke(if (on) 1.6.dp else 1.dp, if (on) XpGreen else Color(0x22FFFFFF)), RoundedCornerShape(14.dp))
                        .clickable(enabled = unlocked) { Skins.setBubble(context, sk.id) }
                        .padding(8.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.verticalGradient(listOf(sk.top, sk.bottom)))
                            .border(BorderStroke(1.dp, if (sk.border.alpha > 0f) sk.border else Color(0x33FFFFFF)), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) { Text("gg", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.height(4.dp))
                    Text(sk.title.substringBefore(" ("), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(if (unlocked) (if (on) "Equipped" else "Tap to equip") else "🔒 Lv ${sk.unlockLevel}", color = if (unlocked) Color(0xFFB7A6C8) else Color(0xFFFF7AC1), fontSize = 10.sp)
                }
            }
        }

        Text("Rattles arrow colour", color = Color(0xFFF4ECFA), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(Skins.ARROWS, key = { it.id }) { a ->
                val unlocked = level >= a.unlockLevel
                val on = arrow == a.id
                val col = runCatching { Color(android.graphics.Color.parseColor(a.hex)) }.getOrDefault(Color.Cyan)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(78.dp)
                        .alpha(if (unlocked) 1f else 0.5f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (on) col.copy(alpha = 0.18f) else Color(0x12FFFFFF))
                        .border(BorderStroke(if (on) 1.6.dp else 1.dp, if (on) col else Color(0x22FFFFFF)), RoundedCornerShape(14.dp))
                        .clickable(enabled = unlocked) {
                            Skins.setArrow(context, a.id)
                        }
                        .padding(8.dp)
                ) {
                    Canvas(Modifier.size(width = 44.dp, height = 16.dp)) {
                        val y = size.height / 2
                        drawLine(col, Offset(0f, y), Offset(size.width * 0.8f, y), strokeWidth = 3.dp.toPx())
                        drawLine(col, Offset(size.width * 0.8f, y), Offset(size.width * 0.62f, y - 5.dp.toPx()), strokeWidth = 3.dp.toPx())
                        drawLine(col, Offset(size.width * 0.8f, y), Offset(size.width * 0.62f, y + 5.dp.toPx()), strokeWidth = 3.dp.toPx())
                        drawCircle(col.copy(alpha = 0.35f), 7.dp.toPx(), Offset(size.width * 0.8f, y))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(a.title, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(if (unlocked) (if (on) "Equipped" else "Equip") else "🔒 Lv ${a.unlockLevel}", color = if (unlocked) Color(0xFFB7A6C8) else Color(0xFFFF7AC1), fontSize = 10.sp)
                }
            }
        }
    }
}

/** Compact level chip for lists (Discover). */
@Composable
fun LevelChip(level: Int, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(CircleShape)
            .background(Color(0xFF14240C))
            .border(BorderStroke(1.dp, XpGreen), CircleShape)
            .padding(horizontal = 7.dp, vertical = 1.dp)
    ) { Text("Lv $level", color = XpGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = ChakraPetchFontFamily) }
}
