package com.example.ui.components

import com.example.engine.studio.absEditable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.SharedList
import com.example.ui.theme.CyanGlowPrimary
import com.example.ui.theme.IndigoAiTertiary
import com.example.ui.theme.ObsidianSurface
import com.example.util.ReminderPreset
import com.example.util.TimeUtils

@Composable
fun QuickCaptureBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    isCapturing: Boolean,
    aiEnabled: Boolean,
    onToggleAi: () -> Unit,
    pendingReminderMillis: Long?,
    onSelectPresetReminder: (ReminderPreset?) -> Unit,
    onOpenCustomReminderPicker: () -> Unit,
    pendingPhotoUri: String?,
    onPickPhoto: () -> Unit,
    onClearPhoto: () -> Unit,
    spaces: List<SharedList>,
    selectedSpace: SharedList?,
    onSelectSpace: (SharedList?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showSpaceMenu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val submitInteraction = remember { MutableInteractionSource() }
    val submitPressed by submitInteraction.collectIsPressedAsState()
    val submitScale by animateFloatAsState(
        targetValue = if (submitPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "capture_submit_scale"
    )

    GlassSurface(
        shape = nexusCutShape(14.dp),
        shadowElevation = 10.dp,
        modifier = modifier.absEditable("capture.bar", "Quick capture bar").fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Attached Photo Preview Tag
            if (!pendingPhotoUri.isNullOrBlank()) {
                Surface(
                    shape = nexusCutShape(7.dp),
                    color = ObsidianSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(pendingPhotoUri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Attached photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(nexusCutShape(5.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Photo attached (Photos & Writings)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = CyanGlowPrimary
                            )
                        }

                        IconButton(
                            onClick = onClearPhoto,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove photo",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Text Input & Submit Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChange,
                    placeholder = {
                        Text(
                            text = if (pendingPhotoUri != null) "Add title or caption…" else "Capture a thought, task, or paste a link…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    enabled = !isCapturing,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (text.isNotBlank() || pendingPhotoUri != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSubmit()
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanGlowPrimary.copy(alpha = 0.6f),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
                    ),
                    shape = nexusCutShape(11.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_capture_input")
                )

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSubmit()
                    },
                    enabled = (text.isNotBlank() || pendingPhotoUri != null) && !isCapturing,
                    interactionSource = submitInteraction,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = CyanGlowPrimary,
                        contentColor = Color.White,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier
                        .size(50.dp)
                        .minimumInteractiveComponentSize()
                        .graphicsLayer {
                            scaleX = submitScale
                            scaleY = submitScale
                        }
                        .testTag("quick_capture_submit")
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Save memory"
                        )
                    }
                }
            }

            // Action Chips Row (Photo, AI, Space, Reminder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Photo Picker Chip
                FilterChip(
                    selected = pendingPhotoUri != null,
                    onClick = onPickPhoto,
                    label = { Text("Photo") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AddPhotoAlternate,
                            contentDescription = "Attach photo",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = nexusCutShape(8.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanGlowPrimary.copy(alpha = 0.25f),
                        selectedLabelColor = CyanGlowPrimary,
                        selectedLeadingIconColor = CyanGlowPrimary
                    ),
                    modifier = Modifier.testTag("attach_photo_chip")
                )

                FilterChip(
                    selected = aiEnabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleAi()
                    },
                    label = { Text(if (aiEnabled) "AI Organize" else "Manual") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = nexusCutShape(8.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IndigoAiTertiary.copy(alpha = 0.2f),
                        selectedLabelColor = IndigoAiTertiary,
                        selectedLeadingIconColor = IndigoAiTertiary
                    ),
                    modifier = Modifier.testTag("toggle_ai_organize_chip")
                )

                // Space selector chip
                Surface(color = Color.Transparent) {
                    FilterChip(
                        selected = selectedSpace != null,
                        onClick = { showSpaceMenu = true },
                        label = { Text(selectedSpace?.name ?: "Personal") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        shape = nexusCutShape(8.dp),
                        modifier = Modifier.testTag("capture_space_chip")
                    )
                    DropdownMenu(
                        expanded = showSpaceMenu,
                        onDismissRequest = { showSpaceMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Default (Personal)") },
                            onClick = {
                                onSelectSpace(null)
                                showSpaceMenu = false
                            }
                        )
                        spaces.forEach { space ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (space.isShared) "${space.name} (Shared)" else space.name
                                    )
                                },
                                onClick = {
                                    onSelectSpace(space)
                                    showSpaceMenu = false
                                }
                            )
                        }
                    }
                }

                // Reminder presets
                if (pendingReminderMillis != null) {
                    FilterChip(
                        selected = true,
                        onClick = { onSelectPresetReminder(null) },
                        label = { Text(TimeUtils.formatReminderRelative(pendingReminderMillis)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsNone,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear reminder",
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        shape = nexusCutShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier.testTag("pending_reminder_chip")
                    )
                } else {
                    ReminderPreset.entries.take(2).forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectPresetReminder(preset)
                            },
                            label = { Text(preset.label) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            shape = nexusCutShape(8.dp)
                        )
                    }
                    FilterChip(
                        selected = false,
                        onClick = onOpenCustomReminderPicker,
                        label = { Text("Pick time") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsNone,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        },
                        shape = nexusCutShape(8.dp),
                        modifier = Modifier.testTag("custom_reminder_picker_chip")
                    )
                }
            }

            AnimatedVisibility(visible = isCapturing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (aiEnabled) "Organizing tags, steps & reminders with AI…" else "Saving memory…",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanGlowPrimary
                    )
                }
            }
        }
    }
}
