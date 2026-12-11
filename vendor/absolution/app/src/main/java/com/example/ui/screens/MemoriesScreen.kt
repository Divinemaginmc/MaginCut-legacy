package com.example.ui.screens

import com.example.engine.studio.absEditable
import com.example.ui.components.nexusCutShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.AppSettings
import com.example.model.ElementMood
import com.example.model.MemoriesLayoutMode
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MusicTrack
import com.example.model.ReminderFilter
import com.example.model.SharedList
import com.example.model.YouTubeUtils
import com.example.ui.UiState
import com.example.ui.WorkspaceFilters
import com.example.ui.components.AnimeCharacterSearchSheet
import com.example.ui.components.CyberHudFrameCard
import com.example.ui.components.DailyTaskStats
import com.example.ui.components.ElementMoodBadge
import com.example.ui.components.ElementMoodChipRow
import com.example.ui.components.GlowingBrandLogo
import com.example.ui.components.MemoryCard
import com.example.ui.components.MemorySkeletonList
import com.example.ui.components.MiniMusicStudioEqualizerCard
import com.example.ui.components.ProfileAvatar
import com.example.ui.components.accentColor
import com.example.ui.components.iconVector
import com.example.ui.theme.IchigoCrimson
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianCardSurface
import com.example.ui.theme.ObsidianHairlineBorder
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.ObsidianPrimaryText
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.YtAmber
import com.example.ui.theme.YtRed
import com.example.ui.theme.fontFamilyForPreset
import com.example.util.TimeUtils
import com.example.util.WebSearchUtils
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
fun MemoriesScreen(
    memoriesState: UiState<List<MemoryItem>>,
    filteredMemories: List<MemoryItem>,
    spaces: List<SharedList>,
    filters: WorkspaceFilters,
    briefingText: String?,
    settings: AppSettings,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (MemoryCategory?) -> Unit,
    onSelectReminderFilter: (ReminderFilter) -> Unit,
    onSelectSpaceFilter: (String?) -> Unit,
    onToggleLayout: () -> Unit,
    onOpenAssistant: () -> Unit,
    onRefreshBriefing: () -> Unit,
    onMemoryClick: (MemoryItem) -> Unit,
    onOpenMoreOptions: (MemoryItem) -> Unit,
    onToggleCompleted: (MemoryItem) -> Unit,
    onOpenReminderPicker: (MemoryItem) -> Unit,
    onStartTimer: (MemoryItem) -> Unit,
    onGoToAddTab: () -> Unit,
    onOpenYouTube: ((String) -> Unit)? = null,
    onOpenMessages: () -> Unit = {},
    onOpenMusicStudio: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    lastPoppedMemoryId: String? = null,
    dailyTaskStats: DailyTaskStats = DailyTaskStats(),
    onCelebrateDailyGoal: () -> Unit = {},
    onSaveImageMemory: (imageUrl: String, query: String) -> Unit = { _, _ -> },
    activeReminderCount: Int = 0,
    isDarkTheme: Boolean = false,
    onToggleTheme: () -> Unit = {},
    onDeleteMemory: ((MemoryItem) -> Unit)? = null,
    backButtonNearTopLeft: Boolean = false,
    musicTrack: MusicTrack = MusicTrack.OFF,
    isMusicPlaying: Boolean = false,
    onToggleMusicPlayPause: () -> Unit = {},
    onPrevMusicTrack: () -> Unit = {},
    onNextMusicTrack: () -> Unit = {},
    shadowVaultUnlocked: Boolean = false,
    onRequestShadowVaultUnlock: () -> Unit = {},
    onLockShadowVault: () -> Unit = {},
    onSelectShadowTab: (Boolean) -> Unit = {},
    onSelectElementFilter: (ElementMood?) -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenAmbientMixer: () -> Unit = {},
    onOpenStoryGroup: (title: String, items: List<MemoryItem>) -> Unit = { _, _ -> },
    onStartBoardPlayAll: (boardName: String) -> Unit = {},
    onCompareTwoPins: (MemoryItem, MemoryItem) -> Unit = { _, _ -> },
    onOpenArcade: () -> Unit = {},
    onBatchMoveToBoard: (Set<String>, SharedList) -> Unit = { _, _ -> },
    onBatchSetElement: (Set<String>, ElementMood?) -> Unit = { _, _ -> },
    onBatchDelete: (Set<String>) -> Unit = {},
    avatarUri: String? = null,
    unreadChatsCount: Int = 0,
    onOpenProfileSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val nowMillis = remember(filteredMemories.size) { System.currentTimeMillis() }
    val allMemories = (memoriesState as? UiState.Success)?.data ?: emptyList()
    var showSearchDrawer by remember { mutableStateOf(filters.searchQuery.isNotBlank()) }
    var showAnimeCharacterSearch by remember { mutableStateOf(false) }
    var showBoardsView by remember { mutableStateOf(false) }
    var selectedPinIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchMoveDialog by remember { mutableStateOf(false) }
    var showBatchElementDialog by remember { mutableStateOf(false) }
    val isMultiSelectActive = selectedPinIds.isNotEmpty()

    BackHandler(enabled = isMultiSelectActive || showBoardsView) {
        if (isMultiSelectActive) {
            selectedPinIds = emptySet()
        } else {
            showBoardsView = false
        }
    }

    val gridState = rememberLazyStaggeredGridState()
    val feedState = rememberLazyListState()

    val rawCollapseProgress by remember(settings.memoriesLayout) {
        derivedStateOf {
            val (idx, offset) = if (settings.memoriesLayout == MemoriesLayoutMode.GRID) {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            } else {
                feedState.firstVisibleItemIndex to feedState.firstVisibleItemScrollOffset
            }
            if (idx > 0) 1f else (offset / 120f).coerceIn(0f, 1f)
        }
    }
    val headerCollapse by animateFloatAsState(
        targetValue = if (showSearchDrawer) 0f else rawCollapseProgress,
        animationSpec = tween(durationMillis = if (settings.reducedMotion) 0 else 280, easing = com.example.ui.components.InkMotion.EaseOut),
        label = "pinterest_brand_collapse"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Collapsible Minimal Pinterest Brand & Studio Header
            val expandedHeightDp = ((1f - headerCollapse) * 102f).dp
            if (expandedHeightDp > 2.dp) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(expandedHeightDp)
                        .clip(RoundedCornerShape(0.dp))
                        .graphicsLayer {
                            alpha = (1f - headerCollapse * 1.25f).coerceIn(0f, 1f)
                            translationY = -headerCollapse * 18f
                        }
                        .padding(
                            start = if (backButtonNearTopLeft) 56.dp else 14.dp,
                            end = 12.dp,
                            top = 6.dp
                        )
                        .absEditable("memories.header", "Memories header").testTag("memories_collapsible_brand_header")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(nexusCutShape(8.dp))
                                .combinedClickable(
                                    onClick = {
                                        triggerHapticPulse(context, 10L)
                                        onOpenProfileSheet()
                                    },
                                    onLongClick = {
                                        triggerHapticPulse(context, 15L)
                                        if (shadowVaultUnlocked) onLockShadowVault() else onRequestShadowVaultUnlock()
                                    }
                                )
                                .padding(vertical = 2.dp)
                                .testTag("memories_brand_shadow_trigger")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Transparent,
                                border = BorderStroke(1.5.dp, IchigoCyan.copy(alpha = 0.72f)),
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("memories_profile_avatar_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (!avatarUri.isNullOrBlank()) {
                                        ProfileAvatar(
                                            avatarUri = avatarUri,
                                            displayName = "Absolution",
                                            size = 34.dp
                                        )
                                    } else {
                                        GlowingBrandLogo(size = 32.dp, cornerRadius = 16.dp)
                                    }
                                }
                            }
                            Text(
                                text = "Absolution",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = PlayfairDisplayFontFamily,
                                    fontSize = 21.sp
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (shadowVaultUnlocked) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = "Shadow Vault unlocked",
                                    tint = Color(0xFFA855F7),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            if (activeReminderCount > 0) {
                                val remindersSelected = filters.selectedReminderFilter == ReminderFilter.HAS_REMINDER
                                Surface(
                                    onClick = { onSelectReminderFilter(ReminderFilter.HAS_REMINDER) },
                                    shape = RoundedCornerShape(50),
                                    color = if (remindersSelected) YtAmber else YtAmber.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, YtAmber.copy(alpha = 0.65f)),
                                    modifier = Modifier.testTag("memories_reminder_count_badge")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = "Active reminders",
                                            tint = if (remindersSelected) Color.Black else YtAmber,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "$activeReminderCount",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (remindersSelected) Color.Black else YtAmber
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            // 💬 Messages lives in its own tab now (no shortcut inside Memory).
                            IconButton(
                                onClick = onToggleTheme,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("memories_toggle_theme_btn")
                            ) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = if (isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = { showSearchDrawer = !showSearchDrawer },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("memories_toggle_search_btn")
                            ) {
                                Icon(
                                    imageVector = if (showSearchDrawer) Icons.Rounded.Close else Icons.Rounded.Search,
                                    contentDescription = "Search & Filter Memories",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("memories_open_settings_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Open Settings",
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    // Action Pills Strip: Gacha, Ambient Mixer, Anime Art & Magin AI (48.dp height touch targets)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Surface(
                            onClick = {
                                triggerHapticPulse(context, 15L)
                                onOpenGacha()
                            },
                            shape = CircleShape,
                            color = ObsidianMemoryAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, ObsidianMemoryAmber.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("memories_gacha_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(Icons.Rounded.Casino, contentDescription = "Gacha Recall", tint = ObsidianMemoryAmber, modifier = Modifier.size(18.dp))
                                Text("Gacha", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ObsidianMemoryAmber)
                            }
                        }

                        Surface(
                            onClick = onOpenAmbientMixer,
                            shape = CircleShape,
                            color = IchigoCyan.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("memories_ambient_mixer_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = "Ambient Mixer", tint = IchigoCyan, modifier = Modifier.size(18.dp))
                                Text("Ambient", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = IchigoCyan)
                            }
                        }

                        Surface(
                            onClick = {
                                triggerHapticPulse(context, 16L)
                                onOpenArcade()
                            },
                            shape = CircleShape,
                            color = Color(0xFFEF4444).copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("memories_arcade_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(Icons.Rounded.SportsEsports, contentDescription = "Arcade", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                Text("Arcade", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444))
                            }
                        }

                        Surface(
                            onClick = { showAnimeCharacterSearch = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.40f)),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("memories_anime_character_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ImageSearch,
                                    contentDescription = "Anime Character Art",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Anime Art",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1
                                )
                            }
                        }

                        Surface(
                            onClick = onOpenAssistant,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("open_local_ai_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Ask Local AI",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Magin AI",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Pinned Minimal Underline Category Tab Bar (with Boards & unlocked Shadow Vault)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 6.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    PinterestUnderlineTab(
                        label = "All",
                        selected = !showBoardsView && !filters.includeShadowVault && filters.selectedCategory == null && filters.selectedReminderFilter == ReminderFilter.ALL,
                        onClick = {
                            showBoardsView = false
                            onSelectShadowTab(false)
                            onSelectCategory(null)
                            onSelectReminderFilter(ReminderFilter.ALL)
                        }
                    )
                    PinterestUnderlineTab(
                        label = "Boards",
                        selected = showBoardsView,
                        onClick = {
                            showBoardsView = true
                        }
                    )
                    MemoryCategory.entries.forEach { cat ->
                        PinterestUnderlineTab(
                            label = cat.displayName,
                            selected = !showBoardsView && !filters.includeShadowVault && filters.selectedCategory == cat,
                            onClick = {
                                showBoardsView = false
                                onSelectShadowTab(false)
                                onSelectCategory(cat)
                            }
                        )
                    }
                    if (shadowVaultUnlocked) {
                        PinterestUnderlineTab(
                            label = "Shadow Vault",
                            selected = !showBoardsView && filters.includeShadowVault,
                            onClick = {
                                showBoardsView = false
                                onSelectShadowTab(true)
                            }
                        )
                    }
                }

                if (headerCollapse > 0.55f) {
                    IconButton(
                        onClick = { showSearchDrawer = !showSearchDrawer },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (showSearchDrawer) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search & Filter Memories",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenAssistant,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Ask Local AI",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Open Settings",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Expandable Search + Album + View Switch Drawer
            AnimatedVisibility(
                visible = showSearchDrawer,
                enter = com.example.ui.components.InkTransitions.expand(),
                exit = com.example.ui.components.InkTransitions.shrink()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = filters.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search memories, photos, #tags…") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (filters.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            shape = nexusCutShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .absEditable("memories.search", "Search bar").testTag("memories_search_input")
                        )

                        IconButton(
                            onClick = onToggleLayout,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(nexusCutShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .testTag("toggle_memories_layout_btn")
                        ) {
                            Icon(
                                imageVector = if (settings.memoriesLayout == MemoriesLayoutMode.GRID) {
                                    Icons.Rounded.ViewAgenda
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = "Switch Masonry or Feed"
                            )
                        }
                    }

                    if (filters.searchQuery.isNotBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { WebSearchUtils.openGoogleImages(context, filters.searchQuery) },
                                shape = nexusCutShape(7.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Google Images", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { WebSearchUtils.openFactCheck(context, filters.searchQuery, settings.searchEngine) },
                                shape = nexusCutShape(7.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Fact Check", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = filters.selectedReminderFilter == ReminderFilter.OVERDUE,
                            onClick = { onSelectReminderFilter(ReminderFilter.OVERDUE) },
                            label = { Text("Needs Recall") }
                        )
                        FilterChip(
                            selected = filters.selectedReminderFilter == ReminderFilter.HAS_REMINDER,
                            onClick = { onSelectReminderFilter(ReminderFilter.HAS_REMINDER) },
                            label = { Text("With Recall") }
                        )
                        if (spaces.isNotEmpty()) {
                            FilterChip(
                                selected = filters.selectedSpaceName == "Personal",
                                onClick = {
                                    onSelectSpaceFilter(if (filters.selectedSpaceName == "Personal") null else "Personal")
                                },
                                label = { Text("Personal") }
                            )
                            spaces.forEach { space ->
                                FilterChip(
                                    selected = filters.selectedSpaceName == space.name,
                                    onClick = {
                                        onSelectSpaceFilter(if (filters.selectedSpaceName == space.name) null else space.name)
                                    },
                                    label = { Text(space.name) }
                                )
                            }
                        }
                    }
                }
            }

            // Content Body
            when (memoriesState) {
                is UiState.Loading -> {
                    MemorySkeletonList(
                        count = 3,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                is UiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = nexusCutShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = memoriesState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                is UiState.Success -> {
                    val storyGroups = remember(allMemories, spaces, shadowVaultUnlocked) {
                        buildList {
                            val visible = allMemories.filter { !it.isShadowVault || shadowVaultUnlocked }
                            val boardNames = (listOf("Personal") + spaces.map { it.name }).distinct()
                            boardNames.forEach { boardName ->
                                val list = visible.filter { it.sharedListName == boardName }
                                if (list.isNotEmpty()) {
                                    add(Triple(boardName, list, IchigoCyan))
                                }
                            }
                            ElementMood.entries.forEach { mood ->
                                val list = visible.filter { it.primaryElementMood == mood }
                                if (list.isNotEmpty()) {
                                    add(Triple(mood.displayName, list, mood.accentColor()))
                                }
                            }
                        }
                    }

                    if (showBoardsView) {
                        val visibleAll = remember(allMemories, shadowVaultUnlocked) {
                            allMemories.filter { !it.isShadowVault || shadowVaultUnlocked }
                        }
                        val boardBuckets = remember(visibleAll, spaces) {
                            val names = (listOf("Personal") + spaces.map { it.name } + visibleAll.map { it.sharedListName }).distinct()
                            names.map { board ->
                                board to visibleAll.filter { it.sharedListName == board }
                            }.filter { it.second.isNotEmpty() || spaces.any { s -> s.name == it.first } }
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .absEditable("memories.boards", "Visual boards").testTag("visual_boards_list")
                        ) {
                            items(boardBuckets, key = { it.first }) { (boardName, boardPins) ->
                                VisualBoardCollageCard(
                                    boardName = boardName,
                                    pins = boardPins,
                                    onOpenBoard = {
                                        showBoardsView = false
                                        onSelectSpaceFilter(boardName)
                                    },
                                    onPlayAll = { onStartBoardPlayAll(boardName) }
                                )
                            }
                        }
                    } else if (filteredMemories.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ElementMoodChipRow(
                                selectedMood = filters.selectedElementMood,
                                onSelectMood = onSelectElementFilter
                            )
                            MiniMusicStudioEqualizerCard(
                                activeTrack = musicTrack,
                                isPlaying = isMusicPlaying,
                                onTogglePlayPause = onToggleMusicPlayPause,
                                onPrevTrack = onPrevMusicTrack,
                                onNextTrack = onNextMusicTrack,
                                onOpenStudio = onOpenMusicStudio
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.widthIn(max = 360.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoLibrary,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = if (allMemories.isEmpty()) "Your Memories Board is Empty" else "No matching pins",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (allMemories.isEmpty()) {
                                            "Save images, gallery videos, writings, and YouTube stars from the Plus hub to fill your Pinterest board."
                                        } else {
                                            "Try picking All or clearing the search filter."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    if (allMemories.isEmpty()) {
                                        Button(
                                            onClick = onGoToAddTab,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = Color.White
                                            ),
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text("Add First Memory", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (settings.memoriesLayout == MemoriesLayoutMode.GRID) {
                        LazyVerticalStaggeredGrid(
                            state = gridState,
                            columns = StaggeredGridCells.Fixed(2),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = if (isMultiSelectActive) 110.dp else 36.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalItemSpacing = 14.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .absEditable("memories.grid", "Memory grid").testTag("pinterest_masonry_grid")
                        ) {
                            if (storyGroups.isNotEmpty()) {
                                item(span = StaggeredGridItemSpan.FullLine, key = "vault_stories_bar") {
                                    VaultStoriesStrip(
                                        stories = storyGroups,
                                        onOpenStory = onOpenStoryGroup,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                            item(span = StaggeredGridItemSpan.FullLine, key = "element_mood_strip") {
                                ElementMoodChipRow(
                                    selectedMood = filters.selectedElementMood,
                                    onSelectMood = onSelectElementFilter,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                            item(span = StaggeredGridItemSpan.FullLine, key = "mini_music_studio_card") {
                                MiniMusicStudioEqualizerCard(
                                    activeTrack = musicTrack,
                                    isPlaying = isMusicPlaying,
                                    onTogglePlayPause = onToggleMusicPlayPause,
                                    onPrevTrack = onPrevMusicTrack,
                                    onNextTrack = onNextMusicTrack,
                                    onOpenStudio = onOpenMusicStudio,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                            item(span = StaggeredGridItemSpan.FullLine, key = "coming_soon_life_memory") {
                                ComingSoonLifeMemoryCard(Modifier.padding(horizontal = 4.dp))
                            }
                            itemsIndexed(
                                items = filteredMemories,
                                key = { _, item -> item.id },
                                contentType = { _, _ -> "pinterest_pin" }
                            ) { index, item ->
                                val selected = selectedPinIds.contains(item.id)
                                PinterestMasonryTile(
                                    item = item,
                                    index = index,
                                    nowMillis = nowMillis,
                                    settings = settings,
                                    isPopping = item.id == lastPoppedMemoryId,
                                    isMultiSelectActive = isMultiSelectActive,
                                    isSelected = selected,
                                    onClick = {
                                        if (isMultiSelectActive) {
                                            selectedPinIds = if (selected) selectedPinIds - item.id else selectedPinIds + item.id
                                        } else {
                                            onMemoryClick(item)
                                        }
                                    },
                                    onLongPressMultiSelect = {
                                        triggerHapticPulse(context, 15L)
                                        selectedPinIds = if (selected) selectedPinIds - item.id else selectedPinIds + item.id
                                    },
                                    onMoreClick = { onOpenMoreOptions(item) },
                                    onDelete = onDeleteMemory?.let { del -> { del(item) } },
                                    onOpenYouTube = onOpenYouTube
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = feedState,
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (isMultiSelectActive) 110.dp else 36.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (storyGroups.isNotEmpty()) {
                                item(key = "vault_stories_bar_feed") {
                                    VaultStoriesStrip(stories = storyGroups, onOpenStory = onOpenStoryGroup)
                                }
                            }
                            item(key = "element_mood_strip_feed") {
                                ElementMoodChipRow(
                                    selectedMood = filters.selectedElementMood,
                                    onSelectMood = onSelectElementFilter
                                )
                            }
                            item(key = "mini_music_studio_card_feed") {
                                MiniMusicStudioEqualizerCard(
                                    activeTrack = musicTrack,
                                    isPlaying = isMusicPlaying,
                                    onTogglePlayPause = onToggleMusicPlayPause,
                                    onPrevTrack = onPrevMusicTrack,
                                    onNextTrack = onNextMusicTrack,
                                    onOpenStudio = onOpenMusicStudio
                                )
                            }
                            item(key = "coming_soon_life_memory_feed") {
                                ComingSoonLifeMemoryCard()
                            }
                            items(
                                items = filteredMemories,
                                key = { it.id },
                                contentType = { "memory_card" }
                            ) { item ->
                                MemoryCard(
                                    item = item,
                                    nowMillis = nowMillis,
                                    searchEngine = settings.searchEngine,
                                    isPopping = item.id == lastPoppedMemoryId,
                                    onCardClick = { onMemoryClick(item) },
                                    onToggleCompleted = { onToggleCompleted(item) },
                                    onOpenReminderPicker = { onOpenReminderPicker(item) },
                                    onStartTimer = { onStartTimer(item) },
                                    onOpenYouTube = onOpenYouTube
                                )
                            }
                        }
                    }
                }
            }
        }

        // Long-Press Multi-Select Batch Action Bar
        AnimatedVisibility(
            visible = isMultiSelectActive,
            enter = com.example.ui.components.InkTransitions.riseIn(),
            exit = com.example.ui.components.InkTransitions.sinkOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            CyberHudFrameCard(
                cutCorner = 14.dp,
                accentColor = IchigoCyan,
                backgroundColor = Color(0xF0140D22),
                modifier = Modifier
                    .fillMaxWidth()
                    .absEditable("memories.batch", "Multi-select bar").testTag("batch_multiselect_bar")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${selectedPinIds.size} selected",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = IchigoCyan
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedPinIds.size == 2) {
                            IconButton(
                                onClick = {
                                    val pair = filteredMemories.filter { selectedPinIds.contains(it.id) }
                                    if (pair.size == 2) {
                                        onCompareTwoPins(pair[0], pair[1])
                                        selectedPinIds = emptySet()
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("batch_compare_5050_btn")
                            ) {
                                Icon(Icons.Rounded.Compare, contentDescription = "50/50 Compare", tint = ObsidianMemoryAmber)
                            }
                        }
                        IconButton(
                            onClick = { showBatchMoveDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("batch_move_board_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move to Board", tint = ObsidianPrimaryText)
                        }
                        IconButton(
                            onClick = { showBatchElementDialog = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("batch_tag_element_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = "Tag Element Mood", tint = IchigoCyan)
                        }
                        IconButton(
                            onClick = {
                                onBatchDelete(selectedPinIds)
                                selectedPinIds = emptySet()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("batch_delete_btn")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Slash Delete Selected", tint = IchigoCrimson)
                        }
                        IconButton(
                            onClick = { selectedPinIds = emptySet() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection", tint = Color(0xFF9CA3AF))
                        }
                    }
                }
            }
        }
    }

    if (showBatchMoveDialog) {
        AlertDialog(
            onDismissRequest = { showBatchMoveDialog = false },
            title = { Text("Move ${selectedPinIds.size} Pins to Board") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (spaces.isEmpty()) {
                        Text("Create a Board first from Plus Studio.")
                    } else {
                        spaces.forEach { board ->
                            OutlinedButton(
                                onClick = {
                                    onBatchMoveToBoard(selectedPinIds, board)
                                    selectedPinIds = emptySet()
                                    showBatchMoveDialog = false
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(board.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showBatchMoveDialog = false }) { Text("Cancel") } }
        )
    }

    if (showBatchElementDialog) {
        AlertDialog(
            onDismissRequest = { showBatchElementDialog = false },
            title = { Text("Tag Element Mood (${selectedPinIds.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ElementMood.entries.forEach { mood ->
                        OutlinedButton(
                            onClick = {
                                onBatchSetElement(selectedPinIds, mood)
                                selectedPinIds = emptySet()
                                showBatchElementDialog = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(mood.iconVector(), contentDescription = null, tint = mood.accentColor())
                            Spacer(Modifier.width(8.dp))
                            Text(mood.displayName)
                        }
                    }
                    TextButton(
                        onClick = {
                            onBatchSetElement(selectedPinIds, null)
                            selectedPinIds = emptySet()
                            showBatchElementDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Element Tag")
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showBatchElementDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAnimeCharacterSearch) {
        AnimeCharacterSearchSheet(
            initialQuery = filters.searchQuery.ifBlank { "Ichigo Kurosaki" },
            onSaveImage = { imgUrl, charQuery ->
                onSaveImageMemory(imgUrl, charQuery)
            },
            onDismiss = { showAnimeCharacterSearch = false }
        )
    }
}

@Composable
private fun PinterestUnderlineTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val underlineWidth by animateDpAsState(
        targetValue = if (selected) 28.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tab_underline_width"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(nexusCutShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (selected) {
                MaterialTheme.colorScheme.onBackground
            } else {
                MaterialTheme.colorScheme.onBackground.copy(alpha = 0.58f)
            },
            maxLines = 1
        )
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .width(underlineWidth)
                .height(3.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinterestMasonryTile(
    item: MemoryItem,
    index: Int,
    nowMillis: Long,
    settings: AppSettings,
    isPopping: Boolean = false,
    isMultiSelectActive: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongPressMultiSelect: () -> Unit = {},
    onMoreClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onOpenYouTube: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val activeFont = remember(settings.fontStylePreset) { fontFamilyForPreset(settings.fontStylePreset) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = tween(if (isPressed) 140 else 380, easing = com.example.ui.components.InkMotion.EaseOut),
        label = "tile_press_scale"
    )

    // Entrance animation plays only the first time a pin appears. It used to replay every time a
    // tile scrolled back into view (lazy items are recreated), so scrolling looked jittery.
    val animateEntrance = remember(item.id) { !settings.reducedMotion && AnimatedPinTiles.markFirstSeen(item.id) }
    val enterAlpha = remember(item.id) { Animatable(if (animateEntrance) 0f else 1f) }
    val enterOffsetY = remember(item.id) { Animatable(if (animateEntrance) 24f else 0f) }
    LaunchedEffect(item.id, animateEntrance) {
        if (animateEntrance) {
            kotlinx.coroutines.delay((index.coerceAtMost(8) * 28).toLong())
            launch { enterAlpha.animateTo(1f, tween(340, easing = com.example.ui.components.InkMotion.EaseOut)) }
            launch { enterOffsetY.animateTo(0f, tween(560, easing = com.example.ui.components.InkMotion.EaseOut)) }
        }
    }

    var isSlashing by remember(item.id) { mutableStateOf(false) }
    val slashProgress = remember(item.id) { Animatable(0f) }
    LaunchedEffect(isSlashing) {
        if (isSlashing) {
            slashProgress.snapTo(0f)
            slashProgress.animateTo(1f, tween(420, easing = com.example.ui.components.InkMotion.EaseOut))
            onDelete?.invoke()
        }
    }

    var showPinMenu by remember { mutableStateOf(false) }

    val popScale = remember(item.id) { Animatable(1f) }
    LaunchedEffect(isPopping) {
        if (isPopping) {
            popScale.snapTo(0.92f)
            popScale.animateTo(1.05f, tween(260, easing = com.example.ui.components.InkMotion.EaseOut))
            popScale.animateTo(1f, tween(460, easing = com.example.ui.components.InkMotion.EaseInOut))
        }
    }
    val mediaUrl = remember(item.photoUri, item.youtubeUrl) {
        item.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(item.youtubeUrl)
    }
    val hasVideo = !item.videoUri.isNullOrBlank()
    val isYtChannel = remember(item.youtubeUrl) { YouTubeUtils.isYouTubeChannelUrl(item.youtubeUrl) }
    val isYtShorts = remember(item.youtubeUrl, item.tags, item.title) {
        val url = item.youtubeUrl?.lowercase().orEmpty()
        val title = item.title.lowercase()
        val tags = item.tags.joinToString(" ").lowercase()
        url.contains("/shorts/") || url.contains("shorts") ||
            title.contains("#short") || title.contains("#shorts") || title.contains("#tadc") ||
            tags.contains("short") || tags.contains("shorts") || tags.contains("reel")
    }
    val isYtVideo = item.photoUri.isNullOrBlank() && !item.youtubeUrl.isNullOrBlank() && !isYtChannel
    val ytTargetUrl = item.youtubeUrl?.takeIf { it.isNotBlank() && item.photoUri.isNullOrBlank() }
    // Real orientation: portrait videos get a tall 9:16 tile, landscape ones a wide 16:9 tile.
    // Title/tag hints are only the first guess; YouTube / the video file decide (cached).
    val ytRatio = if (isYtVideo) {
        com.example.util.rememberYouTubeAspectRatio(
            url = item.youtubeUrl,
            fallbackGuess = if (isYtShorts) com.example.util.VideoAspect.PORTRAIT else com.example.util.VideoAspect.LANDSCAPE
        )
    } else null
    val localVideoRatio = if (hasVideo) com.example.util.rememberLocalVideoAspectRatio(item.videoUri) else null
    val masonryRatio = remember(item.id, index, isYtVideo, ytRatio, hasVideo, localVideoRatio) {
        when {
            isYtVideo && ytRatio != null -> ytRatio
            hasVideo -> localVideoRatio ?: (9f / 16f)
            else -> when (index % 4) {
                0 -> 0.72f
                1 -> 0.88f
                2 -> 0.66f
                else -> 0.78f
            }
        }
    }

    val slashShrink = if (isSlashing) 1f - (slashProgress.value * 0.10f) else 1f
    val slashFade = if (isSlashing) (1f - slashProgress.value * 0.65f).coerceIn(0.25f, 1f) else 1f

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = popScale.value * pressScale * slashShrink
                scaleY = popScale.value * pressScale * slashShrink
                alpha = enterAlpha.value * slashFade
                translationY = enterOffsetY.value
            }
            .testTag("pinterest_tile_${item.id}")
    ) {
        Surface(
            shape = nexusCutShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) IchigoCyan else ObsidianHairlineBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(nexusCutShape(10.dp))
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {
                        if (!isMultiSelectActive && isYtChannel && ytTargetUrl != null && onOpenYouTube != null) {
                            onOpenYouTube(ytTargetUrl)
                        } else {
                            onClick()
                        }
                    },
                    onLongClick = {
                        onLongPressMultiSelect()
                    }
                )
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                when {
                    !mediaUrl.isNullOrBlank() -> {
                        var imgFailed by remember(mediaUrl) { mutableStateOf(false) }
                        val req = remember(mediaUrl, context) {
                            ImageRequest.Builder(context).data(mediaUrl).crossfade(false).build()
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(masonryRatio)
                                .background(Color(0xFF160E26))
                        ) {
                        if (!imgFailed) {
                            AsyncImage(
                                model = req,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                onError = { imgFailed = true },
                                onSuccess = { imgFailed = false },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.BrokenImage,
                                contentDescription = "Offline or unavailable image",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        if (isYtVideo || hasVideo) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircle,
                                    contentDescription = "Play video",
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Surface(
                                color = Color.Black.copy(alpha = 0.68f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = if (hasVideo) "0:18" else "YT",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Surface(
                                color = Color.Black.copy(alpha = 0.58f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                        contentDescription = "Muted preview",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                hasVideo -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(masonryRatio)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF151926), Color(0xFF281629))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "0:18",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.58f),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(24.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                    contentDescription = "Muted preview",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Surface(
                                color = YtRed,
                                shape = CircleShape,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = "Video clip",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Text(
                                text = item.title.ifBlank { "Video Clip" },
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = activeFont),
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                isYtChannel -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.1f)
                            .background(YtRed.copy(alpha = 0.12f))
                            .padding(14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Subscriptions,
                                contentDescription = "YouTube Channel",
                                tint = YtRed,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                else -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Text(
                            text = item.categoryEnum.displayName.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = item.title.ifBlank { item.content },
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = activeFont),
                            fontWeight = FontWeight.Bold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.content.isNotBlank() && item.content != item.title) {
                            Text(
                                text = item.content,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = activeFont),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (index % 2 == 0) 5 else 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.reminderAtMillis != null) {
                            Text(
                                text = TimeUtils.formatReminderRelative(item.reminderAtMillis, nowMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.isOverdue(nowMillis)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    }
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected pin",
                        tint = IchigoCyan,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(22.dp)
                    )
                } else {
                    item.primaryElementMood?.let { mood ->
                        ElementMoodBadge(
                            mood = mood,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                        )
                    }
                }
                if (item.isShadowVault) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Shadow Vault pin",
                        tint = Color(0xFFA855F7),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(16.dp)
                    )
                }
                if (isSlashing) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val p = slashProgress.value.coerceIn(0f, 1f)
                        val start = Offset(0f, size.height * 0.85f)
                        val end = Offset(size.width * p, size.height * (0.85f - 0.75f * p))
                        drawLine(
                            color = IchigoCrimson.copy(alpha = 0.85f),
                            start = start,
                            end = end,
                            strokeWidth = 10.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = Color.White,
                            start = start,
                            end = end,
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // Exact Pinterest Footer beneath tile: Title snippet + `•••` menu
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = if (!mediaUrl.isNullOrBlank() || hasVideo) item.title else item.tags.firstOrNull()?.let { "#$it" } ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(
                    onClick = {
                        if (onDelete != null) showPinMenu = true else onMoreClick()
                    },
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("pinterest_tile_more_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Pin options and settings",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showPinMenu,
                    onDismissRequest = { showPinMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit & Details") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            showPinMenu = false
                            onMoreClick()
                        }
                    )
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Katana Delete", color = IchigoCrimson, fontWeight = FontWeight.Bold) },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = IchigoCrimson)
                            },
                            onClick = {
                                showPinMenu = false
                                isSlashing = true
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultStoriesStrip(
    stories: List<Triple<String, List<MemoryItem>, Color>>,
    onOpenStory: (String, List<MemoryItem>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .absEditable("memories.stories", "Vault stories strip").testTag("vault_stories_strip")
    ) {
        items(stories, key = { it.first }) { (title, itemsList, ringAccent) ->
            val firstMedia = itemsList.firstNotNullOfOrNull { mem ->
                mem.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(mem.youtubeUrl)
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .width(70.dp)
                    .clickable {
                        triggerHapticPulse(context, 15L)
                        onOpenStory(title, itemsList)
                    }
                    .testTag("story_avatar_$title")
            ) {
                Surface(
                    shape = CircleShape,
                    color = ObsidianCardSurface,
                    border = BorderStroke(2.dp, ringAccent),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(3.dp)) {
                        if (!firstMedia.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(firstMedia).build(),
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Text(
                                text = title.take(2).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = ringAccent
                            )
                        }
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VisualBoardCollageCard(
    boardName: String,
    pins: List<MemoryItem>,
    onOpenBoard: () -> Unit,
    onPlayAll: () -> Unit
) {
    val context = LocalContext.current
    val coverUrls = remember(pins) {
        pins.mapNotNull { m ->
            m.photoUri?.takeIf { it.isNotBlank() } ?: YouTubeUtils.getThumbnailUrl(m.youtubeUrl)
        }.take(3)
    }
    val ytCount = remember(pins) { pins.count { !it.youtubeUrl.isNullOrBlank() } }

    CyberHudFrameCard(
        cutCorner = 14.dp,
        accentColor = IchigoCyan,
        backgroundColor = ObsidianCardSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenBoard)
            .testTag("board_collage_card_$boardName")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            // 3-Image Collage Strip
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(nexusCutShape(7.dp))
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1.4f)
                        .fillMaxHeight()
                        .background(Color(0xFF1A1D28))
                ) {
                    if (coverUrls.isNotEmpty()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context).data(coverUrls[0]).build(),
                            contentDescription = boardName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Rounded.FolderSpecial, contentDescription = null, tint = IchigoCyan, modifier = Modifier.size(34.dp))
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    (1..2).forEach { slot ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(Color(0xFF161923))
                        ) {
                            val url = coverUrls.getOrNull(slot)
                            if (url != null) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(url).build(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = "${pins.size} pins",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9CA3AF)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = boardName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ObsidianPrimaryText
                    )
                    Text(
                        text = "${pins.size} pins · $ytCount YouTube clips",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9CA3AF)
                    )
                }
                if (ytCount > 0) {
                    Button(
                        onClick = onPlayAll,
                        colors = ButtonDefaults.buttonColors(containerColor = IchigoCyan, contentColor = Color(0xFF002026)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("board_play_all_$boardName")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play All", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Remembers which pins already played their entrance animation during this app session. */
private object AnimatedPinTiles {
    private val seen = HashSet<String>()

    @Synchronized
    fun markFirstSeen(id: String): Boolean = seen.add(id)
}
