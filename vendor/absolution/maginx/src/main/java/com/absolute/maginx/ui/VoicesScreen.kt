package com.absolute.maginx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.voice.VoicePreset
import com.absolute.maginx.voice.VoicePresets
import kotlinx.coroutines.delay

/** Pick the voice MAGIN X talks with. Tap ▶ to hear a preset, tap the card to choose it. */
@Composable
fun VoicesScreen(vm: MxViewModel, onBack: () -> Unit) {
    var playing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(playing) {
        if (playing != null) {
            delay(800)
            while (vm.speaker.isSpeaking()) delay(300)
            playing = null
        }
    }
    DisposableEffect(Unit) { onDispose { vm.speaker.stop() } }

    fun toggle(id: String, p: VoicePreset) {
        if (playing == id) {
            vm.speaker.stop()
            playing = null
        } else {
            playing = id
            vm.previewVoice(p)
        }
    }

    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Voice", onBack)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.navigationBarsPadding()
        ) {
            item {
                Text(
                    "Human-like neural voices. Used for Read aloud, auto-read answers and Voice mode. " +
                        "Japanese replies switch to a Japanese voice automatically.",
                    color = Mx.Sub, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            item {
                val auto = VoicePresets.forPersona(vm.currentPersonaId)
                VoiceCard(
                    emoji = "🎭",
                    name = "Auto",
                    desc = "Matches the personality. ${Personas.byId(vm.currentPersonaId).name} → ${auto.name}",
                    selected = vm.voiceChoice == VoicePresets.AUTO,
                    playing = playing == VoicePresets.AUTO,
                    onPlay = { toggle(VoicePresets.AUTO, auto) },
                    onPick = { vm.setVoicePref(VoicePresets.AUTO) }
                )
            }
            items(VoicePresets.all, key = { it.id }) { p ->
                VoiceCard(
                    emoji = p.emoji,
                    name = p.name,
                    desc = p.desc,
                    selected = vm.voiceChoice == p.id,
                    playing = playing == p.id,
                    featured = p.id == "shadow",
                    onPlay = { toggle(p.id, p) },
                    onPick = {
                        vm.setVoicePref(p.id)
                        if (playing != p.id) toggle(p.id, p)
                    }
                )
            }
            item {
                Text(
                    "Voices are original tunings of Microsoft neural voices (free, no key, needs internet). " +
                        "Offline, MAGIN X falls back to your phone's voice. Shadow Monarch is inspired by the anime vibe, not a copy of any actor.",
                    color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceCard(
    emoji: String,
    name: String,
    desc: String,
    selected: Boolean,
    playing: Boolean,
    featured: Boolean = false,
    onPlay: () -> Unit,
    onPick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val bg = if (featured) Color(0xFF0E1630) else Mx.Surface
    Row(
        Modifier.fillMaxWidth().clip(shape).background(bg)
            .border(1.5.dp, if (selected) Mx.Blue else Color.Transparent, shape)
            .clickable(onClick = onPick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Mx.Pill), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = 22.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (featured) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "AURA", color = Color(0xFF8FB4FF), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.BlueSoft).padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Text(desc, color = Mx.Sub, fontSize = 13.sp)
        }
        if (selected) {
            Icon(Icons.Outlined.CheckCircle, "Selected", tint = Mx.Blue, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(if (playing) Mx.Blue else Mx.Surface2).clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (playing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, if (playing) "Stop" else "Play sample", tint = Mx.Text, modifier = Modifier.size(22.dp))
        }
    }
}
