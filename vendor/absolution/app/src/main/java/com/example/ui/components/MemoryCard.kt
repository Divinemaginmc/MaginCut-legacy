package com.example.ui.components

import com.example.engine.studio.absEditable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.SearchEngineOption
import com.example.model.YouTubeUtils
import com.example.ui.theme.YtBlue
import com.example.ui.theme.YtEmerald
import com.example.ui.theme.YtRed
import com.example.util.TimeUtils
import com.example.util.WebSearchUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryCard(
    item: MemoryItem,
    nowMillis: Long,
    searchEngine: SearchEngineOption,
    onCardClick: () -> Unit,
    onToggleCompleted: () -> Unit,
    onOpenReminderPicker: () -> Unit,
    onStartTimer: () -> Unit,
    onOpenYouTube: ((String) -> Unit)? = null,
    isPopping: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val popScope = rememberCoroutineScope()
    val popScale = remember { Animatable(1f) }
    LaunchedEffect(isPopping) {
        if (isPopping) {
            popScale.snapTo(1.10f)
            popScale.animateTo(
                1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }
    val isArchived = item.statusEnum == MemoryStatus.COMPLETED
    val isOverdue = item.isOverdue(nowMillis)
    val ytThumb = remember(item.youtubeUrl) { YouTubeUtils.getThumbnailUrl(item.youtubeUrl) }
    val isYtChannel = remember(item.youtubeUrl) { YouTubeUtils.isYouTubeChannelUrl(item.youtubeUrl) }
    val channelLabel = remember(item.youtubeUrl) { YouTubeUtils.extractChannelDisplayLabel(item.youtubeUrl) }
    val isLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f

    val (catColor, catContainer) = remember(item.category, isLight) {
        when (item.categoryEnum) {
            MemoryCategory.PHOTOS -> Color(0xFFD97706) to if (isLight) Color(0xFFFEF3C7) else Color(0xFF38270D)
            MemoryCategory.WRITINGS -> YtBlue to if (isLight) Color(0xFFE0F2FE) else Color(0xFF0E2942)
            MemoryCategory.REMINDERS -> Color(0xFFDC2626) to if (isLight) Color(0xFFFEE2E2) else Color(0xFF401210)
            MemoryCategory.IDEAS -> Color(0xFFCA8A04) to if (isLight) Color(0xFFFEF9C3) else Color(0xFF362D0C)
            MemoryCategory.YOUTUBE -> YtRed to if (isLight) Color(0xFFFFE4E8) else Color(0xFF3D000D)
            MemoryCategory.PERSONAL -> YtEmerald to if (isLight) Color(0xFFDCFCE7) else Color(0xFF103316)
        }
    }

    val borderColor = if (isOverdue) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    GlassSurface(
        shape = nexusCutShape(11.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        borderColor = borderColor,
        onClick = onCardClick,
        modifier = modifier.absEditable("card.memory", "Memory cards")
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .testTag("memory_card_${item.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Hero Media: User Photo, YouTube Thumbnail, OR YouTube Channel Card
            if (!item.photoUri.isNullOrBlank()) {
                var photoFailed by remember(item.photoUri) { mutableStateOf(false) }
                val imageRequest = remember(item.photoUri, context) {
                    ImageRequest.Builder(context)
                        .data(item.photoUri)
                        .crossfade(false)
                        .build()
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    if (!photoFailed) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            onError = { photoFailed = true },
                            onSuccess = { photoFailed = false },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = "Offline or unavailable image",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            } else if (!ytThumb.isNullOrBlank()) {
                var thumbFailed by remember(ytThumb) { mutableStateOf(false) }
                val thumbRequest = remember(ytThumb, context) {
                    ImageRequest.Builder(context)
                        .data(ytThumb)
                        .crossfade(false)
                        .build()
                }
                // Real orientation: portrait videos get a tall (height-capped) 9:16 frame, landscape 16:9.
                val ytCardRatio = com.example.util.rememberYouTubeAspectRatio(item.youtubeUrl)
                Box(
                    modifier = Modifier.fillMaxWidth().background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .aspectRatio(ytCardRatio)
                            .background(Color.Black)
                            .clickable {
                                item.youtubeUrl?.let { yt ->
                                    if (onOpenYouTube != null) {
                                        onOpenYouTube(yt)
                                    } else {
                                        YouTubeUtils.openExternalUrl(context, yt)
                                    }
                                }
                            }
                    ) {
                        if (!thumbFailed) {
                            AsyncImage(
                                model = thumbRequest,
                                contentDescription = "YouTube thumbnail",
                                contentScale = ContentScale.Crop,
                                onError = { thumbFailed = true },
                                onSuccess = { thumbFailed = false },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF160E26))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BrokenImage,
                                    contentDescription = "YouTube thumbnail unavailable offline",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircle,
                                contentDescription = "Watch video",
                                tint = Color.White,
                                modifier = Modifier.size(44.dp)
                            )
                        }
                    }
                }
            } else if (isYtChannel && !item.youtubeUrl.isNullOrBlank()) {
                Surface(
                    color = if (isLight) Color(0xFFFFF1F2) else Color(0xFF280B10),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val yt = item.youtubeUrl
                            if (onOpenYouTube != null) {
                                onOpenYouTube(yt)
                            } else {
                                YouTubeUtils.openExternalUrl(context, yt)
                            }
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(YtRed),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Subscriptions,
                                contentDescription = "YouTube Channel",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = channelLabel ?: "Starred YouTube Channel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Tap to visit channel on YouTube",
                                style = MaterialTheme.typography.labelSmall,
                                color = YtRed
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Metadata Row: Category Pill + Reminder Status + Archive Bookmark Toggle (No task checkbox!)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = catContainer,
                            shape = nexusCutShape(5.dp)
                        ) {
                            Text(
                                text = item.categoryEnum.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = catColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        if (isArchived) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = nexusCutShape(5.dp)
                            ) {
                                Text(
                                    text = "Archived",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (item.reminderAtMillis != null) {
                            val remLabel = remember(item.reminderAtMillis, nowMillis) {
                                TimeUtils.formatReminderRelative(item.reminderAtMillis, nowMillis)
                            }
                            Surface(
                                color = if (isOverdue) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                shape = nexusCutShape(5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isOverdue) Icons.Rounded.NotificationsActive else Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = remLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            popScope.launch {
                                popScale.snapTo(1.10f)
                                popScale.animateTo(
                                    1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                            onToggleCompleted()
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("toggle_archive_${item.id}")
                    ) {
                        Icon(
                            imageVector = if (isArchived) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isArchived) "Unarchive memory" else "Archive memory",
                            tint = if (isArchived) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Memory Title (never crossed out with task strikethrough)
                Text(
                    text = item.title.ifBlank { "Saved Memory" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Body Writing / Caption
                if (item.content.isNotBlank() && item.content != item.title) {
                    Text(
                        text = item.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Local AI Research / Advice Callout
                if (!item.aiNote.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = nexusCutShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(15.dp)
                            )
                            Text(
                                text = item.aiNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Tags
                if (item.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item.tags.take(4).forEach { tag ->
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Quick Action Footer: Self-Reminder, Google Images, Fact Check, Timer
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MemoryActionChip(
                            icon = Icons.Rounded.NotificationsNone,
                            label = if (item.reminderAtMillis == null) "Remind" else "Edit Time",
                            onClick = onOpenReminderPicker
                        )
                        MemoryActionChip(
                            icon = Icons.Rounded.ImageSearch,
                            label = "Images",
                            onClick = {
                                val query = item.title.ifBlank { item.content }.take(60)
                                WebSearchUtils.openGoogleImages(context, query)
                            }
                        )
                        MemoryActionChip(
                            icon = Icons.AutoMirrored.Rounded.FactCheck,
                            label = "Fact Check",
                            onClick = {
                                val query = item.title.ifBlank { item.content }.take(80)
                                WebSearchUtils.openFactCheck(context, query, searchEngine)
                            }
                        )
                    }

                    IconButton(
                        onClick = onStartTimer,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = "Start recall timer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = nexusCutShape(12.dp),
        modifier = Modifier
            .clip(nexusCutShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
