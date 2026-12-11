package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.magin.NvidiaBudget
import com.example.ai.magin.OfflineLlmCore
import com.example.ui.chat.ChatFxPrefs
import kotlinx.coroutines.launch

private val CardPink = Color(0xFFFF2E9A)
private val CardCyan = Color(0xFF22E5FF)
private val CardGreen = Color(0xFF7DFF3A)
private val CardText = Color(0xFFF4ECFA)
private val CardLow = Color(0xFFB7A6C8)

@Composable
private fun NeonCard(tag: String, content: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xE61A0A22), Color(0xE60B0614))))
            .border(1.dp, CardPink.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag(tag)
    ) { content() }
}

@Composable
private fun Meter(value: Float, from: Color, to: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(value.coerceIn(0.015f, 1f))
                .height(8.dp)
                .background(Brush.horizontalGradient(listOf(from, to)))
        )
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, color: Color = CardCyan, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Color.Black else color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) color else color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

/** NVIDIA usage today + the daily cap level ("don't burn my credit card"). */
@Composable
fun NvidiaBudgetCard() {
    val u by NvidiaBudget.usage.collectAsState()
    NeonCard("settings_nvidia_budget") {
        Text("⚡ NVIDIA CREDIT GUARD", color = CardCyan, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text(
            "Ultra only wakes up for genuinely hard tasks. Free keyless cores answer everything else — hitting a cap never breaks MAGIN-X.",
            color = CardLow, fontSize = 12.sp, lineHeight = 16.sp
        )
        Text("Today: ${u.total} / ${u.level.dailyTotal} calls", color = CardText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Meter(u.total / u.level.dailyTotal.toFloat(), CardCyan, CardPink)
        Text("Ultra (hard tasks): ${u.ultra} / ${u.level.dailyUltra}", color = CardText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Meter(u.ultra / u.level.dailyUltra.toFloat(), Color(0xFFB06CFF), CardPink)
        Text("Saved by cache: ${u.cacheHits} · skipped to protect credit: ${u.blocked}", color = CardLow, fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NvidiaBudget.Level.entries.forEach { lvl ->
                Chip("${lvl.label} · ${lvl.dailyTotal}", selected = lvl == u.level) { NvidiaBudget.setLevel(lvl) }
            }
        }
    }
}

/** The on-device Qwen brain: what fits this phone, download / remove. */
@Composable
fun OfflineBrainCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by OfflineLlmCore.state.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val ram = remember { OfflineLlmCore.totalRamGb(context) }
    val best = remember { OfflineLlmCore.bestModelForDevice(context) }
    val installed = remember(refresh, st.phase) { OfflineLlmCore.installedModels(context) }
    var note by remember { mutableStateOf<String?>(null) }
    NeonCard("settings_offline_brain") {
        Text("📴 OFFLINE BRAIN", color = CardGreen, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text(
            "Phone RAM ≈ ${"%.1f".format(ram)} GB → " + (best?.let { "best fit: ${it.label} (~${it.approxMb} MB)" } ?: "too little RAM for an on-device LLM"),
            color = CardLow, fontSize = 12.sp
        )
        if (installed.isNotEmpty()) {
            Text("Installed: ${installed.joinToString { it.label }} ✅", color = CardText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (st.phase == OfflineLlmCore.Phase.DOWNLOADING || st.phase == OfflineLlmCore.Phase.LOADING) {
            Text("${st.model?.label ?: ""} · ${st.detail}", color = CardText, fontSize = 12.sp)
            Meter(st.progress, CardGreen, CardCyan)
        }
        if (st.phase == OfflineLlmCore.Phase.ERROR && st.detail.isNotBlank()) {
            Text("⚠ ${st.detail}", color = Color(0xFFFF8FA3), fontSize = 12.sp)
        }
        note?.let { Text(it, color = CardLow, fontSize = 11.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OfflineLlmCore.Model.entries.filter { ram >= it.minRamGb }.forEach { m ->
                val have = m in installed
                Chip(if (have) "${m.label} ✓" else "⬇ ${m.label}", selected = have, color = CardGreen) {
                    if (!have && st.phase != OfflineLlmCore.Phase.DOWNLOADING) {
                        note = "Downloads on Wi-Fi only, in the background."
                        scope.launch { OfflineLlmCore.download(context, m, requireUnmetered = true); refresh++ }
                    }
                }
            }
            if (installed.isNotEmpty()) {
                Chip("Remove", selected = false, color = Color(0xFFFF4D6D)) { OfflineLlmCore.clear(context); refresh++ }
            }
        }
    }
}

/** Chat effects: vibration (Minimal / Off) and sounds (On / Off). */
@Composable
fun ChatEffectsCard() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(ChatFxPrefs.haptics(context)) }
    var sound by remember { mutableStateOf(ChatFxPrefs.sound(context)) }
    LaunchedEffect(Unit) { on = ChatFxPrefs.haptics(context) }
    NeonCard("settings_mob_fx") {
        Text("✨ CHAT EFFECTS", color = CardPink, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text("Vibration", color = CardText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Minimal", selected = on, color = CardPink) { on = true; ChatFxPrefs.setHaptics(context, true) }
            Chip("Off", selected = !on, color = CardPink) { on = false; ChatFxPrefs.setHaptics(context, false) }
        }
        Spacer(Modifier.height(2.dp))
        Text("Chat sounds", color = CardText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("On", selected = sound, color = CardCyan) { sound = true; ChatFxPrefs.setSound(context, true) }
            Chip("Off", selected = !sound, color = CardCyan) { sound = false; ChatFxPrefs.setSound(context, false) }
        }
    }
}

/** 🎙️ Settings → AI: neural voices (on by default) and the optional Wi-Fi offline voice pack. */
@Composable
fun NeuralVoiceCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var voices by remember { mutableStateOf(com.example.voice.NeuralVoice.enabled(context)) }
    val pack by com.example.voice.KokoroVoiceCore.state.collectAsState()
    LaunchedEffect(Unit) { com.example.voice.KokoroVoiceCore.init(context) }
    NeonCard("settings_neural_voice") {
        Text("🎙️ NEURAL VOICES", color = CardCyan, fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text("MAGIN-X has a studio-mastered voice. It wakes up on your first tap.", color = CardLow, fontSize = 12.sp, lineHeight = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("On", selected = voices, color = CardCyan) { voices = true; com.example.voice.NeuralVoice.setEnabled(context, true) }
            Chip("Off", selected = !voices, color = CardCyan) { voices = false; com.example.voice.NeuralVoice.setEnabled(context, false) }
            Chip("▶ Preview", selected = false, color = CardGreen) {
                com.example.voice.VoiceQueueManager.say(com.example.voice.VoiceCharacter.MAGIN_X, "MAGIN X online. Voices calibrated.", com.example.voice.VoiceQueueManager.Priority.REPLY, force = true)
            }
        }
        val packLine = when (pack.phase) {
            com.example.voice.KokoroVoiceCore.Phase.READY -> "✅ Offline voice pack installed"
            com.example.voice.KokoroVoiceCore.Phase.DOWNLOADING -> "⬇️ Downloading… ${(pack.progress * 100).toInt()}%"
            com.example.voice.KokoroVoiceCore.Phase.ERROR -> "⚠️ ${pack.detail}"
            com.example.voice.KokoroVoiceCore.Phase.NOT_INSTALLED -> "Offline voices: optional ~92 MB pack (Wi-Fi only, cached once)"
        }
        Text(packLine, color = CardText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        if (pack.phase == com.example.voice.KokoroVoiceCore.Phase.DOWNLOADING) Meter(pack.progress, CardCyan, CardPink)
        if (pack.phase == com.example.voice.KokoroVoiceCore.Phase.NOT_INSTALLED || pack.phase == com.example.voice.KokoroVoiceCore.Phase.ERROR) {
            Chip("Download on Wi-Fi", selected = false, color = CardCyan, modifier = Modifier.testTag("settings_voice_pack_btn")) {
                scope.launch { com.example.voice.KokoroVoiceCore.install(context) }
            }
        }

    }
}
