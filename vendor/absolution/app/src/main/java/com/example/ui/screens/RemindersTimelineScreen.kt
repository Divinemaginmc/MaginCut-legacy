package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.ui.components.MemoryCard

@Composable
fun RemindersTimelineScreen(
    memories: List<MemoryItem>,
    selectedMemoryId: String?,
    onSelectMemory: (MemoryItem) -> Unit,
    onToggleCompleted: (MemoryItem) -> Unit,
    onSnoozeOrSchedule: (MemoryItem) -> Unit,
    onToggleSubtask: (MemoryItem, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val now = System.currentTimeMillis()
    val overdue = memories.filter { it.isOverdue(now) }.sortedBy { it.reminderAtMillis }
    val upcoming = memories.filter { it.isUpcoming(now) }.sortedBy { it.reminderAtMillis }
    val snoozed = memories.filter { it.statusEnum == MemoryStatus.SNOOZED }
    val unscheduledActive = memories.filter {
        it.statusEnum == MemoryStatus.ACTIVE && it.reminderAtMillis == null && it.actionableTask
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 760.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.absEditable("reminders.title", "Reminders title", text = true)) {
                    Text(
                        text = "Reminders Timeline",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${overdue.size} overdue · ${upcoming.size} upcoming · ${snoozed.size} snoozed",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (overdue.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Overdue",
                        count = overdue.size,
                        icon = Icons.Rounded.WarningAmber,
                        tint = MaterialTheme.colorScheme.error,
                        container = MaterialTheme.colorScheme.errorContainer
                    )
                }
                items(overdue, key = { "overdue_${it.id}" }) { item ->
                    MemoryCard(
                        item = item,
                        isSelected = item.id == selectedMemoryId,
                        onClick = { onSelectMemory(item) },
                        onToggleCompleted = { onToggleCompleted(item) },
                        onSnoozeClick = { onSnoozeOrSchedule(item) },
                        onToggleSubtask = { step -> onToggleSubtask(item, step) }
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Upcoming",
                        count = upcoming.size,
                        icon = Icons.Rounded.NotificationsActive,
                        tint = MaterialTheme.colorScheme.secondary,
                        container = MaterialTheme.colorScheme.secondaryContainer
                    )
                }
                items(upcoming, key = { "upcoming_${it.id}" }) { item ->
                    MemoryCard(
                        item = item,
                        isSelected = item.id == selectedMemoryId,
                        onClick = { onSelectMemory(item) },
                        onToggleCompleted = { onToggleCompleted(item) },
                        onSnoozeClick = { onSnoozeOrSchedule(item) },
                        onToggleSubtask = { step -> onToggleSubtask(item, step) }
                    )
                }
            }

            if (snoozed.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Snoozed",
                        count = snoozed.size,
                        icon = Icons.Rounded.Snooze,
                        tint = MaterialTheme.colorScheme.tertiary,
                        container = MaterialTheme.colorScheme.tertiaryContainer
                    )
                }
                items(snoozed, key = { "snoozed_${it.id}" }) { item ->
                    MemoryCard(
                        item = item,
                        isSelected = item.id == selectedMemoryId,
                        onClick = { onSelectMemory(item) },
                        onToggleCompleted = { onToggleCompleted(item) },
                        onSnoozeClick = { onSnoozeOrSchedule(item) },
                        onToggleSubtask = { step -> onToggleSubtask(item, step) }
                    )
                }
            }

            if (unscheduledActive.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Unscheduled Tasks",
                        count = unscheduledActive.size,
                        icon = Icons.Rounded.EventAvailable,
                        tint = MaterialTheme.colorScheme.primary,
                        container = MaterialTheme.colorScheme.primaryContainer
                    )
                }
                items(unscheduledActive, key = { "unsched_${it.id}" }) { item ->
                    MemoryCard(
                        item = item,
                        isSelected = item.id == selectedMemoryId,
                        onClick = { onSelectMemory(item) },
                        onToggleCompleted = { onToggleCompleted(item) },
                        onSnoozeClick = { onSnoozeOrSchedule(item) },
                        onToggleSubtask = { step -> onToggleSubtask(item, step) }
                    )
                }
            }

            if (overdue.isEmpty() && upcoming.isEmpty() && snoozed.isEmpty() && unscheduledActive.isEmpty()) {
                item {
                    com.example.ui.components.GlassSurface(
                        shape = nexusCutShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(26.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EventAvailable,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "All caught up",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Capture a note with a time phrase like \"tomorrow morning\" or pick a reminder preset to see it here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(128.dp)) }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    icon: ImageVector,
    tint: Color,
    container: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.absEditable("reminders.section", "Section headers").padding(top = 6.dp)
    ) {
        Surface(
            color = container,
            shape = nexusCutShape(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(5.dp)
                    .size(16.dp)
            )
        }
        Text(
            text = "$title ($count)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
