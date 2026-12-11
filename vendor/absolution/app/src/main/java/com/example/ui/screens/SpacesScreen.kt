package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MemoryItem
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.SpaceCategory
import com.example.ui.theme.CyanGlowPrimary
import com.example.ui.theme.IndigoAiTertiary
import com.example.ui.theme.ObsidianGlassElevated
import com.example.ui.theme.ObsidianSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpacesScreen(
    currentUserId: String,
    currentDisplayName: String,
    spaces: List<SharedList>,
    memories: List<MemoryItem>,
    onCreateSpace: (name: String, description: String, accent: SpaceAccent, category: SpaceCategory, collaboratorUid: String?) -> Unit,
    onAddCollaboratorToSpace: (SharedList, String) -> Unit,
    onOpenSpaceInWorkspace: (String) -> Unit,
    onCopiedMessage: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var shareTargetSpace by remember { mutableStateOf<SharedList?>(null) }

    // Map to track collapsed state for each space category
    val collapsedCategories = remember { mutableStateMapOf<SpaceCategory, Boolean>() }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.widthIn(max = 760.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Categorized Spaces",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Discord-inspired channels & shared project spaces.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { showCreateDialog = true },
                        shape = nexusCutShape(7.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanGlowPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.absEditable("spaces.create", "Create space button").testTag("create_space_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("New Space", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Collaboration Identity Card
            item {
                Surface(
                    color = ObsidianSurface,
                    shape = nexusCutShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF3F4147)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentDisplayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Your User ID for shared channels:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                shape = nexusCutShape(6.dp),
                                border = BorderStroke(1.dp, Color(0xFF3F4147)),
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = "Sign out",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Sign out")
                            }
                        }

                        Surface(
                            color = ObsidianGlassElevated,
                            shape = nexusCutShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    text = currentUserId,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CyanGlowPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(currentUserId))
                                        onCopiedMessage("Recall User ID copied to clipboard")
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy User ID",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Group Spaces by Category (Discord Channel Style)
            val spacesByCategory = spaces.groupBy { it.categoryEnum }

            SpaceCategory.entries.forEach { cat ->
                val categorySpaces = spacesByCategory[cat] ?: emptyList()
                val isCollapsed = collapsedCategories[cat] == true

                item(key = "category_${cat.name}") {
                    Surface(
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                collapsedCategories[cat] = !isCollapsed
                            }
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isCollapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = cat.displayName.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.2.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "(${categorySpaces.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }

                if (!isCollapsed) {
                    if (categorySpaces.isEmpty()) {
                        item(key = "empty_${cat.name}") {
                            Text(
                                text = "No spaces in ${cat.displayName} yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(start = 24.dp, bottom = 8.dp)
                            )
                        }
                    } else {
                        items(categorySpaces, key = { it.id }) { space ->
                            val count = memories.count { it.sharedListId == space.id || it.sharedListName == space.name }
                            Surface(
                                onClick = { onOpenSpaceInWorkspace(space.name) },
                                shape = nexusCutShape(8.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, Color(0xFF3F4147)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(nexusCutShape(5.dp))
                                                    .background(
                                                        when (space.accentEnum) {
                                                            SpaceAccent.FOREST -> IndigoAiTertiary.copy(alpha = 0.2f)
                                                            SpaceAccent.TERRACOTTA -> Color(0xFFF23F43).copy(alpha = 0.2f)
                                                            SpaceAccent.SLATE -> CyanGlowPrimary.copy(alpha = 0.2f)
                                                            SpaceAccent.OCHRE -> Color(0xFFFEE75C).copy(alpha = 0.2f)
                                                        }
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Tag,
                                                    contentDescription = null,
                                                    tint = when (space.accentEnum) {
                                                        SpaceAccent.FOREST -> IndigoAiTertiary
                                                        SpaceAccent.TERRACOTTA -> Color(0xFFF23F43)
                                                        SpaceAccent.SLATE -> CyanGlowPrimary
                                                        SpaceAccent.OCHRE -> Color(0xFFFEE75C)
                                                    },
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Column {
                                                Text(
                                                    text = space.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "$count item${if (count == 1) "" else "s"} · ${space.memberUids.size} member${if (space.memberUids.size == 1) "" else "s"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        if (space.ownerId == currentUserId) {
                                            IconButton(onClick = { shareTargetSpace = space }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.GroupAdd,
                                                    contentDescription = "Add collaborator to ${space.name}",
                                                    tint = CyanGlowPrimary
                                                )
                                            }
                                        }
                                    }

                                    if (space.description.isNotBlank()) {
                                        Text(
                                            text = space.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(128.dp)) }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(SpaceCategory.PROJECTS) }
        var accent by remember { mutableStateOf(SpaceAccent.FOREST) }
        var collabUid by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = ObsidianSurface,
            title = {
                Text("Create New Space", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Space name") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianGlassElevated,
                            unfocusedContainerColor = ObsidianGlassElevated,
                            focusedBorderColor = CyanGlowPrimary,
                            unfocusedBorderColor = Color(0xFF3F4147)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianGlassElevated,
                            unfocusedContainerColor = ObsidianGlassElevated,
                            focusedBorderColor = CyanGlowPrimary,
                            unfocusedBorderColor = Color(0xFF3F4147)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Space Category",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpaceCategory.entries.forEach { option ->
                            FilterChip(
                                selected = category == option,
                                onClick = { category = option },
                                label = { Text(option.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanGlowPrimary,
                                    selectedLabelColor = Color.White,
                                    containerColor = ObsidianGlassElevated,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }

                    Text(
                        text = "Accent Color",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpaceAccent.entries.forEach { option ->
                            FilterChip(
                                selected = accent == option,
                                onClick = { accent = option },
                                label = { Text(option.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanGlowPrimary,
                                    selectedLabelColor = Color.White,
                                    containerColor = ObsidianGlassElevated,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = collabUid,
                        onValueChange = { collabUid = it },
                        label = { Text("Collaborator User ID (optional)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianGlassElevated,
                            unfocusedContainerColor = ObsidianGlassElevated,
                            focusedBorderColor = CyanGlowPrimary,
                            unfocusedBorderColor = Color(0xFF3F4147)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateSpace(name, description, accent, category, collabUid.ifBlank { null })
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanGlowPrimary,
                        contentColor = Color.White
                    ),
                    enabled = name.isNotBlank()
                ) {
                    Text("Create", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    shareTargetSpace?.let { target ->
        var uidInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { shareTargetSpace = null },
            containerColor = ObsidianSurface,
            title = { Text("Share \"${target.name}\"", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a collaborator's Recall User ID to give them access to this space.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = uidInput,
                        onValueChange = { uidInput = it },
                        label = { Text("Collaborator User ID") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianGlassElevated,
                            unfocusedContainerColor = ObsidianGlassElevated,
                            focusedBorderColor = CyanGlowPrimary,
                            unfocusedBorderColor = Color(0xFF3F4147)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (uidInput.isNotBlank()) {
                            onAddCollaboratorToSpace(target, uidInput)
                            shareTargetSpace = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanGlowPrimary,
                        contentColor = Color.White
                    ),
                    enabled = uidInput.isNotBlank()
                ) {
                    Text("Add Member", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { shareTargetSpace = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
