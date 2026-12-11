package com.absolute.magincut.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.data.ProjectEntity
import com.absolute.magincut.timeline.ClipTimelineSpan
import com.absolute.magincut.timeline.FilterPreset
import com.absolute.magincut.timeline.StickerPreset
import com.absolute.magincut.timeline.TransitionPreset
import kotlin.math.roundToInt

/**
 * Multi-track timeline panel:
 *  - Global scrub slider + time ruler + zoom control
 *  - Main Video/Photo track with clip duration widths, trim edge badges, speed/filter pills & Transition buttons between cuts
 *  - Dedicated Text & Stickers overlay track lane
 *  - Dedicated Background Music / Audio lane
 */
@Composable
fun MultiTrackTimeline(
    project: ProjectEntity,
    spans: List<ClipTimelineSpan>,
    overlays: List<OverlayLayerEntity>,
    totalDurationUs: Long,
    playheadUs: Long,
    selectedClipId: String?,
    selectedOverlayId: String?,
    busy: Boolean,
    onSeekUs: (Long) -> Unit,
    onSelectClip: (String?) -> Unit,
    onSelectOverlay: (String?) -> Unit,
    onOpenTransition: (String) -> Unit,
    onOpenAudio: () -> Unit,
    onAddMedia: () -> Unit
) {
    var dpPerSec by remember { mutableFloatStateOf(26f) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeTotalUs = totalDurationUs.coerceAtLeast(1_000_000L)
    val timelineTotalWidthDp = ((safeTotalUs / 1_000_000f) * dpPerSec).coerceAtLeast(180f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CutColors.EditorPanel)
            .padding(top = 4.dp, bottom = 6.dp)
    ) {
        // Scrubber Slider + Timeline Zoom Row
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "PLAYHEAD",
                color = CutColors.EditorMuted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(8.dp))
            Slider(
                value = if (dragging) dragFraction else (playheadUs.toFloat() / safeTotalUs).coerceIn(0f, 1f),
                onValueChange = { dragging = true; dragFraction = it },
                onValueChangeFinished = {
                    val targetUs = (dragFraction * safeTotalUs).toLong().coerceIn(0L, safeTotalUs)
                    dragging = false
                    onSeekUs(targetUs)
                },
                enabled = spans.isNotEmpty(),
                colors = SliderDefaults.colors(
                    thumbColor = CutColors.Cyan,
                    activeTrackColor = CutColors.Cyan,
                    inactiveTrackColor = CutColors.EditorBorder
                ),
                modifier = Modifier.weight(1f).height(30.dp)
            )
            IconButton(
                onClick = { dpPerSec = (dpPerSec - 6f).coerceAtLeast(12f) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out timeline", tint = CutColors.EditorMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = { dpPerSec = (dpPerSec + 6f).coerceAtLeast(12f).coerceAtMost(64f) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in timeline", tint = CutColors.EditorMuted, modifier = Modifier.size(18.dp))
            }
        }

        // Scrollable Multi-Track Canvas
        val hScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(hScroll)
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Time Ruler ticks
            Row(
                modifier = Modifier.width(timelineTotalWidthDp.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val totalSec = (safeTotalUs / 1_000_000L).coerceAtLeast(1L)
                val step = when {
                    totalSec <= 12 -> 2L
                    totalSec <= 40 -> 5L
                    else -> 10L
                }
                var t = 0L
                while (t <= totalSec) {
                    Text(
                        formatTimeShort(t * 1000L),
                        color = CutColors.EditorMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                    t += step
                }
            }

            // Track 1: Main Video / Photo Sequence
            Row(
                modifier = Modifier.height(66.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                spans.forEachIndexed { index, span ->
                    val clip = span.clip
                    val isSelected = clip.id == selectedClipId
                    val isActiveAtPlayhead = playheadUs >= span.startUs && playheadUs < span.endUs
                    val widthDp = ((span.durationUs / 1_000_000f) * dpPerSec).coerceIn(76f, 260f)

                    if (index > 0) {
                        val trans = TransitionPreset.fromId(clip.transitionIn)
                        Surface(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .clickable { onOpenTransition(clip.id) },
                            color = if (trans != TransitionPreset.NONE) CutColors.Cyan else CutColors.EditorPanelElevated,
                            border = BorderStroke(1.dp, CutColors.EditorBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.AutoAwesomeMotion,
                                    contentDescription = "Clip transition",
                                    tint = if (trans != TransitionPreset.NONE) CutColors.EditorBg else CutColors.EditorInk,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(widthDp.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CutColors.EditorPanelElevated)
                            .border(
                                width = if (isSelected) 2.5.dp else if (isActiveAtPlayhead) 1.dp else 0.5.dp,
                                color = when {
                                    isSelected -> CutColors.Cyan
                                    isActiveAtPlayhead -> Color.White.copy(alpha = 0.65f)
                                    else -> CutColors.EditorBorder
                                },
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                onSelectClip(if (isSelected) null else clip.id)
                                onSeekUs(span.startUs)
                            }
                    ) {
                        ProjectThumbnail(
                            uriString = clip.uri,
                            mediaType = clip.mediaType,
                            inUs = clip.inUs,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Playhead progress indicator line within active clip
                        if (isActiveAtPlayhead && span.durationUs > 0L) {
                            val localFrac = ((playheadUs - span.startUs).toFloat() / span.durationUs).coerceIn(0f, 1f)
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .fillMaxWidth(localFrac)
                                    .height(3.dp)
                                    .background(CutColors.Cyan)
                            )
                        }
                        // Bottom metadata chip inside clip card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(Color.Black.copy(alpha = 0.68f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                formatTimePrecise(span.durationUs / 1000L),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (clip.speed != 1.0f) {
                                Text(
                                    "${((clip.speed * 100f).roundToInt() / 100f)}x",
                                    color = CutColors.Cyan,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (clip.muted || project.muteVideoAudio) {
                                Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = null, tint = CutColors.Amber, modifier = Modifier.size(11.dp))
                            }
                            val f = FilterPreset.fromId(clip.filterPreset)
                            if (f != FilterPreset.NONE) {
                                Text(
                                    f.label,
                                    color = CutColors.Amber,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Append "+" Media Card
                Surface(
                    modifier = Modifier
                        .width(56.dp)
                        .fillMaxHeight()
                        .testTag("timeline_add_media")
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !busy, onClick = onAddMedia),
                    color = CutColors.EditorPanelElevated,
                    border = BorderStroke(1.dp, CutColors.EditorBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add clip", tint = Color.White)
                    }
                }
            }

            // Track 2: Text & Stickers Overlay Lane
            if (overlays.isNotEmpty()) {
                Row(
                    modifier = Modifier.height(26.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Layers, contentDescription = null, tint = CutColors.EditorMuted, modifier = Modifier.size(14.dp))
                    overlays.forEach { layer ->
                        val selected = layer.id == selectedOverlayId
                        val isSticker = layer.kind == "STICKER"
                        val label = if (isSticker) {
                            StickerPreset.fromId(layer.text)?.badgeText ?: layer.text
                        } else {
                            layer.text
                        }
                        val accent = if (isSticker) CutColors.Amber else CutColors.Violet
                        Surface(
                            modifier = Modifier
                                .height(24.dp)
                                .widthInRange(minDp = 76f, maxDp = 170f, durationUs = layer.endUs - layer.startUs, dpPerSec = dpPerSec)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    onSelectOverlay(layer.id)
                                    onSeekUs(layer.startUs)
                                },
                            color = accent.copy(alpha = if (selected) 0.42f else 0.22f),
                            border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) CutColors.Cyan else accent)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    label,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Track 3: Audio / Music Track Lane
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .width(timelineTotalWidthDp.dp.coerceAtLeast(220.dp))
                    .height(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenAudio),
                color = if (!project.bgAudioUri.isNullOrBlank()) CutColors.Emerald.copy(alpha = 0.20f) else CutColors.EditorPanelElevated,
                border = BorderStroke(
                    1.dp,
                    if (!project.bgAudioUri.isNullOrBlank()) CutColors.Emerald.copy(alpha = 0.7f) else CutColors.EditorBorder
                )
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.GraphicEq,
                        contentDescription = "Audio track",
                        tint = if (!project.bgAudioUri.isNullOrBlank()) CutColors.Emerald else CutColors.EditorMuted,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (!project.bgAudioUri.isNullOrBlank()) {
                            "${project.bgAudioName ?: "Music"} · ${(project.bgAudioVolume * 100).roundToInt()}%" +
                                if (project.bgAudioLoop) " · Loop" else ""
                        } else {
                            "+ Add background music"
                        },
                        color = if (!project.bgAudioUri.isNullOrBlank()) Color.White else CutColors.EditorMuted,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun Modifier.widthInRange(minDp: Float, maxDp: Float, durationUs: Long, dpPerSec: Float): Modifier {
    val w = ((durationUs / 1_000_000f) * dpPerSec).coerceIn(minDp, maxDp)
    return this.width(w.dp)
}
