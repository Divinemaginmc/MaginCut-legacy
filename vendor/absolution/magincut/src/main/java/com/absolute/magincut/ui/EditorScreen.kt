package com.absolute.magincut.ui

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.CropRotate
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.Filter
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerticalAlignCenter
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.PlayerView
import com.absolute.magincut.EditorToolSheet
import com.absolute.magincut.ExportState
import com.absolute.magincut.R
import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.data.ProjectEntity
import com.absolute.magincut.export.ProjectCompositionFactory
import com.absolute.magincut.motion.MotionOverlay
import com.absolute.magincut.motion.MotionPreset
import com.absolute.magincut.motion.TitlePlacement
import com.absolute.magincut.timeline.AspectRatioPreset
import com.absolute.magincut.timeline.buildTimelineSpans
import com.absolute.magincut.timeline.hitAtTimelineUs
import com.absolute.magincut.timeline.totalTimelineDurationUs
import kotlinx.coroutines.delay

@UnstableApi
@Composable
fun EditorScreen(
    project: ProjectEntity,
    clips: List<ClipEntity>,
    overlays: List<OverlayLayerEntity>,
    selectedClipId: String?,
    selectedOverlayId: String?,
    activeSheet: EditorToolSheet,
    busy: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    exportState: ExportState,
    onBack: () -> Unit,
    onRenameProject: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onAddMedia: () -> Unit,
    onPickAudio: () -> Unit,
    onUpdateAudio: (Float?, Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onRemoveAudio: () -> Unit,
    onSelectClip: (String?) -> Unit,
    onSelectOverlay: (String?) -> Unit,
    onOpenSheet: (EditorToolSheet) -> Unit,
    onCloseSheet: () -> Unit,
    onSplit: (Long) -> Unit,
    onFreeze: (Long) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onSetSpeed: (String, Float) -> Unit,
    onSetVolume: (String, Float, Boolean) -> Unit,
    onSetTransform: (String, Float, Boolean, Boolean, Float) -> Unit,
    onSetFilter: (String?, String, Boolean) -> Unit,
    onSetAdjust: (String?, Float, Float, Float, Float, Boolean) -> Unit,
    onSetTransition: (String, String, Long) -> Unit,
    onDuplicateClip: (String) -> Unit,
    onMoveClip: (String, Int) -> Unit,
    onReverseAllClips: () -> Unit,
    onDeleteClip: (String) -> Unit,
    onUpdateCanvas: (AspectRatioPreset?, String?, Long?, Int?, Int?) -> Unit,
    onSaveOverlay: (String?, String, String, MotionPreset, TitlePlacement, Long, Long, Float, Float, Float, Long, Long) -> Unit,
    onDeleteOverlay: (String) -> Unit,
    onExportGallery: () -> Unit,
    onExportSaveAs: () -> Unit,
    onCancelExport: () -> Unit,
    onDismissExport: () -> Unit,
    onShareExported: (Uri) -> Unit
) {
    val context = LocalContext.current
    val spans = remember(clips) { buildTimelineSpans(clips) }
    val totalDurationUs = remember(clips) { totalTimelineDurationUs(clips) }
    val selectedClip = remember(clips, selectedClipId) { clips.firstOrNull { it.id == selectedClipId } }
    val selectedOverlay = remember(overlays, selectedOverlayId) { overlays.firstOrNull { it.id == selectedOverlayId } }

    var playheadUs by remember(project.id) { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var fullscreenPreview by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember(project.name) { mutableStateOf(project.name) }

    val player = remember(project.id) {
        runCatching { CompositionPlayer.Builder(context).build() }.getOrNull()
    }

    DisposableEffect(player) {
        if (player == null) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    playing = false
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playing = false
                playerError = error.localizedMessage ?: "Preview playback error"
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Keep Composition synced with timeline edits
    val compositionKey = remember(project, clips) {
        listOf(
            project.aspectRatio,
            project.canvasMode,
            project.exportFps,
            project.bgAudioUri,
            project.bgAudioVolume,
            project.bgAudioLoop,
            project.bgAudioFadeIn,
            project.bgAudioFadeOut,
            project.muteVideoAudio,
            clips.hashCode()
        )
    }

    LaunchedEffect(player, compositionKey) {
        if (player == null) return@LaunchedEffect
        if (clips.isEmpty()) {
            player.pause()
            player.stop()
            playheadUs = 0L
            playerError = null
            return@LaunchedEffect
        }
        playerError = null
        val targetPlayheadMs = (playheadUs.coerceIn(0L, totalDurationUs) / 1000L)
        runCatching {
            val comp = ProjectCompositionFactory.build(
                project = project,
                clips = clips,
                overlays = emptyList(),
                includeBurnedOverlays = false,
                targetShortEdge = 480
            )
            player.setComposition(comp)
            player.prepare()
            if (targetPlayheadMs > 0L) player.seekTo(targetPlayheadMs)
        }.onFailure { err ->
            playerError = err.message ?: "Could not prepare timeline preview"
        }
    }

    LaunchedEffect(player, playing) {
        while (player != null && playing) {
            playheadUs = (player.currentPosition * 1000L).coerceIn(0L, totalDurationUs)
            delay(50L)
        }
    }

    fun seekToUs(targetUs: Long) {
        val clamped = targetUs.coerceIn(0L, totalDurationUs)
        playheadUs = clamped
        player?.seekTo(clamped / 1000L)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CutColors.EditorBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. Top Studio Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to projects", tint = CutColors.EditorInk)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { renameDraft = project.name; showRenameDialog = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    project.name,
                    color = CutColors.EditorInk,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${AspectRatioPreset.fromId(project.aspectRatio).label} · ${project.exportHeight}p ${project.exportFps}fps",
                    color = CutColors.EditorMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onOpenSheet(EditorToolSheet.FORMAT) },
                color = CutColors.EditorPanelElevated,
                border = BorderStroke(1.dp, CutColors.EditorBorder)
            ) {
                Text(
                    "${project.exportHeight}p",
                    color = CutColors.EditorInk,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { player?.pause(); showExportDialog = true },
                enabled = clips.isNotEmpty() && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = CutColors.Cyan, contentColor = CutColors.EditorBg),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.testTag("export_button").height(38.dp)
            ) {
                Text("Export", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium)
            }
        }

        // 2. Live Preview Stage (with fitted Canvas Aspect Ratio frame + interactive MotionOverlay)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(CutColors.EditorBg)
                .padding(horizontal = if (fullscreenPreview) 4.dp else 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (clips.isEmpty()) {
                Surface(
                    color = CutColors.EditorPanel,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CutColors.EditorBorder)
                ) {
                    Column(
                        Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Timeline is empty", color = CutColors.EditorInk, fontWeight = FontWeight.Bold)
                        Text(
                            "Import videos or photos to begin editing.",
                            color = CutColors.EditorMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(
                            onClick = onAddMedia,
                            colors = ButtonDefaults.buttonColors(containerColor = CutColors.Cyan, contentColor = CutColors.EditorBg)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Add Clips", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val targetRatio = AspectRatioPreset.fromId(project.aspectRatio).aspectFloat ?: (9f / 16f)
                val maxW = maxWidth.value.coerceAtLeast(100f)
                val maxH = maxHeight.value.coerceAtLeast(100f)
                val (frameW, frameH) = if (maxW / maxH > targetRatio) {
                    (maxH * targetRatio) to maxH
                } else {
                    maxW to (maxW / targetRatio)
                }

                Surface(
                    color = Color(project.canvasColorHex),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CutColors.EditorBorder),
                    modifier = Modifier.width(frameW.dp).height(frameH.dp)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (player != null) {
                            AndroidView(
                                factory = { ctx ->
                                    (LayoutInflater.from(ctx).inflate(R.layout.cut_player, null) as PlayerView).apply {
                                        this.player = player
                                        useController = false
                                    }
                                },
                                update = { it.player = player },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        MotionOverlay(
                            layers = overlays,
                            timelineUs = playheadUs,
                            selectedOverlayId = selectedOverlayId,
                            onSelectOverlay = { id ->
                                onSelectOverlay(id)
                                onOpenSheet(EditorToolSheet.TEXT)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (playerError != null) {
                            Box(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.78f)).padding(8.dp)
                            ) {
                                Text(playerError.orEmpty(), color = CutColors.Amber, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // 3. Transport + Undo/Redo Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .background(CutColors.EditorBg)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${formatTimePrecise(playheadUs / 1000L)} / ${formatTimePrecise(totalDurationUs / 1000L)}",
                color = CutColors.EditorInk,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    player?.let { p ->
                        if (p.isPlaying) {
                            p.pause()
                        } else {
                            if (p.playbackState == Player.STATE_ENDED || playheadUs >= totalDurationUs - 80_000L) {
                                seekToUs(0L)
                            }
                            p.play()
                        }
                    }
                },
                enabled = player != null && clips.isNotEmpty(),
                modifier = Modifier.testTag("play_pause_button").minimumInteractiveComponentSize()
            ) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = if (clips.isEmpty()) CutColors.EditorMuted else Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) Color.White else CutColors.EditorBorder,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(38.dp)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) Color.White else CutColors.EditorBorder,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { fullscreenPreview = !fullscreenPreview }, modifier = Modifier.size(38.dp)) {
                    Icon(
                        if (fullscreenPreview) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                        contentDescription = "Toggle expanded preview",
                        tint = CutColors.EditorMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 4. Multi-Track Timeline (hidden when fullscreen preview is expanded)
        if (!fullscreenPreview) {
            MultiTrackTimeline(
                project = project,
                spans = spans,
                overlays = overlays,
                totalDurationUs = totalDurationUs,
                playheadUs = playheadUs,
                selectedClipId = selectedClipId,
                selectedOverlayId = selectedOverlayId,
                busy = busy,
                onSeekUs = ::seekToUs,
                onSelectClip = onSelectClip,
                onSelectOverlay = onSelectOverlay,
                onOpenTransition = { clipId ->
                    onSelectClip(clipId)
                    onOpenSheet(EditorToolSheet.TRANSITION)
                },
                onOpenAudio = { onOpenSheet(EditorToolSheet.AUDIO) },
                onAddMedia = onAddMedia
            )
        }

        // 5. Active Tool Sheet (Slides inline cleanly above the bottom action dock)
        ActiveToolPanel(
            sheet = activeSheet,
            project = project,
            selectedClip = selectedClip,
            overlays = overlays,
            selectedOverlay = selectedOverlay,
            totalDurationUs = totalDurationUs,
            playheadUs = playheadUs,
            onDismiss = onCloseSheet,
            onPickAudio = onPickAudio,
            onUpdateAudio = onUpdateAudio,
            onRemoveAudio = onRemoveAudio,
            onSaveOverlay = onSaveOverlay,
            onDeleteOverlay = onDeleteOverlay,
            onSelectOverlay = onSelectOverlay,
            onSetFilter = onSetFilter,
            onSetAdjust = onSetAdjust,
            onSetSpeed = onSetSpeed,
            onTrimClip = onTrimClip,
            onSetVolume = onSetVolume,
            onSetTransform = onSetTransform,
            onSetTransition = onSetTransition,
            onUpdateCanvas = onUpdateCanvas
        )

        // 6. CapCut Contextual Bottom Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .background(CutColors.EditorBg)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedClip != null) {
                ToolButton(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Back", true) {
                    onCloseSheet()
                    onSelectClip(null)
                }
                val canSplit = hitAtTimelineUs(spans, playheadUs)?.clip?.id == selectedClip.id
                ToolButton(Icons.Outlined.ContentCut, "Split", canSplit && !busy, tag = "split_tool") {
                    onSplit(playheadUs)
                }
                ToolButton(Icons.Outlined.VerticalAlignCenter, "Trim", !busy) { onOpenSheet(EditorToolSheet.TRIM) }
                ToolButton(Icons.Outlined.Speed, "Speed", !busy) { onOpenSheet(EditorToolSheet.SPEED) }
                ToolButton(Icons.AutoMirrored.Outlined.VolumeUp, "Volume", selectedClip.mediaType != "IMAGE") { onOpenSheet(EditorToolSheet.VOLUME) }
                ToolButton(Icons.Outlined.Filter, "Filters", !busy) { onOpenSheet(EditorToolSheet.FILTER) }
                ToolButton(Icons.Outlined.Tune, "Adjust", !busy) { onOpenSheet(EditorToolSheet.ADJUST) }
                ToolButton(Icons.Outlined.CropRotate, "Transform", !busy) { onOpenSheet(EditorToolSheet.TRANSFORM) }
                ToolButton(Icons.Rounded.AutoAwesomeMotion, "Transition", !busy) { onOpenSheet(EditorToolSheet.TRANSITION) }
                ToolButton(Icons.Outlined.AcUnit, "Freeze", canSplit && !busy) { onFreeze(playheadUs) }
                ToolButton(Icons.Outlined.ContentCopy, "Duplicate", !busy) { onDuplicateClip(selectedClip.id) }
                ToolButton(Icons.Outlined.ChevronLeft, "Move Left", selectedClip.position > 0 && !busy) { onMoveClip(selectedClip.id, -1) }
                ToolButton(Icons.Outlined.ChevronRight, "Move Right", selectedClip.position < clips.lastIndex && !busy) { onMoveClip(selectedClip.id, 1) }
                ToolButton(Icons.Outlined.DeleteOutline, "Delete", !busy, tint = CutColors.Crimson) { onDeleteClip(selectedClip.id) }
            } else {
                ToolButton(Icons.Outlined.ContentCut, "Edit", clips.isNotEmpty() && !busy) {
                    val target = hitAtTimelineUs(spans, playheadUs)?.clip ?: clips.firstOrNull()
                    if (target != null) onSelectClip(target.id)
                }
                ToolButton(Icons.Outlined.GraphicEq, "Audio", !busy) { onOpenSheet(EditorToolSheet.AUDIO) }
                ToolButton(Icons.Outlined.TextFields, "Text", clips.isNotEmpty()) { onOpenSheet(EditorToolSheet.TEXT) }
                ToolButton(Icons.Outlined.EmojiEmotions, "Stickers", clips.isNotEmpty()) { onOpenSheet(EditorToolSheet.STICKER) }
                ToolButton(Icons.Outlined.Filter, "Filters", clips.isNotEmpty()) { onOpenSheet(EditorToolSheet.FILTER) }
                ToolButton(Icons.Outlined.Tune, "Adjust", clips.isNotEmpty()) { onOpenSheet(EditorToolSheet.ADJUST) }
                ToolButton(Icons.Outlined.AspectRatio, "Format", !busy) { onOpenSheet(EditorToolSheet.FORMAT) }
                ToolButton(Icons.Outlined.Palette, "Canvas", !busy) { onOpenSheet(EditorToolSheet.CANVAS) }
                ToolButton(Icons.Outlined.SwapHoriz, "Reverse", clips.size > 1 && !busy) { onReverseAllClips() }
                ToolButton(Icons.Outlined.Add, "Add Clip", !busy) { onAddMedia() }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onRenameProject(renameDraft); showRenameDialog = false },
                    enabled = renameDraft.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showExportDialog || exportState.running || exportState.outcome != null || exportState.error != null) {
        ExportModalDialog(
            project = project,
            clipCount = clips.size,
            overlayCount = overlays.size,
            exportState = exportState,
            onExportGallery = { showExportDialog = false; onExportGallery() },
            onExportSaveAs = { showExportDialog = false; onExportSaveAs() },
            onCancel = onCancelExport,
            onDismiss = { showExportDialog = false; onDismissExport() },
            onShare = onShareExported
        )
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tint: Color = Color.White,
    tag: String? = null,
    onClick: () -> Unit
) {
    val mod = Modifier
        .widthIn(min = 66.dp)
        .fillMaxHeight()
        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
        .clip(RoundedCornerShape(10.dp))
        .clickable(enabled = enabled, onClick = onClick)
        .padding(horizontal = 10.dp)
    Column(
        modifier = mod,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val c = if (enabled) tint else CutColors.EditorBorder
        Icon(icon, contentDescription = label, tint = c, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun ExportModalDialog(
    project: ProjectEntity,
    clipCount: Int,
    overlayCount: Int,
    exportState: ExportState,
    onExportGallery: () -> Unit,
    onExportSaveAs: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onShare: (Uri) -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!exportState.running) onDismiss() },
        title = {
            Text(
                when {
                    exportState.running -> "Exporting MP4..."
                    exportState.outcome != null -> "Export Complete"
                    exportState.error != null -> "Export Issue"
                    else -> "Export Video"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    exportState.running -> {
                        val p = exportState.progress
                        if (p != null) {
                            LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
                            Text("Rendering ${project.exportHeight}p H.264/AAC... $p%")
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Finalizing video tracks and overlays...")
                        }
                        Text("Keep Magin Cut open while rendering.", style = MaterialTheme.typography.bodySmall)
                    }
                    exportState.outcome != null -> {
                        Text(exportState.outcome.displayLabel)
                        Text(
                            "Includes all $clipCount clip${if (clipCount == 1) "" else "s"}, filters, transitions, music, and $overlayCount burned-in overlay${if (overlayCount == 1) "" else "s"}.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    exportState.error != null -> {
                        Text(exportState.error, color = CutColors.Crimson)
                    }
                    else -> {
                        val ratio = AspectRatioPreset.fromId(project.aspectRatio).label
                        Text("Settings: ${project.exportHeight}p · ${project.exportFps}fps · $ratio")
                        Text(
                            "Ready to render $clipCount clip${if (clipCount == 1) "" else "s"}" +
                                (if (overlayCount > 0) " + $overlayCount text/sticker layer${if (overlayCount == 1) "" else "s"}" else "") +
                                (if (!project.bgAudioUri.isNullOrBlank()) " + music track" else "") + ".",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                exportState.running -> TextButton(onClick = onCancel) { Text("Cancel", color = CutColors.Crimson) }
                exportState.outcome != null -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onShare(exportState.outcome.uri) }) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                        Button(onClick = onDismiss) { Text("Done") }
                    }
                }
                exportState.error != null -> TextButton(onClick = onDismiss) { Text("Close") }
                else -> {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onExportGallery,
                            colors = ButtonDefaults.buttonColors(containerColor = CutColors.Cyan, contentColor = CutColors.EditorBg)
                        ) { Text("Save to Movies", fontWeight = FontWeight.Bold) }
                        TextButton(onClick = onExportSaveAs) { Text("Save As...") }
                    }
                }
            }
        },
        dismissButton = if (!exportState.running && exportState.outcome == null && exportState.error == null) {
            { TextButton(onClick = onDismiss) { Text("Cancel") } }
        } else null
    )
}
