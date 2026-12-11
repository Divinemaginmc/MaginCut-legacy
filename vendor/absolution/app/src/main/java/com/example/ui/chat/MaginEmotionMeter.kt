package com.example.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.magin.MaginEmotion

private fun emotionTint(e: MaginEmotion.Emotion): Color = when (e) {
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
 * The only "text-like" thing MAGIN-X puts on the chat: a slim emotion meter. Tap → big meter.
 */
@Composable
fun MaginEmotionMeter(modifier: Modifier = Modifier) {
    val snap by MaginEmotion.state.collectAsState()
    var big by remember { mutableStateOf(false) }
    val savage by animateFloatAsState(snap.savage, spring(dampingRatio = 0.6f), label = "meter_savage")
    val energy by animateFloatAsState(snap.arousal, spring(dampingRatio = 0.6f), label = "meter_energy")
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ChatNeon.Glass)
            .border(0.8.dp, ChatNeon.GlassBorder, RoundedCornerShape(12.dp))
            .clickable { big = !big }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("chat_emotion_meter")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(snap.feelingEmoji, fontSize = 12.sp)
            Spacer(Modifier.width(5.dp))
            // soft ←→ savage bar
            Box(
                modifier = Modifier
                    .width(58.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF5AD8FF), Color(0xFFB06CFF), Color(0xFFFF2E9A))))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(1f - savage.coerceIn(0f, 1f))
                        .height(6.dp)
                        .align(Alignment.CenterEnd)
                        .background(Color.Black.copy(alpha = 0.55f))
                )
            }
        }
        AnimatedVisibility(visible = big, enter = expandVertically(spring(dampingRatio = 0.75f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${snap.feeling} · ${snap.moodLabel}", color = ChatNeon.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                MeterLine("⚡", energy, Color(0xFF33C3F0), Color(0xFFFF9A3D))
                snap.levels.entries.sortedByDescending { it.value }.take(4).forEach { (e, v) ->
                    MeterLine(e.emoji, v, emotionTint(e).copy(alpha = 0.7f), emotionTint(e))
                }
            }
        }
    }
}

@Composable
private fun MeterLine(icon: String, value: Float, from: Color, to: Color) {
    val v by animateFloatAsState(value.coerceIn(0f, 1f), spring(dampingRatio = 0.7f), label = "meter_line")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 10.sp)
        Spacer(Modifier.width(4.dp))
        Box(Modifier.width(110.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.08f))) {
            Box(Modifier.fillMaxWidth(v.coerceAtLeast(0.02f)).height(5.dp).background(Brush.horizontalGradient(listOf(from, to))))
        }
    }
}
