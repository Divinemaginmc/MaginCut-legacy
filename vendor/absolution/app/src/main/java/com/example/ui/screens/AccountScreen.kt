package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppSettings
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.SharedList
import com.example.model.SpaceAccent
import com.example.model.SpaceCategory
import com.example.model.UserProfile
import com.example.ui.components.GlassSurface
import com.example.ui.components.GoogleImageSearchSheet
import com.example.ui.components.ProfileAvatar
import com.example.ui.theme.CapCutHeroCardSky
import com.example.ui.theme.YtAmber
import com.example.ui.theme.YtEmerald
import com.example.ui.theme.YtRed

/**
 * Tab 4 — Account ("Me" hub inspired by CapCut Me screen):
 * Large editable profile photo, name, sync pill, sky-blue vault summary card with 4 quick actions,
 * and clean grouped rows with chevrons + full Studio Settings gear.
 */
@Composable
fun AccountScreen(
    displayName: String,
    userProfile: UserProfile?,
    isGuestMode: Boolean,
    memories: List<MemoryItem>,
    spaces: List<SharedList>,
    settings: AppSettings,
    onPickProfileAvatar: (String) -> Unit,
    onPickMemoryPhotoAndGoAdd: (String) -> Unit,
    onCreateSpace: (name: String, description: String, accent: SpaceAccent, category: SpaceCategory, collaboratorUid: String?) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStarredYouTube: () -> Unit,
    onOpenRecalls: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenCommunity: () -> Unit,
    onConnectGoogle: () -> Unit,
    onSaveImageMemory: (imageUrl: String, query: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    var showCreateAlbumDialog by remember { mutableStateOf(false) }
    var showImageSearchDialog by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickProfileAvatar(uri.toString())
    }

    val memoryPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickMemoryPhotoAndGoAdd(uri.toString())
    }

    val activeAvatar = userProfile?.avatarUri ?: settings.guestAvatarUri
    val activeName = userProfile?.displayName?.ifBlank { displayName } ?: displayName
    val photoCount = remember(memories) {
        memories.count { !it.photoUri.isNullOrBlank() || it.categoryEnum == MemoryCategory.PHOTOS }
    }
    val starredCount = userProfile?.savedVideos?.size ?: 0
    val overdueCount = remember(memories) {
        val now = System.currentTimeMillis()
        memories.count { it.isOverdue(now) }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Utility Bar (Status pill + Bell + Settings Gear)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = if (isGuestMode) {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    } else {
                        YtEmerald.copy(alpha = 0.14f)
                    },
                    shape = nexusCutShape(11.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .clip(nexusCutShape(11.dp))
                        .clickable {
                            if (isGuestMode) onConnectGoogle() else onOpenSettings()
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (isGuestMode) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = if (isGuestMode) MaterialTheme.colorScheme.primary else YtEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isGuestMode) "Local Mode · Connect Google" else "Cloud Vault Synced",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenRecalls) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsNone,
                            contentDescription = "Pending Recalls",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.absEditable("account.settings", "Settings button").testTag("account_settings_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Studio Settings",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            // CapCut-Inspired Avatar & Profile Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                ProfileAvatar(
                    avatarUri = activeAvatar,
                    displayName = activeName.ifBlank { "Creator" },
                    size = 76.dp,
                    borderWidth = 2.dp,
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    contentDescription = "Profile photo",
                    modifier = Modifier
                        .clickable {
                            avatarPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .absEditable("account.avatar", "Avatar picker").testTag("account_avatar_picker")
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = activeName.ifBlank { "Creator" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    // 🟢 XP bar (levels 1–100) + lifetime Aura.
                    com.example.ui.components.MyXpBar(Modifier.fillMaxWidth().padding(vertical = 2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(onClick = onOpenSettings)
                    ) {
                        Text(
                            text = "Tap to customize photo & studio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Sky-Blue Studio Summary Hero Card (matching CapCut Me reference)
            Surface(
                shape = nexusCutShape(12.dp),
                color = Color.Transparent,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isLight) Color(0xFFBFE2FF) else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isLight) {
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFFEAF5FF), CapCutHeroCardSky)
                                )
                            } else {
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.surfaceContainerLow,
                                        MaterialTheme.colorScheme.surfaceContainer
                                    )
                                )
                            }
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text(
                                    text = "Memory Vault Studio",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${memories.size} memories · $photoCount photos · $starredCount YT stars",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = {
                                    if (isGuestMode) onConnectGoogle() else onOpenSettings()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isLight) Color(0xFF0F172A) else MaterialTheme.colorScheme.primary,
                                    contentColor = Color.White
                                ),
                                shape = nexusCutShape(8.dp)
                            ) {
                                Text(
                                    text = if (isGuestMode) "Sync" else "Customize",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            StudioQuickAction(
                                icon = Icons.Rounded.AddPhotoAlternate,
                                label = "Add Photo",
                                onClick = {
                                    memoryPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                            StudioQuickAction(
                                icon = Icons.Rounded.Star,
                                label = "Starred YT",
                                onClick = onOpenStarredYouTube
                            )
                            StudioQuickAction(
                                icon = Icons.Rounded.AutoAwesome,
                                label = "Local AI",
                                onClick = onOpenAssistant
                            )
                            StudioQuickAction(
                                icon = Icons.Rounded.CreateNewFolder,
                                label = "New Album",
                                onClick = { showCreateAlbumDialog = true }
                            )
                        }
                    }
                }
            }

            // Grouped Chevron Navigation Rows
            GlassSurface(
                shape = nexusCutShape(11.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AccountMenuRow(
                        icon = Icons.Rounded.Bookmark,
                        title = "Starred YouTube & Favorites",
                        badgeText = if (starredCount > 0) "$starredCount" else null,
                        tint = YtRed,
                        onClick = onOpenStarredYouTube
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AccountMenuRow(
                        icon = Icons.Rounded.NotificationsNone,
                        title = "Memory Recalls & Waiting",
                        badgeText = if (overdueCount > 0) "$overdueCount" else null,
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onOpenRecalls
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AccountMenuRow(
                        icon = Icons.Rounded.ImageSearch,
                        title = "Image Search (Google)",
                        badgeText = null,
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = { showImageSearchDialog = true }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AccountMenuRow(
                        icon = Icons.Rounded.Group,
                        title = "Connected Friends & Albums",
                        badgeText = "${spaces.size}",
                        tint = YtEmerald,
                        onClick = onOpenCommunity
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AccountMenuRow(
                        icon = Icons.Rounded.Settings,
                        title = "Transform App in Studio Settings",
                        badgeText = settings.themeMode.displayName,
                        tint = YtAmber,
                        onClick = onOpenSettings
                    )
                }
            }

            Spacer(Modifier.height(100.dp))
        }
    }

    if (showCreateAlbumDialog) {
        CreateSpaceDialog(
            onCreate = { name, description, accent, category, collaboratorUid ->
                onCreateSpace(name, description, accent, category, collaboratorUid)
                showCreateAlbumDialog = false
            },
            onDismiss = { showCreateAlbumDialog = false }
        )
    }

    if (showImageSearchDialog) {
        GoogleImageSearchSheet(
            initialQuery = "inspiration photography",
            searchEngine = settings.searchEngine,
            onAttachReferenceToMemory = { _, _ -> },
            onSaveImageToMemory = onSaveImageMemory,
            onDismiss = { showImageSearchDialog = false }
        )
    }
}

@Composable
private fun StudioQuickAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(nexusCutShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun AccountMenuRow(
    icon: ImageVector,
    title: String,
    badgeText: String?,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = nexusCutShape(6.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
