package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.UserProfile
import com.example.model.YouTubeUtils
import com.example.ui.components.GlassSurface
import com.example.ui.components.ProfileAvatar
import com.example.ui.theme.IchigoCrimson
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.IchigoViolet
import com.example.ui.theme.YtAmber
import com.example.ui.theme.YtEmerald

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverUsersScreen(
    currentUserId: String,
    users: List<UserProfile>,
    onConnectUser: (UserProfile) -> Unit,
    onCopiedMessage: (String) -> Unit,
    onConnectGoogle: (() -> Unit)? = null,
    chatIdForAccount: (String) -> String? = { null },
    onMessageUser: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isGuest = currentUserId == "local_guest"
    var searchQuery by remember { mutableStateOf("") }
    // 🟢 XP levels for everyone in the list (cloud progress board), mine live from the ledger.
    val myXp by com.example.social.XpLedger.xp.collectAsState()
    val levelBoard by androidx.compose.runtime.produceState(initialValue = emptyMap<String, Pair<Int, Int>>(), users) {
        value = runCatching { com.example.social.XpLedger.fetch(users.map { it.userId.ifBlank { it.id } }.filter { it.isNotBlank() }) }.getOrDefault(emptyMap())
    }

    val filteredUsers = remember(users, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) {
            users
        } else {
            users.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    it.userId.contains(q, ignoreCase = true) ||
                    it.statusText.contains(q, ignoreCase = true)
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.widthIn(max = 760.dp)
        ) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search people who signed in…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .absEditable("users.search", "People search").testTag("users_directory_search_input")
                )
            }

            // Instagram-inspired circular active story ring strip
            if (filteredUsers.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Everyone in Absolution (${filteredUsers.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(filteredUsers, key = { "ring_${it.userId.ifBlank { it.id }}" }) { profile ->
                                val isSelf = profile.userId == currentUserId || profile.id == currentUserId
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .width(68.dp)
                                        .clickable {
                                            if (!isSelf) {
                                                onConnectUser(profile)
                                            } else {
                                                onCopiedMessage("Signed in as ${profile.displayName.ifBlank { "Creator" }}")
                                            }
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.BottomEnd,
                                        modifier = Modifier.size(64.dp)
                                    ) {
                                        ProfileAvatar(
                                            avatarUri = profile.avatarUri,
                                            displayName = profile.displayName,
                                            size = 64.dp,
                                            borderWidth = 2.5.dp,
                                            borderBrush = Brush.linearGradient(
                                                colors = if (isSelf) {
                                                    listOf(IchigoCyan, YtEmerald)
                                                } else {
                                                    listOf(IchigoCrimson, IchigoViolet, IchigoCyan)
                                                }
                                            ),
                                            contentDescription = profile.displayName
                                        )

                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.background)
                                                .padding(2.dp)
                                                .clip(CircleShape)
                                                .background(YtEmerald)
                                        )
                                    }

                                    Text(
                                        text = if (isSelf) "You" else profile.displayName.ifBlank { "Creator" },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelf) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            if (isGuest) {
                item {
                    GlassSurface(
                        shape = nexusCutShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text(
                                text = "Sign in to See Everyone",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Connect your Google Account to appear in the community roster and view everyone who uses or has signed into Absolution.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (onConnectGoogle != null) {
                                Button(
                                    onClick = onConnectGoogle,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("users_tab_connect_google_btn")
                                ) {
                                    Text("Sign in with Google", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else if (filteredUsers.isEmpty()) {
                item {
                    GlassSurface(
                        shape = nexusCutShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) "No matching users" else "No Other Signed-In People Yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "Try another name or clear your search filter."
                                } else {
                                    "Everyone who signs in with Google appears here automatically."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                // Instagram-style clean user list
                items(filteredUsers, key = { it.userId.ifBlank { it.id } }) { profile ->
                    val isSelf = profile.userId == currentUserId || profile.id == currentUserId
                    val starCount = maxOf(profile.savedVideosCount, profile.savedVideos.size)

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.BottomEnd,
                                        modifier = Modifier.size(50.dp)
                                    ) {
                                        ProfileAvatar(
                                            avatarUri = profile.avatarUri,
                                            displayName = profile.displayName,
                                            size = 50.dp,
                                            borderWidth = 1.5.dp,
                                            borderColor = if (isSelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                            contentDescription = "User Avatar"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(13.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(2.dp)
                                                .clip(CircleShape)
                                                .background(YtEmerald)
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = profile.displayName.ifBlank { "Magin Creator" },
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val profileXp = if (isSelf) myXp else levelBoard[profile.userId.ifBlank { profile.id }]?.first ?: 0
                                            com.example.ui.components.LevelChip(com.example.social.XpLedger.levelFor(profileXp))
                                            if (isSelf) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = "You",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (starCount > 0) {
                                                Surface(
                                                    color = YtAmber.copy(alpha = 0.16f),
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Star,
                                                            contentDescription = null,
                                                            tint = YtAmber,
                                                            modifier = Modifier.size(11.dp)
                                                        )
                                                        Text(
                                                            text = "$starCount",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = YtAmber
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Text(
                                            text = profile.statusText.ifBlank { "Signed in · ID ${profile.userId.take(10)}…" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable {
                                                onCopiedMessage("User ID: ${profile.userId}")
                                            }
                                        )
                                        val barXp = if (isSelf) myXp else levelBoard[profile.userId.ifBlank { profile.id }]?.first ?: 0
                                        com.example.ui.components.XpBar(barXp, Modifier.width(150.dp).padding(top = 3.dp), height = 6.dp, showNumbers = false)
                                    }
                                }

                                if (!isSelf) {
                                    Button(
                                        onClick = { onConnectUser(profile) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = YtEmerald,
                                            contentColor = Color.White
                                        ),
                                        shape = nexusCutShape(8.dp),
                                        modifier = Modifier.testTag("connect_user_${profile.userId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PersonAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            // Reveal ID: the person's abs_… chat id (from their chat card), one-tap copy.
                            val profileChatId = remember(profile.userId, chatIdForAccount) {
                                chatIdForAccount(profile.userId.ifBlank { profile.id })
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                com.example.ui.chat.RevealIdRow(
                                    userId = profileChatId,
                                    onCopied = onCopiedMessage,
                                    startRevealed = isSelf,
                                    testTag = "reveal_id_${profile.userId}",
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (!isSelf && profileChatId != null && onMessageUser != null) {
                                    Surface(
                                        onClick = { onMessageUser(profileChatId) },
                                        shape = RoundedCornerShape(50),
                                        color = com.example.ui.chat.ChatNeon.Pink.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, com.example.ui.chat.ChatNeon.Pink.copy(alpha = 0.7f)),
                                        modifier = Modifier.testTag("message_user_${profile.userId}")
                                    ) {
                                        Text(
                                            "Message",
                                            color = com.example.ui.chat.ChatNeon.PinkSoft,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }

                            if (profile.savedVideos.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Starred YouTube (${profile.savedVideos.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        profile.savedVideos.take(6).forEach { ytUrl ->
                                            val isChannel = YouTubeUtils.isYouTubeChannelUrl(ytUrl)
                                            val videoId = YouTubeUtils.extractVideoId(ytUrl)
                                            val thumbUrl = YouTubeUtils.getThumbnailUrl(ytUrl)

                                            Surface(
                                                shape = nexusCutShape(7.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                modifier = Modifier
                                                    .width(148.dp)
                                                    .clickable {
                                                        YouTubeUtils.openExternalUrl(context, ytUrl)
                                                    }
                                            ) {
                                                Column {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(78.dp)
                                                            .background(Color.Black),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (thumbUrl != null) {
                                                            AsyncImage(
                                                                model = remember(thumbUrl, context) {
                                                                    ImageRequest.Builder(context)
                                                                        .data(thumbUrl)
                                                                        .crossfade(false)
                                                                        .build()
                                                                },
                                                                contentDescription = "Thumbnail",
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                        Icon(
                                                            imageVector = if (isChannel) Icons.Rounded.Subscriptions else Icons.Rounded.PlayCircle,
                                                            contentDescription = "Open",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(28.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = when {
                                                            isChannel -> YouTubeUtils.extractChannelDisplayLabel(ytUrl) ?: "Channel"
                                                            videoId != null -> videoId
                                                            else -> "YouTube"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(8.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

