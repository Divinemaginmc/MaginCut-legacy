package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.SearchEngineOption
import com.example.model.SharedList
import com.example.model.YouTubeUtils
import com.example.ui.theme.YtRed
import com.example.util.TimeUtils
import com.example.util.WebSearchUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryDetailSheet(
    item: MemoryItem,
    currentUserId: String,
    spaces: List<SharedList>,
    searchEngine: SearchEngineOption,
    isReorganizing: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        content: String,
        category: MemoryCategory,
        status: MemoryStatus,
        actionableTask: Boolean,
        tags: List<String>,
        subtasks: List<String>,
        space: SharedList?,
        reminderMillis: Long?
    ) -> Unit,
    onReorganizeWithAi: () -> Unit,
    onDelete: () -> Unit,
    onAddCollaborator: (String) -> Unit,
    onRemoveCollaborator: (String) -> Unit,
    onOpenYouTube: ((String) -> Unit)? = null,
    onSetAsProfileAvatar: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    BackHandler(onBack = onDismiss)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        MemoryDetailContent(
            item = item,
            currentUserId = currentUserId,
            spaces = spaces,
            searchEngine = searchEngine,
            isReorganizing = isReorganizing,
            onDismiss = onDismiss,
            onSave = onSave,
            onReorganizeWithAi = onReorganizeWithAi,
            onDelete = onDelete,
            onAddCollaborator = onAddCollaborator,
            onRemoveCollaborator = onRemoveCollaborator,
            onOpenYouTube = onOpenYouTube,
            onSetAsProfileAvatar = onSetAsProfileAvatar,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryDetailContent(
    item: MemoryItem,
    currentUserId: String,
    spaces: List<SharedList>,
    searchEngine: SearchEngineOption,
    isReorganizing: Boolean,
    onDismiss: (() -> Unit)?,
    onSave: (
        title: String,
        content: String,
        category: MemoryCategory,
        status: MemoryStatus,
        actionableTask: Boolean,
        tags: List<String>,
        subtasks: List<String>,
        space: SharedList?,
        reminderMillis: Long?
    ) -> Unit,
    onReorganizeWithAi: () -> Unit,
    onDelete: () -> Unit,
    onAddCollaborator: (String) -> Unit,
    onRemoveCollaborator: (String) -> Unit,
    onOpenYouTube: ((String) -> Unit)? = null,
    onSetAsProfileAvatar: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isGuest = currentUserId == "local_guest"
    val isOwner = isGuest || item.ownerId == currentUserId

    var title by remember(item.id, item.title) { mutableStateOf(item.title) }
    var content by remember(item.id, item.content) { mutableStateOf(item.content) }
    var category by remember(item.id, item.category) { mutableStateOf(item.categoryEnum) }
    var status by remember(item.id, item.status) { mutableStateOf(item.statusEnum) }
    var tagsText by remember(item.id, item.tags) { mutableStateOf(item.tags.joinToString(", ")) }
    var reminderMillis by remember(item.id, item.reminderAtMillis) { mutableStateOf(item.reminderAtMillis) }
    var selectedSpace by remember(item.id, item.sharedListId, spaces) {
        mutableStateOf(spaces.firstOrNull { it.id == item.sharedListId || it.name == item.sharedListName })
    }
    var collaboratorInput by remember { mutableStateOf("") }
    var showReminderDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (isOwner) "Edit Memory" else "Shared Memory",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOwner) {
                    IconButton(
                        onClick = {
                            onDelete()
                            onDismiss?.invoke()
                        },
                        modifier = Modifier.testTag("delete_memory_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete memory",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close detail"
                        )
                    }
                }
            }
        }

        if (!item.photoUri.isNullOrBlank()) {
            val photoReq = remember(item.photoUri, context) {
                ImageRequest.Builder(context).data(item.photoUri).build()
            }
            AsyncImage(
                model = photoReq,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(nexusCutShape(10.dp))
            )
        }

        val avatarCandidate = remember(item.photoUri, item.youtubeUrl) {
            item.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(item.youtubeUrl)
        }
        if (avatarCandidate != null && onSetAsProfileAvatar != null) {
            OutlinedButton(
                onClick = { onSetAsProfileAvatar(avatarCandidate) },
                shape = nexusCutShape(7.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("detail_set_profile_avatar_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Set as Profile Avatar", fontWeight = FontWeight.SemiBold)
            }
        }

        if (!item.videoUri.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = nexusCutShape(7.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayCircle,
                        contentDescription = null,
                        tint = YtRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Attached Gallery Video Clip",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (!item.youtubeUrl.isNullOrBlank()) {
            Button(
                onClick = {
                    val yt = item.youtubeUrl
                    if (onOpenYouTube != null && yt.isNotBlank()) {
                        onDismiss?.invoke()
                        onOpenYouTube(yt)
                    } else {
                        YouTubeUtils.openExternalUrl(context, yt)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                shape = nexusCutShape(7.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (YouTubeUtils.isYouTubeChannelUrl(item.youtubeUrl)) "Open YouTube Channel" else "Open on YouTube",
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
            }
        }

        if (!item.aiNote.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = nexusCutShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = item.aiNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = { WebSearchUtils.openGoogleImages(context, title.ifBlank { content }) },
                shape = nexusCutShape(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Google Images")
            }
            OutlinedButton(
                onClick = { WebSearchUtils.openFactCheck(context, title.ifBlank { content }, searchEngine) },
                shape = nexusCutShape(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Fact Check")
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            enabled = isOwner,
            singleLine = true,
            shape = nexusCutShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            label = { Text("Writing / Memory Notes") },
            enabled = isOwner,
            minLines = 3,
            maxLines = 7,
            shape = nexusCutShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            text = "Memory State",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MemoryStatus.entries.forEach { st ->
                FilterChip(
                    selected = status == st,
                    onClick = { status = st },
                    label = { Text(st.displayName) }
                )
            }
        }

        Text(
            text = "Category",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MemoryCategory.entries.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { if (isOwner) category = cat },
                    enabled = isOwner,
                    label = { Text(cat.displayName) }
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Self-Reminder",
                    style = MaterialTheme.typography.labelLarge
                )
                Text(
                    text = reminderMillis?.let { TimeUtils.formatFullDateTime(it) } ?: "No self-reminder set",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = { showReminderDialog = true },
                modifier = Modifier.testTag("detail_schedule_reminder_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (reminderMillis == null) "Set" else "Change")
            }
        }

        if (isOwner) {
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text("Tags (comma separated)") },
                singleLine = true,
                shape = nexusCutShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedButton(
                onClick = onReorganizeWithAi,
                enabled = !isReorganizing,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_reorganize_button")
            ) {
                if (isReorganizing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Refreshing Local AI…")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Local AI Organize & Add Tip")
                }
            }
        }

        HorizontalDivider()

        if (isGuest) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = nexusCutShape(7.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Local Mode active — sign in with Google from the Account tab anytime to sync and share this memory with friends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Shared With (${item.memberUids.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                item.memberUids.forEach { uid ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = nexusCutShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (uid == currentUserId) "You ($uid)" else uid,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (uid == item.ownerId) "Owner" else "Collaborator",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (isOwner && uid != item.ownerId) {
                                IconButton(onClick = { onRemoveCollaborator(uid) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonRemove,
                                        contentDescription = "Remove collaborator",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                if (isOwner) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = collaboratorInput,
                            onValueChange = { collaboratorInput = it },
                            placeholder = { Text("Paste friend's User ID to share…") },
                            singleLine = true,
                            shape = nexusCutShape(7.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                if (collaboratorInput.isNotBlank()) {
                                    onAddCollaborator(collaboratorInput.trim())
                                    collaboratorInput = ""
                                }
                            },
                            enabled = collaboratorInput.isNotBlank()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GroupAdd,
                                contentDescription = "Share memory",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = {
                val parsedTags = tagsText.split(",")
                    .map { it.trim().lowercase().removePrefix("#") }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(8)
                onSave(
                    title,
                    content,
                    category,
                    status,
                    reminderMillis != null,
                    parsedTags,
                    item.subtasks,
                    selectedSpace,
                    reminderMillis
                )
                onDismiss?.invoke()
            },
            shape = nexusCutShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("save_memory_detail_button")
        ) {
            Text("Save Memory")
        }
    }

    if (showReminderDialog) {
        ReminderPickerDialog(
            initialMillis = reminderMillis,
            onSelectMillis = { reminderMillis = it },
            onDismiss = { showReminderDialog = false }
        )
    }
}
