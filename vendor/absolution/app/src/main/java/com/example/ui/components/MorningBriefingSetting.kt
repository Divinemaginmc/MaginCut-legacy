package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.planner.MorningBriefing

/** Settings → Alarms: the 7:30 morning briefing switch (on by default). */
@Composable
fun MorningBriefingSetting() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(MorningBriefing.isOn(context)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("☀️ Morning briefing at 7:30", fontWeight = FontWeight.Bold)
            Text(
                "Every morning: today's reminders and your vault summary in one notification. " +
                    "Add the \"Absolution · Today\" widget from your home screen for the same view.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = on,
            onCheckedChange = {
                on = it
                MorningBriefing.setOn(context, it)
            }
        )
    }
}
