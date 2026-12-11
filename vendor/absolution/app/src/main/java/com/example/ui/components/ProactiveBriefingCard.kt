package com.example.ui.components

import com.example.engine.studio.absEditable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.ui.theme.YtBlue
import com.example.ui.theme.YtEmerald
import com.example.ui.theme.YtEmeraldContainer
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtRedContainer

@Composable
fun ProactiveBriefingCard(
    memories: List<MemoryItem>,
    briefingText: String?,
    nowMillis: Long,
    onRefreshBriefing: () -> Unit,
    onStartFocusTimer: (MemoryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val overdueItems = memories.filter { it.isOverdue(nowMillis) }
    val reminderItems = memories.filter { it.reminderAtMillis != null && it.statusEnum == MemoryStatus.ACTIVE }
    val photoCount = memories.count { !it.photoUri.isNullOrBlank() || it.categoryEnum == MemoryCategory.PHOTOS }
    val topRecall = overdueItems.firstOrNull() ?: reminderItems.firstOrNull()

    Surface(
        modifier = modifier.absEditable("card.briefing", "Briefing card")
            .fillMaxWidth()
            .testTag("proactive_briefing_card"),
        shape = nexusCutShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(YtBlue.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = YtBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "LOCAL AI MEMORY RECALL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                        color = YtBlue
                    )
                }

                IconButton(
                    onClick = onRefreshBriefing,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("refresh_briefing_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Local Recall",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = briefingText ?: "Your local AI indexes photos, notes, and self-reminders automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (overdueItems.isNotEmpty()) {
                    StatusPill(
                        text = "${overdueItems.size} Waiting",
                        badgeColor = YtRed,
                        containerColor = YtRedContainer
                    )
                }
                StatusPill(
                    text = "$photoCount Photos",
                    badgeColor = YtBlue,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
                StatusPill(
                    text = "${memories.size} Saved",
                    badgeColor = YtEmerald,
                    containerColor = YtEmeraldContainer
                )
            }

            if (topRecall != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = nexusCutShape(7.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SELF-REMINDER",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = topRecall.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = { onStartFocusTimer(topRecall) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YtRed,
                                contentColor = Color.White
                            ),
                            shape = nexusCutShape(5.dp),
                            modifier = Modifier.testTag("start_focus_timer_briefing")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Timer", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    badgeColor: Color,
    containerColor: Color
) {
    Box(
        modifier = Modifier
            .clip(nexusCutShape(5.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = badgeColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
    }
}
