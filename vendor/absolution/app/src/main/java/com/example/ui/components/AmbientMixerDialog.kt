package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.ObsidianMutedText
import com.example.ui.theme.ObsidianPrimaryText

@Composable
fun AmbientMixerDialog(
    initialRain: Float,
    initialVinyl: Float,
    initialCyber: Float,
    onLevelsChanged: (rain: Float, vinyl: Float, cyber: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var rain by remember(initialRain) { mutableFloatStateOf(initialRain) }
    var vinyl by remember(initialVinyl) { mutableFloatStateOf(initialVinyl) }
    var cyber by remember(initialCyber) { mutableFloatStateOf(initialCyber) }

    Dialog(onDismissRequest = onDismiss) {
        BackHandler(onBack = onDismiss)
        CyberHudFrameCard(
            cutCorner = 16.dp,
            accentColor = IchigoCyan,
            backgroundColor = Color(0xFF130C21),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ambient_mixer_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = IchigoCyan)
                        Text(
                            text = "Ambient Studio Mixer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ObsidianPrimaryText
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ObsidianPrimaryText)
                    }
                }

                Text(
                    text = "Offline procedural layers synthesized live — plays alongside video & synth music.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianMutedText
                )

                AmbientChannelSlider(
                    label = "Rainstorm",
                    icon = Icons.Rounded.WaterDrop,
                    accent = IchigoCyan,
                    value = rain,
                    testTag = "ambient_rain_slider",
                    onValueChange = {
                        rain = it
                        onLevelsChanged(rain, vinyl, cyber)
                    }
                )

                AmbientChannelSlider(
                    label = "Vinyl Crackle",
                    icon = Icons.Rounded.Album,
                    accent = ObsidianMemoryAmber,
                    value = vinyl,
                    testTag = "ambient_vinyl_slider",
                    onValueChange = {
                        vinyl = it
                        onLevelsChanged(rain, vinyl, cyber)
                    }
                )

                AmbientChannelSlider(
                    label = "Cyber Hum",
                    icon = Icons.Rounded.Memory,
                    accent = Color(0xFFA855F7),
                    value = cyber,
                    testTag = "ambient_cyber_slider",
                    onValueChange = {
                        cyber = it
                        onLevelsChanged(rain, vinyl, cyber)
                    }
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = {
                            rain = 0f
                            vinyl = 0f
                            cyber = 0f
                            onLevelsChanged(0f, 0f, 0f)
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("ambient_mute_all_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Mute All")
                    }
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = IchigoCyan, contentColor = Color(0xFF002026)),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AmbientChannelSlider(
    label: String,
    icon: ImageVector,
    accent: Color,
    value: Float,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = ObsidianPrimaryText)
            }
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0xFF26262C)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
