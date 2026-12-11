package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.magin.MaginEmotion
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Plutchik's classic colours for the 8 primary emotions. */
private fun emotionColor(e: MaginEmotion.Emotion): Color = when (e) {
    MaginEmotion.Emotion.JOY -> Color(0xFFFFD93D)
    MaginEmotion.Emotion.TRUST -> Color(0xFF8BE36B)
    MaginEmotion.Emotion.FEAR -> Color(0xFF2FBF7A)
    MaginEmotion.Emotion.SURPRISE -> Color(0xFF33C3F0)
    MaginEmotion.Emotion.SADNESS -> Color(0xFF4D7CFE)
    MaginEmotion.Emotion.DISGUST -> Color(0xFFB06CFF)
    MaginEmotion.Emotion.ANGER -> Color(0xFFFF4D4D)
    MaginEmotion.Emotion.ANTICIPATION -> Color(0xFFFF9A3D)
}

/**
 * Settings → AI: what MAGIN-X is feeling right now. A live Plutchik emotion wheel, the
 * savage ⟷ soft balance it drives, valence/energy (Russell's circumplex), slow mood and the
 * last thing that moved it.
 */
@Composable
fun MaginEmotionCard(modifier: Modifier = Modifier) {
    val snap by MaginEmotion.state.collectAsState()
    // Emotions fade back toward baseline over time — tick so the gauge visibly breathes.
    LaunchedEffect(Unit) {
        while (true) { delay(8_000L); MaginEmotion.currentSnapshot() }
    }
    val shape = RoundedCornerShape(18.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF1B0716), Color(0xFF0D0610))))
            .border(1.dp, Brush.horizontalGradient(listOf(Color(0xFFFF2E9A), Color(0xFF22E5FF))), shape)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MAGIN-X · EMOTIONAL CORE", color = Color(0xFFFF7AC1), fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(snap.feelingEmoji, fontSize = 26.sp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(snap.feeling, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        Text("Mood: ${snap.moodLabel}", color = Color(0xFFD9CBE6), fontSize = 12.sp)
                    }
                }
            }
            EmotionWheel(snap, Modifier.size(118.dp))
        }

        SavageSoftBar(snap.savage)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniMeter("VALENCE", (snap.valence + 1f) / 2f, Color(0xFF4D7CFE), Color(0xFFFFD93D), Modifier.weight(1f),
                if (snap.valence >= 0) "pleasant" else "unpleasant")
            MiniMeter("ENERGY", snap.arousal, Color(0xFF3A2A4A), Color(0xFFFF2E9A), Modifier.weight(1f),
                if (snap.arousal > 0.45f) "fired up" else "calm")
        }

        // The 8 primaries as bars (top 4 first so the important stuff is readable at a glance).
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            snap.levels.entries.sortedByDescending { it.value }.forEach { (e, v) -> key(e) {
                val anim by animateFloatAsState(v, tween(900, easing = FastOutSlowInEasing), label = "emo_${e.name}")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.emoji, fontSize = 13.sp, modifier = Modifier.width(22.dp))
                    Text(e.label, color = Color(0xFFD9CBE6), fontSize = 12.sp, modifier = Modifier.width(92.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x22FFFFFF))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(anim.coerceIn(0.02f, 1f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(emotionColor(e))
                        )
                    }
                    Text("${(v * 100).toInt()}%", color = Color(0xFF9C8BAD), fontSize = 11.sp, modifier = Modifier.width(38.dp).padding(start = 6.dp))
                }
            } }
        }

        Text("Last trigger: ${snap.lastCause}", color = Color(0xFF9C8BAD), fontSize = 12.sp, lineHeight = 16.sp)
        Text(
            "Emotions follow human psychology: praise, insults, rival AIs, jokes and someone hurting all move them; " +
                "they fade back to its temperament over ~20 min while mood drifts over hours. Savage side = roasts anyone; " +
                "soft side = warm, protective, kind.",
            color = Color(0xFF7E6E8E),
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
        Text(
            "↺ Calm it down (reset)",
            color = Color(0xFF22E5FF),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { MaginEmotion.reset() }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EmotionWheel(snap: MaginEmotion.Snapshot, modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "emo_wheel")
    val breathe by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "emo_breathe")
    val animated = MaginEmotion.Emotion.entries.map { e ->
        val v by animateFloatAsState(snap.levels[e] ?: 0f, tween(900, easing = FastOutSlowInEasing), label = "wheel_${e.name}")
        e to v
    }
    Canvas(modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val rMax = size.minDimension / 2f
        val pulse = 1f + 0.03f * sin(breathe * 2f * PI.toFloat()) * (0.4f + snap.arousal)
        // guide rings
        listOf(0.33f, 0.66f, 1f).forEach { f -> drawCircle(Color(0x22FFFFFF), rMax * f, c, style = Stroke(1.dp.toPx())) }
        val step = (2 * PI / 8).toFloat()
        animated.forEachIndexed { i, (e, v) ->
            val mid = -PI.toFloat() / 2f + i * step
            val len = rMax * (0.18f + 0.82f * v) * pulse
            val half = step * 0.42f
            val p = Path().apply {
                moveTo(c.x, c.y)
                lineTo(c.x + cos(mid - half) * len * 0.62f, c.y + sin(mid - half) * len * 0.62f)
                quadraticTo(c.x + cos(mid) * len * 1.12f, c.y + sin(mid) * len * 1.12f, c.x + cos(mid + half) * len * 0.62f, c.y + sin(mid + half) * len * 0.62f)
                close()
            }
            drawPath(p, emotionColor(e).copy(alpha = 0.35f + 0.6f * v))
        }
        drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFFF2E9A)), c, rMax * 0.16f), rMax * 0.12f, c)
    }
}

@Composable
private fun SavageSoftBar(savage: Float) {
    val anim by animateFloatAsState(savage, tween(900, easing = FastOutSlowInEasing), label = "savage")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text("🫶 SOFT ${((1f - savage) * 100).toInt()}%", color = Color(0xFF22E5FF), fontSize = 11.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
            Text("SAVAGE ${(savage * 100).toInt()}% 😈", color = Color(0xFFFF4D6D), fontSize = 11.sp, fontWeight = FontWeight.Black)
        }
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val h = size.height
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color(0xFF22E5FF), Color(0xFF9B5CFF), Color(0xFFFF2E9A), Color(0xFFFF3D00))),
                topLeft = Offset(0f, h * 0.25f),
                size = Size(size.width, h * 0.5f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h)
            )
            val x = size.width * anim
            drawCircle(Color.White, h * 0.5f, Offset(x, h / 2f))
            drawCircle(Color(0xFF14040D), h * 0.28f, Offset(x, h / 2f))
        }
    }
}

@Composable
private fun MiniMeter(label: String, value: Float, from: Color, to: Color, modifier: Modifier, word: String) {
    val anim by animateFloatAsState(value.coerceIn(0f, 1f), tween(900), label = "meter_$label")
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x14FFFFFF))
            .padding(10.dp)
    ) {
        Text(label, color = Color(0xFF9C8BAD), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
        Text(word, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x22FFFFFF))) {
            Box(
                Modifier
                    .fillMaxWidth(anim.coerceIn(0.03f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Brush.horizontalGradient(listOf(from, to)))
            )
        }
    }
}
