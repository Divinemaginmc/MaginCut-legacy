package com.absolute.magincut.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.absolute.magincut.EditorToolSheet
import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.data.OverlayLayerEntity
import com.absolute.magincut.data.ProjectEntity
import com.absolute.magincut.motion.MotionPreset
import com.absolute.magincut.motion.TitlePlacement
import com.absolute.magincut.timeline.AspectRatioPreset
import com.absolute.magincut.timeline.FilterPreset
import com.absolute.magincut.timeline.StickerPreset
import com.absolute.magincut.timeline.TransitionPreset
import kotlin.math.roundToInt

/**
 * Compact dark studio tool panel rendered above the bottom toolbar whenever the user opens
 * a CapCut tool (Audio, Text, Stickers, Filters, Adjust, Speed, Trim, Transform, Format, Canvas, Transition, Volume).
 */
@Composable
fun ActiveToolPanel(
    sheet: EditorToolSheet,
    project: ProjectEntity,
    selectedClip: ClipEntity?,
    overlays: List<OverlayLayerEntity>,
    selectedOverlay: OverlayLayerEntity?,
    totalDurationUs: Long,
    playheadUs: Long,
    onDismiss: () -> Unit,
    onPickAudio: () -> Unit,
    onUpdateAudio: (Float?, Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onRemoveAudio: () -> Unit,
    onSaveOverlay: (
        layerId: String?,
        kind: String,
        text: String,
        preset: MotionPreset,
        placement: TitlePlacement,
        colorHex: Long,
        bgColorHex: Long,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        startUs: Long,
        endUs: Long
    ) -> Unit,
    onDeleteOverlay: (String) -> Unit,
    onSelectOverlay: (String?) -> Unit,
    onSetFilter: (String?, String, Boolean) -> Unit,
    onSetAdjust: (String?, Float, Float, Float, Float, Boolean) -> Unit,
    onSetSpeed: (String, Float) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onSetVolume: (String, Float, Boolean) -> Unit,
    onSetTransform: (String, Float, Boolean, Boolean, Float) -> Unit,
    onSetTransition: (String, String, Long) -> Unit,
    onUpdateCanvas: (AspectRatioPreset?, String?, Long?, Int?, Int?) -> Unit
) {
    if (sheet == EditorToolSheet.NONE) return

    Surface(
        color = CutColors.EditorPanelElevated,
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        border = BorderStroke(1.dp, CutColors.EditorBorder),
        modifier = Modifier.fillMaxWidth().heightIn(max = 310.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    sheetTitle(sheet),
                    color = CutColors.EditorInk,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close tool", tint = CutColors.EditorMuted)
                }
            }

            when (sheet) {
                EditorToolSheet.AUDIO -> AudioSheet(
                    project = project,
                    onPickAudio = onPickAudio,
                    onUpdateAudio = onUpdateAudio,
                    onRemoveAudio = onRemoveAudio
                )
                EditorToolSheet.TEXT -> TextOverlaySheet(
                    overlays = overlays.filter { it.kind == "TEXT" },
                    selectedOverlay = selectedOverlay?.takeIf { it.kind == "TEXT" },
                    totalDurationUs = totalDurationUs,
                    playheadUs = playheadUs,
                    onSelectOverlay = onSelectOverlay,
                    onSaveOverlay = onSaveOverlay,
                    onDeleteOverlay = onDeleteOverlay,
                    onDone = onDismiss
                )
                EditorToolSheet.STICKER -> StickerSheet(
                    overlays = overlays.filter { it.kind == "STICKER" },
                    totalDurationUs = totalDurationUs,
                    playheadUs = playheadUs,
                    onSaveSticker = { sticker, placement, scale ->
                        val safeTotal = totalDurationUs.coerceAtLeast(1_000_000L)
                        val start = playheadUs.coerceIn(0L, (safeTotal - 400_000L).coerceAtLeast(0L))
                        val end = (start + 3_000_000L).coerceAtMost(safeTotal)
                        onSaveOverlay(
                            null, "STICKER", sticker.id, MotionPreset.POP, placement,
                            sticker.accentHex, sticker.bgHex, scale, 0f, 0f, start, end
                        )
                    },
                    onDeleteOverlay = onDeleteOverlay
                )
                EditorToolSheet.FILTER -> FilterSheet(
                    selectedClip = selectedClip,
                    onApply = { filterId, applyAll ->
                        onSetFilter(selectedClip?.id, filterId, applyAll)
                    }
                )
                EditorToolSheet.ADJUST -> AdjustSheet(
                    selectedClip = selectedClip,
                    onApply = { b, c, s, w, all ->
                        onSetAdjust(selectedClip?.id, b, c, s, w, all)
                    }
                )
                EditorToolSheet.SPEED -> selectedClip?.let { clip ->
                    SpeedSheet(clip = clip, onSetSpeed = { onSetSpeed(clip.id, it) })
                }
                EditorToolSheet.TRIM -> selectedClip?.let { clip ->
                    TrimSheet(clip = clip, onTrim = { i, o -> onTrimClip(clip.id, i, o) })
                }
                EditorToolSheet.VOLUME -> selectedClip?.let { clip ->
                    ClipVolumeSheet(clip = clip, onUpdate = { v, m -> onSetVolume(clip.id, v, m) })
                }
                EditorToolSheet.TRANSFORM -> selectedClip?.let { clip ->
                    TransformSheet(
                        clip = clip,
                        onApply = { rot, fh, fv, z -> onSetTransform(clip.id, rot, fh, fv, z) }
                    )
                }
                EditorToolSheet.TRANSITION -> selectedClip?.let { clip ->
                    TransitionSheet(
                        clip = clip,
                        onApply = { trans, dur -> onSetTransition(clip.id, trans, dur) }
                    )
                }
                EditorToolSheet.FORMAT -> FormatSheet(
                    project = project,
                    onSelectRatio = { onUpdateCanvas(it, null, null, null, null) },
                    onSelectResolution = { h, fps -> onUpdateCanvas(null, null, null, h, fps) }
                )
                EditorToolSheet.CANVAS -> CanvasSheet(
                    project = project,
                    onUpdateMode = { onUpdateCanvas(null, it, null, null, null) },
                    onUpdateColor = { onUpdateCanvas(null, null, it, null, null) }
                )
                EditorToolSheet.NONE -> Unit
            }
        }
    }
}

private fun sheetTitle(sheet: EditorToolSheet): String = when (sheet) {
    EditorToolSheet.AUDIO -> "Audio & Music Mix"
    EditorToolSheet.TEXT -> "Motion Titles & Captions"
    EditorToolSheet.STICKER -> "Stickers & Badges"
    EditorToolSheet.FILTER -> "Color Filters"
    EditorToolSheet.ADJUST -> "Color Adjustments"
    EditorToolSheet.FORMAT -> "Aspect Ratio & Export Quality"
    EditorToolSheet.CANVAS -> "Canvas Framing & Backdrop"
    EditorToolSheet.SPEED -> "Clip Speed"
    EditorToolSheet.TRIM -> "Trim Clip"
    EditorToolSheet.TRANSFORM -> "Rotate, Flip & Zoom"
    EditorToolSheet.TRANSITION -> "Clip Transition In"
    EditorToolSheet.VOLUME -> "Clip Audio"
    EditorToolSheet.NONE -> ""
}

@Composable
private fun AudioSheet(
    project: ProjectEntity,
    onPickAudio: () -> Unit,
    onUpdateAudio: (Float?, Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onRemoveAudio: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Mute original clip audio", color = CutColors.EditorInk, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Switch(
            checked = project.muteVideoAudio,
            onCheckedChange = { onUpdateAudio(null, null, null, null, it) }
        )
    }
    HorizontalDivider(color = CutColors.EditorBorder)
    if (project.bgAudioUri.isNullOrBlank()) {
        Button(
            onClick = onPickAudio,
            colors = ButtonDefaults.buttonColors(containerColor = CutColors.Cyan, contentColor = CutColors.EditorBg),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.MusicNote, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Import Music / Sound File", fontWeight = FontWeight.Bold)
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = CutColors.Emerald)
            Text(project.bgAudioName ?: "Music", color = CutColors.EditorInk, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onPickAudio) { Text("Change", color = CutColors.Cyan) }
            IconButton(onClick = onRemoveAudio) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove music", tint = CutColors.Crimson)
            }
        }
        var vol by remember(project.bgAudioVolume) { mutableFloatStateOf(project.bgAudioVolume) }
        Text("Music volume: ${(vol * 100).roundToInt()}%", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
        Slider(
            value = vol,
            onValueChange = { vol = it },
            onValueChangeFinished = { onUpdateAudio(vol, null, null, null, null) },
            valueRange = 0f..1.8f,
            colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = project.bgAudioLoop,
                onClick = { onUpdateAudio(null, !project.bgAudioLoop, null, null, null) },
                label = { Text("Loop track") }
            )
            FilterChip(
                selected = project.bgAudioFadeIn,
                onClick = { onUpdateAudio(null, null, !project.bgAudioFadeIn, null, null) },
                label = { Text("Fade in") }
            )
            FilterChip(
                selected = project.bgAudioFadeOut,
                onClick = { onUpdateAudio(null, null, null, !project.bgAudioFadeOut, null) },
                label = { Text("Fade out") }
            )
        }
    }
}

@Composable
private fun TextOverlaySheet(
    overlays: List<OverlayLayerEntity>,
    selectedOverlay: OverlayLayerEntity?,
    totalDurationUs: Long,
    playheadUs: Long,
    onSelectOverlay: (String?) -> Unit,
    onSaveOverlay: (String?, String, String, MotionPreset, TitlePlacement, Long, Long, Float, Float, Float, Long, Long) -> Unit,
    onDeleteOverlay: (String) -> Unit,
    onDone: () -> Unit
) {
    val safeTotal = totalDurationUs.coerceAtLeast(1_000_000L)
    var editingId by remember(selectedOverlay?.id) { mutableStateOf(selectedOverlay?.id) }
    var text by remember(selectedOverlay?.id) { mutableStateOf(selectedOverlay?.text ?: "") }
    var preset by remember(selectedOverlay?.id) { mutableStateOf(MotionPreset.fromId(selectedOverlay?.preset)) }
    var placement by remember(selectedOverlay?.id) { mutableStateOf(TitlePlacement.fromId(selectedOverlay?.placement)) }
    var colorHex by remember(selectedOverlay?.id) { mutableLongStateOf(selectedOverlay?.colorHex ?: 0xFFFFFFFFL) }
    var bgHex by remember(selectedOverlay?.id) { mutableLongStateOf(selectedOverlay?.bgColorHex ?: 0x80000000L) }
    var scale by remember(selectedOverlay?.id) { mutableFloatStateOf(selectedOverlay?.scale ?: 1.0f) }
    var startMs by remember(selectedOverlay?.id, playheadUs) {
        mutableFloatStateOf(((selectedOverlay?.startUs ?: playheadUs).coerceIn(0L, safeTotal - 300_000L) / 1000L).toFloat())
    }
    var endMs by remember(selectedOverlay?.id, playheadUs) {
        val defaultEnd = ((selectedOverlay?.endUs ?: (playheadUs + 3_000_000L)).coerceAtMost(safeTotal) / 1000L).toFloat()
        mutableFloatStateOf(maxOf(defaultEnd, startMs + 400f))
    }

    if (overlays.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            overlays.forEach { layer ->
                FilterChip(
                    selected = layer.id == editingId,
                    onClick = { onSelectOverlay(layer.id) },
                    label = { Text(layer.text.take(16)) }
                )
            }
            OutlinedButton(
                onClick = {
                    onSelectOverlay(null)
                    editingId = null
                    text = ""
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) { Text("+ New") }
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { if (it.length <= 160) text = it },
        placeholder = { Text("Enter caption or title") },
        singleLine = false,
        maxLines = 2,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = CutColors.Cyan,
            unfocusedBorderColor = CutColors.EditorBorder
        ),
        modifier = Modifier.fillMaxWidth()
    )

    Text("Animation", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MotionPreset.entries.forEach { p ->
            FilterChip(selected = preset == p, onClick = { preset = p }, label = { Text(p.label) })
        }
    }

    Text("Position & Color", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TitlePlacement.entries.forEach { pos ->
            FilterChip(selected = placement == pos, onClick = { placement = pos }, label = { Text(pos.label) })
        }
        Spacer(Modifier.weight(1f))
        listOf(0xFFFFFFFFL, 0xFF00CAE0L, 0xFFCCFF73L, 0xFFFACC15L, 0xFFEF4444L).forEach { c ->
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(if (colorHex == c) 2.dp else 1.dp, if (colorHex == c) CutColors.Cyan else Color.DarkGray, CircleShape)
                    .clickable { colorHex = c }
            )
        }
    }

    val totalMs = (safeTotal / 1000L).toFloat().coerceAtLeast(1000f)
    Text(
        "Timing: ${formatTimePrecise(startMs.toLong())} – ${formatTimePrecise(endMs.toLong())} · Scale ${(scale * 100).roundToInt()}%",
        color = CutColors.EditorMuted,
        style = MaterialTheme.typography.labelSmall
    )
    RangeSlider(
        value = startMs.coerceIn(0f, totalMs - 300f)..endMs.coerceIn(startMs + 300f, totalMs),
        onValueChange = { r -> startMs = r.start; endMs = r.endInclusive },
        valueRange = 0f..totalMs,
        colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
    )
    Slider(
        value = scale,
        onValueChange = { scale = it },
        valueRange = 0.6f..2.0f,
        colors = SliderDefaults.colors(thumbColor = CutColors.Amber, activeTrackColor = CutColors.Amber)
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (editingId != null) {
            OutlinedButton(onClick = { onDeleteOverlay(editingId!!); editingId = null }) {
                Text("Delete", color = CutColors.Crimson)
            }
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = {
                onSaveOverlay(
                    editingId, "TEXT", text, preset, placement, colorHex, bgHex, scale,
                    selectedOverlay?.offsetX ?: 0f, selectedOverlay?.offsetY ?: 0f,
                    (startMs * 1000f).toLong(), (endMs * 1000f).toLong()
                )
                onDone()
            },
            enabled = text.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = CutColors.Cyan, contentColor = CutColors.EditorBg)
        ) { Text(if (editingId == null) "Add Title" else "Update Title", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun StickerSheet(
    overlays: List<OverlayLayerEntity>,
    totalDurationUs: Long,
    playheadUs: Long,
    onSaveSticker: (StickerPreset, TitlePlacement, Float) -> Unit,
    onDeleteOverlay: (String) -> Unit
) {
    var placement by remember { mutableStateOf(TitlePlacement.TOP) }
    var scale by remember { mutableFloatStateOf(1.0f) }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TitlePlacement.entries.forEach { pos ->
            FilterChip(selected = placement == pos, onClick = { placement = pos }, label = { Text(pos.label) })
        }
    }
    Text("Tap any badge to drop it at ${formatTimePrecise(playheadUs / 1000L)}", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StickerPreset.entries.forEach { st ->
            Surface(
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onSaveSticker(st, placement, scale) },
                color = Color(st.bgHex),
                border = BorderStroke(1.dp, Color(st.accentHex).copy(alpha = 0.55f))
            ) {
                Text(
                    st.badgeText,
                    color = Color(st.accentHex),
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
    }
    if (overlays.isNotEmpty()) {
        Text("Active stickers (tap to remove)", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            overlays.forEach { layer ->
                val st = StickerPreset.fromId(layer.text)
                FilterChip(
                    selected = true,
                    onClick = { onDeleteOverlay(layer.id) },
                    label = { Text("${st?.label ?: layer.text} ✕") }
                )
            }
        }
    }
}

@Composable
private fun FilterSheet(
    selectedClip: ClipEntity?,
    onApply: (String, Boolean) -> Unit
) {
    var applyAll by remember { mutableStateOf(selectedClip == null) }
    val active = selectedClip?.filterPreset ?: FilterPreset.NONE.id
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Apply to all clips", color = CutColors.EditorInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = applyAll, onCheckedChange = { applyAll = it })
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterPreset.entries.forEach { f ->
            val isSelected = active == f.id
            Column(
                modifier = Modifier
                    .width(70.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CutColors.EditorPanel)
                    .border(if (isSelected) 2.dp else 1.dp, if (isSelected) CutColors.Cyan else CutColors.EditorBorder, RoundedCornerShape(10.dp))
                    .clickable { onApply(f.id, applyAll) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(Color(f.swatchHex)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(f.label, color = Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun AdjustSheet(
    selectedClip: ClipEntity?,
    onApply: (Float, Float, Float, Float, Boolean) -> Unit
) {
    var brightness by remember(selectedClip?.id) { mutableFloatStateOf(selectedClip?.brightness ?: 0f) }
    var contrast by remember(selectedClip?.id) { mutableFloatStateOf(selectedClip?.contrast ?: 0f) }
    var saturation by remember(selectedClip?.id) { mutableFloatStateOf(selectedClip?.saturation ?: 0f) }
    var warmth by remember(selectedClip?.id) { mutableFloatStateOf(selectedClip?.warmth ?: 0f) }
    var applyAll by remember { mutableStateOf(selectedClip == null) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Apply to all clips", color = CutColors.EditorInk, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = applyAll, onCheckedChange = { applyAll = it })
        TextButton(onClick = {
            brightness = 0f; contrast = 0f; saturation = 0f; warmth = 0f
            onApply(0f, 0f, 0f, 0f, applyAll)
        }) { Text("Reset", color = CutColors.Cyan) }
    }
    AdjustSlider("Brightness", brightness, -0.45f..0.45f, { brightness = it }) { onApply(brightness, contrast, saturation, warmth, applyAll) }
    AdjustSlider("Contrast", contrast, -0.45f..0.45f, { contrast = it }) { onApply(brightness, contrast, saturation, warmth, applyAll) }
    AdjustSlider("Saturation", saturation, -0.9f..0.9f, { saturation = it }) { onApply(brightness, contrast, saturation, warmth, applyAll) }
    AdjustSlider("Warmth", warmth, -0.45f..0.45f, { warmth = it }) { onApply(brightness, contrast, saturation, warmth, applyAll) }
}

@Composable
private fun AdjustSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(74.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onCommit,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan),
            modifier = Modifier.weight(1f).height(28.dp)
        )
        Text("${(value * 100).roundToInt()}", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
    }
}

@Composable
private fun SpeedSheet(clip: ClipEntity, onSetSpeed: (Float) -> Unit) {
    var speed by remember(clip.id, clip.speed) { mutableFloatStateOf(clip.speed) }
    Text(
        "Playback speed: ${(speed * 100f).roundToInt() / 100f}x" + if (clip.mediaType == "IMAGE") " (adjusts photo duration)" else "",
        color = CutColors.EditorInk,
        style = MaterialTheme.typography.bodySmall
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f).forEach { s ->
            FilterChip(
                selected = kotlin.math.abs(speed - s) < 0.02f,
                onClick = { speed = s; onSetSpeed(s) },
                label = { Text("${s}x") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CutColors.Cyan, selectedLabelColor = CutColors.EditorBg)
            )
        }
    }
    Slider(
        value = speed,
        onValueChange = { speed = it },
        onValueChangeFinished = { onSetSpeed(speed) },
        valueRange = 0.25f..4.0f,
        colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
    )
}

@Composable
private fun TrimSheet(clip: ClipEntity, onTrim: (Long, Long) -> Unit) {
    val maxMs = (clip.sourceDurationUs / 1000L).toFloat().coerceAtLeast(1000f)
    var inMs by remember(clip.id, clip.inUs) { mutableFloatStateOf((clip.inUs / 1000L).toFloat()) }
    var outMs by remember(clip.id, clip.outUs) { mutableFloatStateOf((clip.outUs / 1000L).toFloat()) }

    Text(
        "In: ${formatTimePrecise(inMs.toLong())} · Out: ${formatTimePrecise(outMs.toLong())} · Duration: ${formatTimePrecise((outMs - inMs).toLong())}",
        color = CutColors.EditorInk,
        style = MaterialTheme.typography.bodySmall
    )
    RangeSlider(
        value = inMs.coerceIn(0f, maxMs - 300f)..outMs.coerceIn(inMs + 300f, maxMs),
        onValueChange = { r -> inMs = r.start; outMs = r.endInclusive },
        onValueChangeFinished = { onTrim((inMs * 1000f).toLong(), (outMs * 1000f).toLong()) },
        valueRange = 0f..maxMs,
        colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val nextIn = (inMs + 500f).coerceAtMost(outMs - 300f)
            inMs = nextIn
            onTrim((inMs * 1000f).toLong(), (outMs * 1000f).toLong())
        }) { Text("+0.5s In", color = Color.White) }
        OutlinedButton(onClick = {
            val nextOut = (outMs - 500f).coerceAtLeast(inMs + 300f)
            outMs = nextOut
            onTrim((inMs * 1000f).toLong(), (outMs * 1000f).toLong())
        }) { Text("−0.5s Out", color = Color.White) }
        if (clip.mediaType == "IMAGE") {
            OutlinedButton(onClick = {
                val nextOut = (outMs + 1000f).coerceAtMost(maxMs)
                outMs = nextOut
                onTrim((inMs * 1000f).toLong(), (outMs * 1000f).toLong())
            }) { Text("+1s Photo", color = CutColors.Cyan) }
        }
    }
}

@Composable
private fun ClipVolumeSheet(clip: ClipEntity, onUpdate: (Float, Boolean) -> Unit) {
    var vol by remember(clip.id, clip.volume) { mutableFloatStateOf(clip.volume) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(if (clip.muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null, tint = CutColors.Cyan)
        Text("Clip volume: ${if (clip.muted) "Muted" else "${(vol * 100).roundToInt()}%"}", color = CutColors.EditorInk, modifier = Modifier.weight(1f))
        FilterChip(selected = clip.muted, onClick = { onUpdate(vol, !clip.muted) }, label = { Text("Mute") })
    }
    Slider(
        value = vol,
        onValueChange = { vol = it },
        onValueChangeFinished = { onUpdate(vol, clip.muted) },
        valueRange = 0f..2.0f,
        enabled = !clip.muted,
        colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
    )
}

@Composable
private fun TransformSheet(
    clip: ClipEntity,
    onApply: (Float, Boolean, Boolean, Float) -> Unit
) {
    var zoom by remember(clip.id, clip.zoomScale) { mutableFloatStateOf(clip.zoomScale) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            onApply((clip.rotationDegrees + 90f) % 360f, clip.flipHorizontal, clip.flipVertical, zoom)
        }) {
            Icon(Icons.Outlined.Rotate90DegreesCw, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Rotate ${clip.rotationDegrees.toInt()}°")
        }
        FilterChip(
            selected = clip.flipHorizontal,
            onClick = { onApply(clip.rotationDegrees, !clip.flipHorizontal, clip.flipVertical, zoom) },
            leadingIcon = { Icon(Icons.Outlined.Flip, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("Mirror H") }
        )
        FilterChip(
            selected = clip.flipVertical,
            onClick = { onApply(clip.rotationDegrees, clip.flipHorizontal, !clip.flipVertical, zoom) },
            label = { Text("Flip V") }
        )
    }
    Text("Crop Zoom: ${(zoom * 100f).roundToInt() / 100f}x", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Slider(
        value = zoom,
        onValueChange = { zoom = it },
        onValueChangeFinished = { onApply(clip.rotationDegrees, clip.flipHorizontal, clip.flipVertical, zoom) },
        valueRange = 1.0f..2.5f,
        colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
    )
}

@Composable
private fun TransitionSheet(clip: ClipEntity, onApply: (String, Long) -> Unit) {
    var durMs by remember(clip.id, clip.transitionDurationUs) { mutableFloatStateOf((clip.transitionDurationUs / 1000L).toFloat()) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitionPreset.entries.forEach { t ->
            FilterChip(
                selected = clip.transitionIn == t.id,
                onClick = { onApply(t.id, (durMs * 1000f).toLong()) },
                label = { Text(t.label) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CutColors.Cyan, selectedLabelColor = CutColors.EditorBg)
            )
        }
    }
    if (clip.transitionIn != TransitionPreset.NONE.id) {
        Text("Transition length: ${formatTimePrecise(durMs.toLong())}", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
        Slider(
            value = durMs,
            onValueChange = { durMs = it },
            onValueChangeFinished = { onApply(clip.transitionIn, (durMs * 1000f).toLong()) },
            valueRange = 200f..1400f,
            colors = SliderDefaults.colors(thumbColor = CutColors.Cyan, activeTrackColor = CutColors.Cyan)
        )
    }
}

@Composable
private fun FormatSheet(
    project: ProjectEntity,
    onSelectRatio: (AspectRatioPreset) -> Unit,
    onSelectResolution: (Int, Int) -> Unit
) {
    val active = AspectRatioPreset.fromId(project.aspectRatio)
    Text("Canvas Aspect Ratio", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AspectRatioPreset.entries.forEach { preset ->
            FilterChip(
                selected = active == preset,
                onClick = { onSelectRatio(preset) },
                label = { Text(preset.label) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CutColors.Cyan, selectedLabelColor = CutColors.EditorBg)
            )
        }
    }
    Text("Export Output", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(720, 1080).forEach { h ->
            FilterChip(selected = project.exportHeight == h, onClick = { onSelectResolution(h, project.exportFps) }, label = { Text("${h}p") })
        }
        listOf(24, 30, 60).forEach { fps ->
            FilterChip(selected = project.exportFps == fps, onClick = { onSelectResolution(project.exportHeight, fps) }, label = { Text("${fps}fps") })
        }
    }
}

@Composable
private fun CanvasSheet(
    project: ProjectEntity,
    onUpdateMode: (String) -> Unit,
    onUpdateColor: (Long) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = project.canvasMode == "FIT", onClick = { onUpdateMode("FIT") }, label = { Text("Fit frame") })
        FilterChip(selected = project.canvasMode == "FILL", onClick = { onUpdateMode("FILL") }, label = { Text("Fill / Crop") })
    }
    Text("Backdrop matte", color = CutColors.EditorMuted, style = MaterialTheme.typography.labelSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(0xFF000000L, 0xFF111827L, 0xFFFFFFFFL, 0xFF0F2942L, 0xFF2D1B36L).forEach { c ->
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(if (project.canvasColorHex == c) 2.5.dp else 1.dp, if (project.canvasColorHex == c) CutColors.Cyan else Color.Gray, CircleShape)
                    .clickable { onUpdateColor(c) }
            )
        }
    }
}
