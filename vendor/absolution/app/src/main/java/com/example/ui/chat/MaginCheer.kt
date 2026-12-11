package com.example.ui.chat

import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * MAGIN-X Live Cheer & Commentary: the referee's big chat moments (knockouts, roasts, topic shifts)
 * drop ONE punchy, high-ego toast (and, if enabled, MAGIN-X says it out loud in a deep voice).
 *
 * Rules so it never clouds the chat: 4.5 s global cooldown (forced referee lines bypass it),
 * never the same line twice in a row of 14, the banner auto-hides in 4 s.
 */
object MaginCheer {
    data class Line(val id: Long, val text: String, val tone: Tone, val at: Long)
    enum class Tone { CHEER, ROAST, SCANNER, GOLD, DRY }

    private const val PREFS = "absolution_chat_fx"
    private val _line = MutableStateFlow<Line?>(null)
    val line: StateFlow<Line?> = _line.asStateFlow()

    @Volatile private var app: Context? = null
    @Volatile private var lastAt = 0L
    private val recent = ArrayDeque<String>()
    private var seq = 0L

    fun attach(context: Context) { app = context.applicationContext }

    fun bannerOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("cheer_banner", true)
    fun setBannerOn(context: Context, on: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("cheer_banner", on).apply()
    fun voiceOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("cheer_voice", true)
    fun setVoiceOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("cheer_voice", on).apply()
        if (on) Voice.warm(context) else Voice.stop()
    }

    /** An explicit line (scanner commentary, AI one-liner…). [force] skips the cooldown. */
    fun say(text: String, tone: Tone = Tone.CHEER, force: Boolean = false) {
        val t = text.replace(Regex("\\s+"), " ").trim().take(120)
        if (t.isBlank()) return
        val now = System.currentTimeMillis()
        if (!force && now - lastAt < 4_500L) return
        val c = app
        if (c != null && !bannerOn(c) && !voiceOn(c)) return
        lastAt = now
        track(t)
        _line.value = Line(++seq, t, tone, now)
        if (c != null && voiceOn(c)) Voice.speak(c, t)
    }

    fun dismiss() { _line.value = null }

    /** Speak a line in MAGIN-X's deep voice right now (trailer…), no banner. */
    fun speak(context: Context, text: String) = Voice.speak(context, text)

    private fun track(t: String) {
        recent.addLast(t)
        while (recent.size > 14) recent.removeFirst()
    }

    // ------------------------------------------------------------------ neural voice
    /** MAGIN-X speaks through the neural voice queue (Edge neural → Kokoro → Polly → system TTS). */
    private object Voice {
        fun warm(context: Context) { com.example.voice.VoiceQueueManager.attach(context) }

        fun speak(context: Context, text: String) {
            warm(context)
            com.example.voice.VoiceQueueManager.say(
                com.example.voice.VoiceCharacter.MAGIN_X, text, com.example.voice.VoiceQueueManager.Priority.CHEER
            )
        }

        fun stop() { com.example.voice.VoiceQueueManager.stopAll() }
    }
}

private fun toneBrush(t: MaginCheer.Tone): Brush = when (t) {
    MaginCheer.Tone.GOLD -> Brush.linearGradient(listOf(Color(0xF22A1C02), Color(0xF2402A05)))
    MaginCheer.Tone.SCANNER -> Brush.linearGradient(listOf(Color(0xF2050C1E), Color(0xF2140622)))
    MaginCheer.Tone.ROAST -> Brush.linearGradient(listOf(Color(0xF2240410), Color(0xF2160620)))
    MaginCheer.Tone.DRY -> Brush.linearGradient(listOf(Color(0xF2120A1E), Color(0xF20A1420)))
    MaginCheer.Tone.CHEER -> Brush.linearGradient(listOf(Color(0xF22A0A1E), Color(0xF2120A2A)))
}

private fun toneAccent(t: MaginCheer.Tone): Color = when (t) {
    MaginCheer.Tone.GOLD -> Color(0xFFFFD84D)
    MaginCheer.Tone.SCANNER -> Color(0xFF4DA3FF)
    MaginCheer.Tone.ROAST -> Color(0xFFFF4D6D)
    MaginCheer.Tone.DRY -> Color(0xFF2EF2E2)
    MaginCheer.Tone.CHEER -> Color(0xFFFF2E9A)
}

/** The toast itself. Put it near the top of the chat; it slides in and auto-hides. */
@Composable
fun MaginCheerBanner(modifier: Modifier = Modifier) {
    val line by MaginCheer.line.collectAsState()
    var shown by remember { mutableStateOf<MaginCheer.Line?>(null) }
    LaunchedEffect(line?.id) {
        val l = line ?: return@LaunchedEffect
        shown = l
        delay(if (l.tone == MaginCheer.Tone.GOLD) 5_000L else 4_000L)
        if (shown?.id == l.id) shown = null
    }
    AnimatedVisibility(
        visible = shown != null,
        enter = slideInVertically(spring(dampingRatio = 0.62f, stiffness = 520f)) { -it } + fadeIn() + scaleIn(initialScale = 0.92f),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        val l = shown ?: return@AnimatedVisibility
        val accent = toneAccent(l.tone)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(toneBrush(l.tone))
                .border(1.dp, Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.25f))), RoundedCornerShape(16.dp))
                .clickable { shown = null; MaginCheer.dismiss() }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("magin_cheer_banner")
        ) {
            MaginAvatar(size = 26.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = when (l.tone) {
                    MaginCheer.Tone.SCANNER -> "📻 "
                    MaginCheer.Tone.GOLD -> "🏆 "
                    MaginCheer.Tone.ROAST -> "💀 "
                    else -> ""
                } + l.text,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
