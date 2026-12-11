package com.example.ui.screens

import com.example.engine.studio.absEditable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import com.example.engine.transition.absTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.IncomingSharePayload
import com.example.model.AppSettings
import com.example.model.AppThemeMode
import com.example.model.ElementMood
import com.example.model.HudTone
import com.example.model.MemoriesLayoutMode
import com.example.model.MemoryItem
import com.example.model.MemoryStatus
import com.example.model.MusicTrack
import com.example.model.SharedList
import com.example.model.TrendingSuggestion
import com.example.model.UserProfile
import com.example.ui.RecallViewModel
import com.example.ui.UiState
import com.example.ui.components.AiAssistantSheet
import com.example.ui.components.AlarmRingingDialog
import com.example.ui.components.AmbientMixerDialog
import com.example.ui.components.AtmosphericBackdrop
import com.example.ui.components.DailyGoalAchievedModal
import com.example.ui.components.DailyTaskStats
import com.example.ui.components.DraggableCornerButton
import com.example.ui.components.FirstLaunchGuideOverlay
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.FloatingMiniPlayer
import com.example.ui.components.FloatingMiniTimerBar
import com.example.ui.components.FloatingNavDestination
import com.example.ui.components.GachaRecallModal
import com.example.ui.components.EdgeToEdgeDialog
import com.example.ui.components.InkMotion
import com.example.ui.components.InkRevealBox
import com.example.ui.components.GlowingBrandLogo
import com.example.ui.components.GuideTarget
import com.example.ui.components.ImmersiveDialogSystemBarsEffect
import com.example.ui.components.LocalGuideTargetRegistrar
import com.example.ui.components.MemoryDetailSheet
import com.example.ui.components.NarutoShurikenIcon
import com.example.ui.components.NeonIchigoActionHud
import com.example.ui.components.PinterestPinDetailDialog
import com.example.ui.components.ProfileAvatar
import com.example.ui.components.ProfileIdentitySheet
import com.example.ui.components.ReminderPickerDialog
import com.example.ui.components.SettingsSheet
import com.example.ui.components.ShadowVaultPinDialog
import com.example.ui.components.SplitCompareDialog
import com.example.ui.components.ArcadeDialog
import com.example.ui.components.TaskTimerSheet
import com.example.ui.components.VaultStoryViewerDialog
import com.example.ui.components.registerGuideTarget
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.YtRed
import com.example.util.MaginMusicEngine
import com.example.util.NetworkMonitor
import com.example.chat.ChatProtocol
import kotlinx.coroutines.delay

enum class RecallTab(val label: String) {
    ADD("Plus"),
    MEMORIES("Memory"),
    YOUTUBE("Watch"),
    MESSAGES("Messages")
}

@Composable
fun RecallHomeScreen(
    viewModel: RecallViewModel,
    onConnectGoogle: () -> Unit,
    onSignOut: () -> Unit,
    isLaunchWelcomeVisible: Boolean = false,
    incomingShare: IncomingSharePayload? = null,
    onShareConsumed: () -> Unit = {},
    incomingChatPeer: String? = null,
    onChatPeerConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val filteredMemories by viewModel.filteredMemories.collectAsStateWithLifecycle()
    val spacesState by viewModel.sharedListsState.collectAsStateWithLifecycle()
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val captureText by viewModel.captureText.collectAsStateWithLifecycle()
    val aiEnabled by viewModel.aiAutoOrganizeEnabled.collectAsStateWithLifecycle()
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val pendingReminderMillis by viewModel.pendingReminderMillis.collectAsStateWithLifecycle()
    val pendingSpace by viewModel.pendingSpace.collectAsStateWithLifecycle()
    val pendingPhotoUri by viewModel.pendingPhotoUri.collectAsStateWithLifecycle()
    val pendingVideoUri by viewModel.pendingVideoUri.collectAsStateWithLifecycle()
    val pendingYouTubeUrl by viewModel.pendingYouTubeUrl.collectAsStateWithLifecycle()
    val pendingElementMood by viewModel.pendingElementMood.collectAsStateWithLifecycle()
    val pendingShadowVault by viewModel.pendingShadowVault.collectAsStateWithLifecycle()
    val shadowVaultUnlocked by viewModel.shadowVaultUnlocked.collectAsStateWithLifecycle()
    val gachaMemory by viewModel.gachaMemory.collectAsStateWithLifecycle()
    val miniPlayerMemory by viewModel.miniPlayerMemory.collectAsStateWithLifecycle()
    val boardPlayQueue by viewModel.boardPlayQueue.collectAsStateWithLifecycle()
    val boardQueueIndex by viewModel.boardQueueIndex.collectAsStateWithLifecycle()
    val duplicateYouTubePin by viewModel.duplicateYouTubePin.collectAsStateWithLifecycle()
    val clipboardDetectedUrl by viewModel.clipboardDetectedUrl.collectAsStateWithLifecycle()
    val currentMusicTrack by viewModel.currentMusicTrack.collectAsStateWithLifecycle()
    val isMusicPlaying by viewModel.isMusicPlaying.collectAsStateWithLifecycle()
    val briefingText by viewModel.briefingText.collectAsStateWithLifecycle()
    val trendingSuggestions by viewModel.trendingSuggestions.collectAsStateWithLifecycle()
    val taskTimerState by viewModel.taskTimerState.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val reorganizingId by viewModel.reorganizingMemoryId.collectAsStateWithLifecycle()
    val assistantMessages by viewModel.assistantMessages.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val maginThreads by viewModel.maginThreadList.collectAsStateWithLifecycle()
    val currentMaginThreadId by viewModel.currentMaginThreadId.collectAsStateWithLifecycle()
    val pendingDeletedMaginThread by viewModel.pendingDeletedMaginThread.collectAsStateWithLifecycle()
    val activeAiModelLabel by viewModel.activeAiModelLabel.collectAsStateWithLifecycle()
    val actionPulse by viewModel.actionPulse.collectAsStateWithLifecycle()
    val isYouTubeLoadPending by viewModel.isYouTubeLoadPending.collectAsStateWithLifecycle()
    val activeYouTubeUrl by viewModel.activeYouTubeUrl.collectAsStateWithLifecycle()
    val lastPoppedMemoryId by viewModel.lastPoppedMemoryId.collectAsStateWithLifecycle()
    val dailyTaskStats by viewModel.dailyTaskStats.collectAsStateWithLifecycle()
    val absUid by viewModel.absUid.collectAsStateWithLifecycle()
    val chatConnectionState by viewModel.chatConnectionState.collectAsStateWithLifecycle()
    val chatConversations by viewModel.chatConversations.collectAsStateWithLifecycle()
    val chatTotalUnread by viewModel.chatTotalUnread.collectAsStateWithLifecycle()
    val chatTyping by viewModel.chatTyping.collectAsStateWithLifecycle()
    val chatPresence by viewModel.chatPresence.collectAsStateWithLifecycle()
    val chatPublicRooms by viewModel.chatPublicRooms.collectAsStateWithLifecycle()
    val chatDirectory by viewModel.chatDirectory.collectAsStateWithLifecycle()
    val chatBadge by viewModel.chatBadge.collectAsStateWithLifecycle()
    val musicScope = rememberCoroutineScope()

    val networkMonitor = remember(context) { NetworkMonitor(context) }
    val isDeviceOnline by networkMonitor.isOnline.collectAsStateWithLifecycle()
    var wasDeviceOnline by remember { mutableStateOf<Boolean?>(null) }

    DisposableEffect(networkMonitor) {
        onDispose { networkMonitor.unregister() }
    }

    LaunchedEffect(isDeviceOnline) {
        val prev = wasDeviceOnline
        if ((prev == null && !isDeviceOnline) || (prev == true && !isDeviceOnline)) {
            viewModel.notifyOfflineMode()
        }
        wasDeviceOnline = isDeviceOnline
    }

    // Restore Messages after the OS / a renderer death kills the process mid-chat (low-RAM phones
    // do this when the camera or gallery opens). Only Messages, only within 10 minutes.
    val tabPrefs = remember { context.getSharedPreferences("absolution_shell", android.content.Context.MODE_PRIVATE) }
    var currentTab by rememberSaveable {
        val last = tabPrefs.getString("last_tab", null)
        val fresh = System.currentTimeMillis() - tabPrefs.getLong("last_tab_at", 0L) < 10 * 60_000L
        mutableStateOf(if (fresh && last == RecallTab.MESSAGES.name) RecallTab.MESSAGES else RecallTab.ADD)
    }
    androidx.compose.runtime.LaunchedEffect(currentTab) {
        com.example.core.telemetry.Telemetry.screen(currentTab.name.lowercase())
        tabPrefs.edit().putString("last_tab", currentTab.name).putLong("last_tab_at", System.currentTimeMillis()).apply()
    }
    // Keep the timestamp fresh while the user sits in a chat, so "10 minutes" means 10 min since last seen.
    if (currentTab == RecallTab.MESSAGES) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000L)
                tabPrefs.edit().putLong("last_tab_at", System.currentTimeMillis()).apply()
            }
        }
    }
    // MAGIN-X admin actions that need the app shell (tabs, music, reminders, sign-out).
    LaunchedEffect(Unit) {
        com.example.ai.magin.MaginX.uiEvents.collect { action ->
            when (action) {
                is com.example.ai.magin.MaginAction.OpenTab -> currentTab = when (action.tab) {
                    com.example.ai.magin.MaginAction.Tab.PLUS -> RecallTab.ADD
                    com.example.ai.magin.MaginAction.Tab.MEMORY -> RecallTab.MEMORIES
                    com.example.ai.magin.MaginAction.Tab.WATCH -> RecallTab.YOUTUBE
                    com.example.ai.magin.MaginAction.Tab.MESSAGES -> RecallTab.MESSAGES
                }
                is com.example.ai.magin.MaginAction.Music -> when (action.cmd) {
                    com.example.ai.magin.MaginAction.MusicCmd.TOGGLE -> viewModel.toggleMusicPlayPause()
                    com.example.ai.magin.MaginAction.MusicCmd.NEXT -> viewModel.stepMusicTrack(1)
                    com.example.ai.magin.MaginAction.MusicCmd.PREV -> viewModel.stepMusicTrack(-1)
                }
                is com.example.ai.magin.MaginAction.Reminder -> viewModel.saveAssistantIdeaAsMemory(action.text)
                com.example.ai.magin.MaginAction.SignOut -> onSignOut()
                else -> Unit
            }
        }
    }
    var youtubeOpenSavedFlag by rememberSaveable { mutableStateOf(false) }
    var isYouTubeFullscreen by remember { mutableStateOf(false) }
    var isWritingInComposer by remember { mutableStateOf(false) }
    var settingsInitialBranch by rememberSaveable { mutableStateOf("ROOT") }

    var showDailyGoalAchievedModal by remember { mutableStateOf(false) }
    var previousTasksProgress by rememberSaveable { mutableStateOf<Float?>(null) }

    LaunchedEffect(memoriesState, dailyTaskStats.tasksProgress, dailyTaskStats.totalTasks) {
        if (memoriesState is UiState.Success) {
            val prev = previousTasksProgress
            val current = dailyTaskStats.tasksProgress
            if (prev != null && prev < 1f && current >= 1f && dailyTaskStats.totalTasks > 0) {
                showDailyGoalAchievedModal = true
            }
            previousTasksProgress = current
        }
    }

    LaunchedEffect(activeYouTubeUrl) {
        if (!activeYouTubeUrl.isNullOrBlank()) {
            MaginMusicEngine.pauseForMedia(musicScope)
            currentTab = RecallTab.YOUTUBE
        }
    }

    LaunchedEffect(currentTab) {
        if (currentTab != RecallTab.YOUTUBE) {
            isYouTubeFullscreen = false
        }
        if (currentTab != RecallTab.ADD) {
            isWritingInComposer = false
        }
    }

    // Distinguish Pinterest Pin Detail Preview vs `•••` Complex Edit Settings Sheet
    var previewMemoryId by remember { mutableStateOf<String?>(null) }
    var detailEditMemoryId by remember { mutableStateOf<String?>(null) }
    var reminderTargetMemory by remember { mutableStateOf<MemoryItem?>(null) }

    var showAssistantSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var openChatId by rememberSaveable { mutableStateOf<String?>(null) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showCloudFriendsDialog by remember { mutableStateOf(false) }
    var vaultDropTarget by remember { mutableStateOf<com.example.model.UserProfile?>(null) }
    var showArcadeDialog by remember { mutableStateOf(false) }
    var showTimerSheet by remember { mutableStateOf(false) }
    var showAmbientMixerDialog by remember { mutableStateOf(false) }
    var showShadowPinDialog by remember { mutableStateOf(false) }
    var activeStoryGroup by remember { mutableStateOf<Pair<String, List<MemoryItem>>?>(null) }
    var comparePair by remember { mutableStateOf<Pair<MemoryItem, MemoryItem>?>(null) }

    // Plus-tab-only transparent bottom bar with 6.5-second auto-fade & toggle pinning
    var showFloatingBars by rememberSaveable { mutableStateOf(true) }
    var isDockPinned by remember { mutableStateOf(false) }
    LaunchedEffect(isWritingInComposer) {
        if (isWritingInComposer) {
            showFloatingBars = false
            isDockPinned = false
        }
    }
    var showDockGlowPulse by remember { mutableStateOf(false) }
    var showDockRevealTooltip by remember { mutableStateOf(false) }
    var dockFadeCount by rememberSaveable { mutableIntStateOf(0) }
    var barRevealNonce by remember { mutableIntStateOf(0) }
    var lastRenderedToast by remember { mutableStateOf("") }
    val guideTargets = remember { mutableStateMapOf<GuideTarget, Rect>() }

    LaunchedEffect(incomingShare?.id) {
        val share = incomingShare ?: return@LaunchedEffect
        viewModel.handleIncomingShare(
            sharedTitle = share.title,
            sharedText = share.text,
            sharedImageUri = share.imageUri,
            context = context
        )
        currentTab = RecallTab.ADD
        showFloatingBars = true
        onShareConsumed()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.checkClipboardForYouTube(context)
                // Messages: stay connected while visible; the engine disconnects 30 s after ON_STOP.
                Lifecycle.Event.ON_START -> viewModel.setChatForeground(true)
                Lifecycle.Event.ON_STOP -> viewModel.setChatForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isWalkthroughActive = currentTab == RecallTab.ADD &&
        !settings.hasSeenWalkthroughFor(viewModel.currentUserId) &&
        !isLaunchWelcomeVisible &&
        !showSettingsSheet &&
        !showAssistantSheet &&
        !showTimerSheet &&
        actionPulse == null

    val allMemories = (memoriesState as? UiState.Success)?.data ?: emptyList()
    val spaces = (spacesState as? UiState.Success)?.data ?: emptyList()

    val previewMemory = remember(allMemories, previewMemoryId) {
        previewMemoryId?.let { id -> allMemories.firstOrNull { it.id == id } }
    }
    val detailEditMemory = remember(allMemories, detailEditMemoryId) {
        detailEditMemoryId?.let { id -> allMemories.firstOrNull { it.id == id } }
    }

    val overdueCount = remember(allMemories) {
        val now = System.currentTimeMillis()
        allMemories.count { it.isOverdue(now) }
    }
    val activeReminderCount = remember(allMemories) {
        allMemories.count { it.statusEnum == MemoryStatus.ACTIVE && it.reminderAtMillis != null }
    }
    val isSystemDark = isSystemInDarkTheme()
    val isDarkTheme = when (settings.themeMode) {
        AppThemeMode.CLEAN_LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemDark
        AppThemeMode.DELUXE,
        AppThemeMode.ICHIGO_NEON,
        AppThemeMode.YOUTUBE_DARK,
        AppThemeMode.AMOLED_BLACK -> true
    }

    val activeName = userProfile?.displayName?.ifBlank { viewModel.currentDisplayName } ?: viewModel.currentDisplayName
    val activeAvatar = userProfile?.avatarUri ?: settings.guestAvatarUri

    // Queued status messages controlled by RecallViewModel.toastChannel: mirror text so slide-out stays crisp
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            lastRenderedToast = msg
        }
    }

    LaunchedEffect(showFloatingBars) {
        val activity = context as? com.example.MainActivity
        activity?.setSystemBarsVisible(showFloatingBars)
    }

    // Show bottom bar on Plus tab for 6.5 seconds (stay hidden while writing in composer)
    LaunchedEffect(currentTab, showFloatingBars, barRevealNonce, isWalkthroughActive, isDockPinned, isWritingInComposer) {
        if (isWritingInComposer) {
            showFloatingBars = false
            isDockPinned = false
        } else if (isWalkthroughActive && currentTab == RecallTab.ADD) {
            showFloatingBars = true
        } else if (currentTab == RecallTab.ADD && showFloatingBars && !isDockPinned) {
            delay(6500L)
            showFloatingBars = false
            dockFadeCount += 1
            showDockGlowPulse = true
            if (!settings.hasSeenWalkthroughFor(viewModel.currentUserId) || dockFadeCount == 1) {
                showDockRevealTooltip = true
            }
        } else if (currentTab != RecallTab.ADD && showFloatingBars) {
            showFloatingBars = false
            isDockPinned = false
        }
    }

    LaunchedEffect(showDockGlowPulse, showDockRevealTooltip) {
        if (showDockGlowPulse || showDockRevealTooltip) {
            delay(2200L)
            showDockGlowPulse = false
            showDockRevealTooltip = false
        }
    }

    val navigateToTab: (RecallTab) -> Unit = { targetTab ->
        if (currentTab != targetTab) {
            when (targetTab) {
                RecallTab.ADD -> {
                    viewModel.triggerMajorHud("Opening Plus", "Quick capture studio", HudTone.PLUS_WHITE)
                    viewModel.clearActiveYouTubeUrl()
                    MaginMusicEngine.resumeAfterMedia()
                }
                RecallTab.MEMORIES -> {
                    viewModel.triggerMajorHud("Opening Memory", "Loading Pinterest vault", HudTone.MEMORIES_PURPLE)
                    viewModel.clearActiveYouTubeUrl()
                    MaginMusicEngine.resumeAfterMedia()
                }
                RecallTab.YOUTUBE -> {
                    viewModel.startYouTubeTabTransition("Loading YouTube player")
                    MaginMusicEngine.pauseForMedia(musicScope)
                }
                RecallTab.MESSAGES -> {
                    viewModel.clearActiveYouTubeUrl()
                    MaginMusicEngine.resumeAfterMedia()
                }
            }
        } else if (targetTab != RecallTab.YOUTUBE) {
            viewModel.clearActiveYouTubeUrl()
        }
        youtubeOpenSavedFlag = false
        isDockPinned = false
        showDockGlowPulse = false
        showDockRevealTooltip = false
        currentTab = targetTab
        if (targetTab == RecallTab.ADD) {
            showFloatingBars = true
            barRevealNonce++
        }
    }
    // ⚑ LANDMARK: Director → app shell. The Director's Screens tool switches tabs while editing stays on.
    LaunchedEffect(Unit) {
        com.example.engine.studio.StudioEngine.jump.collect { name ->
            RecallTab.entries.firstOrNull { it.name == name }?.let { showSettingsSheet = false; navigateToTab(it) }
        }
    }
    LaunchedEffect(currentTab) { com.example.engine.studio.StudioEngine.reportScreen(currentTab.name) }

    BackHandler(enabled = currentTab != RecallTab.ADD && !isYouTubeFullscreen) {
        navigateToTab(RecallTab.ADD)
    }

    // Deep link absolution://chat?user=<id> → open that DM in the Messages tab.
    LaunchedEffect(incomingChatPeer) {
        val peer = incomingChatPeer?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        openChatId = viewModel.startChatDm(peer)
        navigateToTab(RecallTab.MESSAGES)
        onChatPeerConsumed()
    }

    // In-app toast for new messages that arrive while the user is elsewhere.
    val latestTab by rememberUpdatedState(currentTab)
    val latestOpenChat by rememberUpdatedState(openChatId)
    LaunchedEffect(viewModel) {
        viewModel.chatIncoming.collect { event ->
            if (latestTab != RecallTab.MESSAGES || latestOpenChat != event.conversationId) {
                val who = if (event.title == event.senderName) event.senderName else "${event.senderName} in ${event.title}"
                viewModel.showMessage("💬 $who: ${com.example.ui.chat.previewText(event.text).take(60)}")
            }
        }
    }

    val messagesContent: @Composable () -> Unit = {
        MessagesScreen(
            reducedMotion = settings.reducedMotion,
            myChatId = ChatProtocol.normalizeId(absUid),
            connectionState = chatConnectionState,
            conversations = chatConversations,
            typing = chatTyping,
            presence = chatPresence,
            publicRooms = chatPublicRooms,
            directory = chatDirectory,
            myBadge = chatBadge,
            onSetBadge = viewModel::setChatBadge,
            openConversationId = openChatId,
            onOpenConversation = { openChatId = it },
            messagesFor = viewModel::chatMessages,
            onSend = { conversationId, text, replyTo -> viewModel.sendChatMessage(conversationId, text, replyTo) },
            onReact = viewModel::reactToChatMessage,
            onTyping = viewModel::notifyChatTyping,
            onThreadMounted = viewModel::openChatThread,
            onThreadUnmounted = viewModel::closeChatThread,
            onStartDm = viewModel::startChatDm,
            onJoinRoom = viewModel::joinChatRoom,
            onCreateRoom = viewModel::createPublicChatRoom,
            onDeleteConversation = viewModel::deleteChat,
            onDeleteMessage = viewModel::deleteChatMessage,
            onRetryConnection = viewModel::retryChatConnection,
            onBackToHome = { navigateToTab(RecallTab.ADD) },
            onShowToast = viewModel::showMessage
        )
    }

    val destinations = remember(overdueCount, chatTotalUnread) {
        listOf(
            FloatingNavDestination(
                route = RecallTab.ADD,
                label = RecallTab.ADD.label,
                selectedIcon = Icons.Rounded.AddCircle,
                unselectedIcon = Icons.Outlined.AddCircleOutline,
                testTag = "nav_tab_add"
            ),
            FloatingNavDestination(
                route = RecallTab.MEMORIES,
                label = RecallTab.MEMORIES.label,
                selectedIcon = Icons.Rounded.PhotoLibrary,
                unselectedIcon = Icons.Outlined.PhotoLibrary,
                badgeCount = overdueCount,
                testTag = "nav_tab_memories",
                guideTarget = GuideTarget.NAV_SAVED_TAB
            ),
            FloatingNavDestination(
                route = RecallTab.YOUTUBE,
                label = RecallTab.YOUTUBE.label,
                selectedIcon = Icons.Rounded.PlayCircle,
                unselectedIcon = Icons.Outlined.PlayCircle,
                testTag = "nav_tab_youtube",
                guideTarget = GuideTarget.NAV_YOUTUBE_TAB
            ),
            FloatingNavDestination(
                route = RecallTab.MESSAGES,
                label = RecallTab.MESSAGES.label,
                selectedIcon = Icons.Rounded.Forum,
                unselectedIcon = Icons.Outlined.Forum,
                badgeCount = chatTotalUnread,
                testTag = "nav_tab_messages"
            )
        )
    }


    CompositionLocalProvider(
        LocalGuideTargetRegistrar provides { target, rect ->
            guideTargets[target] = rect
        }
    ) {
        AtmosphericBackdrop(settings = settings, modifier = modifier) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 760.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail && !isYouTubeFullscreen && !isWritingInComposer) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(14.dp))
                        GlowingBrandLogo(size = 38.dp, cornerRadius = 10.dp)
                        Spacer(Modifier.height(20.dp))
                        destinations.forEach { dest ->
                            val selected = currentTab == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    if (dest.badgeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = YtRed, contentColor = Color.White) {
                                                    Text("${dest.badgeCount}")
                                                }
                                            }
                                        ) {
                                            Icon(icon, contentDescription = dest.label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = dest.label)
                                    }
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier
                                    .let { mod ->
                                        if (dest.guideTarget != null) mod.registerGuideTarget(dest.guideTarget) else mod
                                    }
                                    .testTag(dest.testTag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        NavigationRailItem(
                            selected = false,
                            onClick = {
                                settingsInitialBranch = "ROOT"
                                viewModel.triggerMajorHud("Opening Settings", "Customizing themes, HUD & preferences")
                                showSettingsSheet = true
                            },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") },
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    // Main Tab Content (passive tap listener dismisses pinned bottom dock on screen tap)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(currentTab, isDockPinned) {
                                if (currentTab == RecallTab.ADD && isDockPinned) {
                                    awaitEachGesture {
                                        awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        isDockPinned = false
                                        showFloatingBars = false
                                    }
                                }
                            }
                    ) {
                        if (settings.reducedMotion) {
                            TabContent(
                                currentTab = currentTab,
                                viewModel = viewModel,
                                activeName = activeName,
                                activeAvatar = activeAvatar,
                                settings = settings,
                                memoriesState = memoriesState,
                                filteredMemories = filteredMemories,
                                spaces = spaces,
                                filters = filters,
                                captureText = captureText,
                                aiEnabled = aiEnabled,
                                isCapturing = isCapturing,
                                pendingReminderMillis = pendingReminderMillis,
                                pendingSpace = pendingSpace,
                                pendingPhotoUri = pendingPhotoUri,
                                pendingVideoUri = pendingVideoUri,
                                pendingYouTubeUrl = pendingYouTubeUrl,
                                pendingElementMood = pendingElementMood,
                                pendingShadowVault = pendingShadowVault,
                                duplicateYouTubePin = duplicateYouTubePin,
                                clipboardDetectedUrl = clipboardDetectedUrl,
                                musicTrack = currentMusicTrack,
                                isMusicPlaying = isMusicPlaying,
                                shadowVaultUnlocked = shadowVaultUnlocked,
                                briefingText = briefingText,
                                trendingSuggestions = trendingSuggestions,
                                userProfile = userProfile,
                                youtubeOpenSavedFlag = youtubeOpenSavedFlag,
                                activeYouTubeUrl = activeYouTubeUrl,
                                lastPoppedMemoryId = lastPoppedMemoryId,
                                dailyTaskStats = dailyTaskStats,
                                activeReminderCount = activeReminderCount,
                                isDarkTheme = isDarkTheme,
                                onCelebrateDailyGoal = { showDailyGoalAchievedModal = true },
                                onFullscreenChange = { isYouTubeFullscreen = it },
                                onNavigateToTab = navigateToTab,
                                onPreviewMemory = { previewMemoryId = it.id },
                                onOpenMoreOptions = { detailEditMemoryId = it.id },
                                onOpenReminderPicker = { reminderTargetMemory = it },
                                onStartTimer = { item ->
                                    viewModel.startTaskTimer(
                                        taskId = item.id,
                                        taskTitle = item.title,
                                        context = context
                                    )
                                    showTimerSheet = true
                                },
                                onOpenAssistant = {
                                    viewModel.triggerMajorHud("Opening Magin AI", "Full-screen research & vault recall")
                                    showAssistantSheet = true
                                },
                                onOpenMessages = { navigateToTab(RecallTab.MESSAGES) },
                                onOpenProfileSheet = {
                                    showProfileSheet = true
                                },
                                unreadChatsCount = chatTotalUnread,
                                messagesContent = messagesContent,
                                onOpenMusicStudio = {
                                    settingsInitialBranch = "MUSIC_STUDIO"
                                    showSettingsSheet = true
                                },
                                onOpenSettings = {
                                    settingsInitialBranch = "ROOT"
                                    viewModel.triggerMajorHud("Opening Settings", "Customizing themes, HUD & preferences")
                                    showSettingsSheet = true
                                },
                                onRequestShadowUnlock = { showShadowPinDialog = true },
                                onOpenAmbientMixer = { showAmbientMixerDialog = true },
                                onOpenStoryGroup = { title, items -> activeStoryGroup = title to items },
                                onStartBoardPlayAll = { boardName ->
                                    viewModel.startBoardPlayAll(boardName)?.let { first ->
                                        previewMemoryId = first.id
                                    }
                                },
                                onCompareTwoPins = { first, second -> comparePair = first to second },
                                onOpenArcade = { showArcadeDialog = true },
                                onWritingStateChange = { writing ->
                                    isWritingInComposer = writing
                                }
                            )
                        } else {
                            // Tab switch: played by the Theme engine's Transition Studio (Settings →
                            // Transition Studio). Default "Deluxe" = liquid morph from the nav bar; the next
                            // tab arrives from the right, the previous one from the left. The first screen
                            // at launch appears instantly.
                            val tabStep = com.example.engine.transition.rememberNavStep(
                                currentTab, com.example.engine.transition.NavStep(com.example.engine.transition.Moment.TAB, 1)
                            ) { from, to -> com.example.engine.transition.NavStep(com.example.engine.transition.Moment.TAB, if (to.ordinal >= from.ordinal) 1 else -1) }
                            val tabFx = com.example.engine.transition.rememberResolvedTransition(tabStep, settings.reducedMotion)
                            // The Watch tab hosts a WebView: when it's the screen arriving or leaving, both screens
                            // use the WebView-safe version of the transition (shaped clips / blur crash WebViews).
                            val tabHist = remember { arrayOf(currentTab, currentTab) }
                            if (tabHist[0] != currentTab) { tabHist[1] = tabHist[0]; tabHist[0] = currentTab }
                            val webSafeTabs = currentTab == RecallTab.YOUTUBE || tabHist[1] == RecallTab.YOUTUBE
                            AnimatedContent(
                                targetState = currentTab,
                                transitionSpec = { com.example.engine.transition.absContentTransform(tabFx) },
                                label = "tab_switch"
                            ) { tab ->
                              Box(
                                modifier = Modifier.fillMaxSize().then(absTransition(tabFx, webSafe = webSafeTabs))
                              ) {
                                TabContent(
                                    currentTab = tab,
                                    viewModel = viewModel,
                                    activeName = activeName,
                                    activeAvatar = activeAvatar,
                                    settings = settings,
                                    memoriesState = memoriesState,
                                    filteredMemories = filteredMemories,
                                    spaces = spaces,
                                    filters = filters,
                                    captureText = captureText,
                                    aiEnabled = aiEnabled,
                                    isCapturing = isCapturing,
                                    pendingReminderMillis = pendingReminderMillis,
                                    pendingSpace = pendingSpace,
                                    pendingPhotoUri = pendingPhotoUri,
                                    pendingVideoUri = pendingVideoUri,
                                    pendingYouTubeUrl = pendingYouTubeUrl,
                                    pendingElementMood = pendingElementMood,
                                    pendingShadowVault = pendingShadowVault,
                                    duplicateYouTubePin = duplicateYouTubePin,
                                    clipboardDetectedUrl = clipboardDetectedUrl,
                                    musicTrack = currentMusicTrack,
                                    isMusicPlaying = isMusicPlaying,
                                    shadowVaultUnlocked = shadowVaultUnlocked,
                                    briefingText = briefingText,
                                    trendingSuggestions = trendingSuggestions,
                                    userProfile = userProfile,
                                    youtubeOpenSavedFlag = youtubeOpenSavedFlag,
                                    activeYouTubeUrl = activeYouTubeUrl,
                                    lastPoppedMemoryId = lastPoppedMemoryId,
                                    dailyTaskStats = dailyTaskStats,
                                    activeReminderCount = activeReminderCount,
                                    isDarkTheme = isDarkTheme,
                                    onCelebrateDailyGoal = { showDailyGoalAchievedModal = true },
                                    onFullscreenChange = { isYouTubeFullscreen = it },
                                    onNavigateToTab = navigateToTab,
                                    onPreviewMemory = { previewMemoryId = it.id },
                                    onOpenMoreOptions = { detailEditMemoryId = it.id },
                                    onOpenReminderPicker = { reminderTargetMemory = it },
                                    onStartTimer = { item ->
                                        viewModel.startTaskTimer(
                                            taskId = item.id,
                                            taskTitle = item.title,
                                            context = context
                                        )
                                        showTimerSheet = true
                                    },
                                    onOpenAssistant = {
                                        viewModel.triggerMajorHud("Opening Magin AI", "Full-screen research & vault recall")
                                        showAssistantSheet = true
                                    },
                                    onOpenMessages = { navigateToTab(RecallTab.MESSAGES) },
                                    onOpenProfileSheet = {
                                        showProfileSheet = true
                                    },
                                    unreadChatsCount = chatTotalUnread,
                                    messagesContent = messagesContent,
                                    onOpenMusicStudio = {
                                        settingsInitialBranch = "MUSIC_STUDIO"
                                        showSettingsSheet = true
                                    },
                                    onOpenSettings = {
                                        settingsInitialBranch = "ROOT"
                                        viewModel.triggerMajorHud("Opening Settings", "Customizing themes, HUD & preferences")
                                        showSettingsSheet = true
                                    },
                                    onRequestShadowUnlock = { showShadowPinDialog = true },
                                    onOpenAmbientMixer = { showAmbientMixerDialog = true },
                                    onOpenStoryGroup = { title, items -> activeStoryGroup = title to items },
                                    onStartBoardPlayAll = { boardName ->
                                        viewModel.startBoardPlayAll(boardName)?.let { first ->
                                            previewMemoryId = first.id
                                        }
                                    },
                                    onCompareTwoPins = { first, second -> comparePair = first to second },
                                    onOpenArcade = { showArcadeDialog = true },
                                    onWritingStateChange = { writing ->
                                        isWritingInComposer = writing
                                    }
                                )
                              }
                            }
                        }
                    }

                    // Transparent Bottom Bar — ACTIVE ON PLUS TAB ONLY WHEN NOT WRITING (6.5s auto-fade or pinned)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = currentTab == RecallTab.ADD && showFloatingBars && !useRail && !isWritingInComposer,
                        enter = androidx.compose.animation.fadeIn(tween(260, easing = InkMotion.EaseOut)) +
                            androidx.compose.animation.slideInVertically(tween(420, easing = InkMotion.EaseOut)) { it / 3 },
                        exit = androidx.compose.animation.fadeOut(tween(180, easing = InkMotion.EaseIn)) +
                            androidx.compose.animation.slideOutVertically(tween(220, easing = InkMotion.EaseIn)) { it / 4 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            // Float just above the system navigation bar (Pinterest-style), never over it.
                            .navigationBarsPadding()
                            .padding(bottom = 10.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().absEditable("home.dock", "Bottom dock")) {
                            FloatingMiniTimerBar(
                                timerState = taskTimerState,
                                onExpand = { showTimerSheet = true }
                            )
                            FloatingGlassNavBar(
                                destinations = destinations,
                                currentRoute = currentTab,
                                onSelect = navigateToTab
                            )
                        }
                    }

                    // Freeform Draggable Top-Left Corner Control (saves location across sessions):
                    // - On Plus Tab: pins/toggles floating bottom bar (+ neon halo & tooltip after 6.5s fade)
                    // - On YouTube / Memory: sleek Back button returning to Plus Tab
                    if (!isYouTubeFullscreen && !isWritingInComposer && currentTab != RecallTab.MESSAGES) {
                        DraggableCornerButton(
                            currentTab = currentTab,
                            showFloatingBars = showFloatingBars,
                            showDockGlowPulse = showDockGlowPulse,
                            showDockRevealTooltip = showDockRevealTooltip,
                            initialOffsetX = settings.backButtonOffsetX,
                            initialOffsetY = settings.backButtonOffsetY,
                            onOffsetChanged = viewModel::setBackButtonOffset,
                            onClick = {
                                if (currentTab == RecallTab.ADD) {
                                    showDockGlowPulse = false
                                    showDockRevealTooltip = false
                                    val next = !showFloatingBars
                                    showFloatingBars = next
                                    isDockPinned = next
                                    if (next) barRevealNonce++
                                } else {
                                    navigateToTab(RecallTab.ADD)
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(start = 12.dp, top = if (currentTab == RecallTab.ADD) 4.dp else 8.dp)
                                .let { mod ->
                                    if (currentTab == RecallTab.ADD) mod.registerGuideTarget(GuideTarget.DOCK_TOGGLE) else mod
                                }
                                .absEditable("home.corner", "Corner button")
                        )
                    }
                }
            }

            // Full-Screen Gemini AI Overlay (rendered in-window so imePadding & bottom input bar work smoothly)
            if (showAssistantSheet) {
                AiAssistantSheet(
                    messages = assistantMessages,
                    assistantState = assistantState,
                    searchEngine = settings.searchEngine,
                    activeModelLabel = activeAiModelLabel,
                    onAsk = { q, imgUri -> viewModel.askAssistant(q, imgUri, context) },
                    onResetChat = { viewModel.resetAssistantChat() },
                    onClearError = { viewModel.clearAssistantError() },
                    onSaveImageToMemory = { imgUrl, q -> viewModel.saveImageDiscoveryMemory(imgUrl, q) },
                    onUndoAutoSavedMemory = viewModel::undoAutoSavedMemory,
                    onSaveIdeaAsMemory = viewModel::saveAssistantIdeaAsMemory,
                    onDismiss = { showAssistantSheet = false },
                    threads = maginThreads,
                    currentThreadId = currentMaginThreadId,
                    pendingDeletedThread = pendingDeletedMaginThread,
                    onOpenThread = { id -> viewModel.openMaginThread(id) },
                    onRenameThread = { id, t -> viewModel.renameMaginThread(id, t) },
                    onTogglePinThread = { id -> viewModel.toggleMaginThreadPin(id) },
                    onDeleteThread = { id -> viewModel.deleteMaginThread(id) },
                    onUndoDeleteThread = { viewModel.undoDeleteMaginThread() },
                    threadTranscript = { id -> viewModel.maginThreadTranscript(id) },
                    searchThreads = { q -> viewModel.searchMaginThreads(q) },
                    onFeedback = { id, v -> viewModel.setAssistantFeedback(id, v) },
                    onRegenerate = { viewModel.regenerateLastAnswer(context) },
                    userName = viewModel.currentDisplayName
                )
            }

            // Floating Draggable Corner Mini-Player (stays active across tabs when minimized)
            val activeMiniPlayer = miniPlayerMemory
            val inSystemPip = com.example.util.PipController.isInPipMode
            if (activeMiniPlayer != null && previewMemoryId == null && !isYouTubeFullscreen) {
                if (inSystemPip) {
                    // System PiP window: hide the app UI behind the video.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    )
                }
                FloatingMiniPlayer(
                    pipMode = inSystemPip,
                    memory = activeMiniPlayer,
                    initialOffsetX = settings.miniPlayerOffsetX,
                    initialOffsetY = settings.miniPlayerOffsetY,
                    onOffsetSaved = viewModel::setMiniPlayerOffset,
                    onExpand = { m ->
                        viewModel.closeMiniPlayer()
                        previewMemoryId = m.id
                    },
                    onClose = viewModel::closeMiniPlayer,
                    modifier = if (inSystemPip) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 14.dp, bottom = 92.dp)
                    }
                )
            }

            // Floating compact toast pill: rises in and sinks out like ink, spinning mini shuriken for saves
            AnimatedVisibility(
                visible = !snackbarMessage.isNullOrBlank(),
                enter = com.example.ui.components.InkTransitions.riseIn(),
                exit = com.example.ui.components.InkTransitions.sinkOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 86.dp)
            ) {
                val toastText = snackbarMessage ?: lastRenderedToast
                val showShuriken = toastText.contains("Saved", ignoreCase = true) ||
                    toastText.contains("Kunai", ignoreCase = true) ||
                    toastText.contains("Pin", ignoreCase = true) ||
                    toastText.contains("Star", ignoreCase = true) ||
                    toastText.contains("Shuriken", ignoreCase = true)
                val toastSpinTransition = rememberInfiniteTransition(label = "toast_shuriken_spin")
                val toastSpinAngle by toastSpinTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
                    label = "toast_shuriken_angle"
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    tonalElevation = 6.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        if (showShuriken) {
                            NarutoShurikenIcon(
                                modifier = Modifier.size(18.dp),
                                rotationDegrees = toastSpinAngle
                            )
                        }
                        Text(
                            text = toastText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

                // First-Launch Interactive Pointing & Moving Guide
                if (isWalkthroughActive) {
                    FirstLaunchGuideOverlay(
                        targetBoundsInRoot = guideTargets,
                        hasDockToggle = !useRail,
                        reducedMotion = settings.reducedMotion,
                        onComplete = { viewModel.markWalkthroughCompleted() }
                    )
                }

                // Center Neon Ichigo Logo + Ink-Written HUD (non-blocking across main canvas)
                if (!showSettingsSheet) {
                    NeonIchigoActionHud(
                        event = actionPulse,
                        reducedMotion = settings.reducedMotion,
                        majorDurationSeconds = settings.hudDurationSeconds,
                        minorDurationSeconds = settings.minorHudDurationSeconds,
                        minorDismissable = settings.minorHudDismissable,
                        isHoldingUntilReady = currentTab == RecallTab.YOUTUBE && isYouTubeLoadPending,
                        onFinished = viewModel::clearActionPulse
                    )
                }
            }
        }
    }

    // Pinterest Full-Screen Pin Detail Preview
    previewMemory?.let { item ->
        PinterestPinDetailDialog(
            item = item,
            allMemories = allMemories,
            creatorName = activeName,
            creatorAvatarUri = activeAvatar,
            settings = settings,
            onSelectRelated = { related -> previewMemoryId = related.id },
            onOpenComplexSettings = { target -> detailEditMemoryId = target.id },
            onToggleArchive = { target -> viewModel.toggleCompleted(target) },
            onOpenReminderPicker = { target -> reminderTargetMemory = target },
            onOpenYouTube = viewModel::openYouTubeVideoInApp,
            onAddTimestampPin = viewModel::addTimestampPin,
            onShowToast = viewModel::showMessage,
            spaces = spaces,
            onAssignToBoard = viewModel::assignMemoryToBoard,
            onUpdateElementAndShadow = viewModel::updateMemoryElementAndShadow,
            onMinimizeToMiniPlayer = { m ->
                previewMemoryId = null
                viewModel.minimizeToMiniPlayer(m)
            },
            boardQueue = boardPlayQueue,
            boardQueueIndex = boardQueueIndex,
            onAdvanceBoardQueue = { delta ->
                val next = viewModel.advanceBoardPlayQueue(delta)
                if (next != null) {
                    previewMemoryId = next.id
                }
            },
            onSetAsProfileAvatar = { uri ->
                viewModel.updateProfileAvatar(uri)
                viewModel.showMessage("Synced profile avatar across vault & MQTT")
            },
            onDismiss = {
                previewMemoryId = null
                viewModel.stopBoardPlayQueue()
            }
        )
    }

    // Complex Memory Settings & Full Edit Sheet (`•••`)
    detailEditMemory?.let { item ->
        MemoryDetailSheet(
            item = item,
            currentUserId = viewModel.currentUserId,
            spaces = spaces,
            searchEngine = settings.searchEngine,
            isReorganizing = reorganizingId == item.id,
            onDismiss = { detailEditMemoryId = null },
            onSave = { title, content, cat, status, actionable, tags, subtasks, space, remMillis ->
                viewModel.updateMemoryFull(
                    memory = item,
                    title = title,
                    content = content,
                    category = cat,
                    status = status,
                    actionableTask = actionable,
                    tags = tags,
                    subtasks = subtasks,
                    space = space,
                    reminderMillis = remMillis
                )
            },
            onReorganizeWithAi = { viewModel.reorganizeWithAi(item) },
            onDelete = {
                if (previewMemoryId == item.id) previewMemoryId = null
                viewModel.deleteMemory(item.id)
            },
            onAddCollaborator = { uid -> viewModel.addCollaboratorToMemory(item, uid) },
            onRemoveCollaborator = { uid -> viewModel.removeCollaboratorFromMemory(item, uid) },
            onOpenYouTube = viewModel::openYouTubeVideoInApp,
            onSetAsProfileAvatar = { uri ->
                viewModel.updateProfileAvatar(uri)
                viewModel.showMessage("Synced profile avatar across vault & MQTT")
            }
        )
    }

    // Quick Reminder Picker
    reminderTargetMemory?.let { target ->
        ReminderPickerDialog(
            initialMillis = target.reminderAtMillis,
            onSelectMillis = { millis -> viewModel.updateReminder(target, millis) },
            onDismiss = { reminderTargetMemory = null }
        )
    }

    // Hierarchical Branch Settings + Stylized Absolute Magin Codex
    if (showSettingsSheet) {
        SettingsSheet(
            userProfile = userProfile,
            displayName = activeName,
            userId = viewModel.currentUserId,
            isGuestMode = viewModel.isGuestMode,
            settings = settings,
            viewModel = viewModel,
            allUsers = allUsers,
            initialBranchKey = settingsInitialBranch,
            onShareWithUser = { targetUser ->
                val firstMemory = allMemories.firstOrNull { it.ownerId == viewModel.currentUserId }
                if (firstMemory != null) {
                    viewModel.addCollaboratorToMemory(firstMemory, targetUser.userId)
                    viewModel.showMessage("Shared '${firstMemory.title}' with ${targetUser.displayName}")
                } else {
                    viewModel.showMessage("User ID: ${targetUser.userId} (save a memory first to share)")
                }
            },
            onMessageChatUser = { peer ->
                showSettingsSheet = false
                openChatId = viewModel.startChatDm(peer)
                navigateToTab(RecallTab.MESSAGES)
            },
            onOpenCommunity = {
                showSettingsSheet = false
                navigateToTab(RecallTab.MESSAGES)
            },
            onConnectGoogle = onConnectGoogle,
            onSignOut = onSignOut,
            onReplayWalkthrough = {
                currentTab = RecallTab.ADD
                showFloatingBars = true
                barRevealNonce++
                viewModel.replayWalkthrough()
            },
            onDismiss = {
                showSettingsSheet = false
                settingsInitialBranch = "ROOT"
            }
        )
    }

    if (showProfileSheet) {
        ProfileIdentitySheet(
            absUid = absUid,
            shinobiHandle = settings.shinobiHandle,
            avatarUri = activeAvatar,
            chatId = viewModel.chatId,
            conversationCount = chatConversations.size,
            totalSavedPins = allMemories.size,
            totalBoards = spaces.size,
            onUpdateShinobiHandle = { viewModel.updateShinobiHandle(it) },
            onUpdateAvatarUri = viewModel::updateProfileAvatar,
            onOpenMessages = {
                showProfileSheet = false
                navigateToTab(RecallTab.MESSAGES)
            },
            onShowToast = viewModel::showMessage,
            onDismiss = { showProfileSheet = false }
        )
    }

    // Cloud Friends Directory (optional secondary dialog for signed-in Google users)
    vaultDropTarget?.let { targetUser ->
        val peerChatId = remember(targetUser.userId, chatDirectory) { viewModel.chatIdForAccount(targetUser.userId.ifBlank { targetUser.id }) }
        val targetName = targetUser.displayName.ifBlank { "this user" }
        com.example.ui.components.VaultDropDialog(
            targetName = targetName,
            canDeliver = !peerChatId.isNullOrBlank(),
            onDeliver = { item ->
                val peer = peerChatId ?: return@VaultDropDialog
                val engine = com.example.chat.ChatEngine.get(context)
                val token = com.example.social.SocialTokens.encode("drop", item.toDrop(engine.currentUserName.ifBlank { "A friend" }))
                engine.sendDirect(peer, targetName, token)
                com.example.social.XpLedger.add(5, "vault_drop")
            },
            onShareMemoryInstead = {
                val firstMemory = allMemories.firstOrNull { it.ownerId == viewModel.currentUserId }
                if (firstMemory != null) {
                    viewModel.addCollaboratorToMemory(firstMemory, targetUser.userId)
                    viewModel.showMessage("Shared '${firstMemory.title}' with ${targetUser.displayName}")
                } else {
                    viewModel.showMessage("User ID: ${targetUser.userId} (save a memory first to share)")
                }
            },
            onDismiss = { vaultDropTarget = null }
        )
    }

    if (showCloudFriendsDialog) {
        EdgeToEdgeDialog(
            onDismissRequest = { showCloudFriendsDialog = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            BackHandler { showCloudFriendsDialog = false }
            ImmersiveDialogSystemBarsEffect()

            Surface(
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(0.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Connected Friends",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { showCloudFriendsDialog = false },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                    }
                    HorizontalDivider()
                    DiscoverUsersScreen(
                        currentUserId = viewModel.currentUserId,
                        users = allUsers,
                        onConnectUser = { targetUser -> vaultDropTarget = targetUser },
                        onCopiedMessage = { msg -> viewModel.showMessage(msg) },
                        chatIdForAccount = remember(chatDirectory) { { uid: String -> viewModel.chatIdForAccount(uid) } },
                        onMessageUser = { peer ->
                            showCloudFriendsDialog = false
                            openChatId = viewModel.startChatDm(peer)
                            navigateToTab(RecallTab.MESSAGES)
                        }
                    )
                }
            }
        }
    }

    if (showArcadeDialog) {
        ArcadeDialog(
            onShowToast = viewModel::showMessage,
            onDismiss = { showArcadeDialog = false }
        )
    }

    // Self-Reminder Alarm / Timer Sheet
    if (showTimerSheet) {
        TaskTimerSheet(
            viewModel = viewModel,
            timerState = taskTimerState,
            onDismiss = { showTimerSheet = false }
        )
    }

    AlarmRingingDialog(
        timerState = taskTimerState,
        onCompleteTask = {
            val tid = taskTimerState.taskId
            viewModel.dismissAlarm(context)
            if (tid != null) {
                allMemories.firstOrNull { it.id == tid }?.let { mem ->
                    viewModel.toggleCompleted(mem)
                }
            }
        },
        onExtend5Mins = { viewModel.extendTimer5Minutes(context) },
        onDismissAlarm = { viewModel.dismissAlarm(context) }
    )

    if (showDailyGoalAchievedModal) {
        DailyGoalAchievedModal(
            completedTasks = dailyTaskStats.completedTasks,
            totalTasks = dailyTaskStats.totalTasks,
            reducedMotion = settings.reducedMotion,
            onDismiss = { showDailyGoalAchievedModal = false }
        )
    }

    if (showAmbientMixerDialog) {
        AmbientMixerDialog(
            initialRain = settings.ambientRainVolume,
            initialVinyl = settings.ambientVinylVolume,
            initialCyber = settings.ambientCyberVolume,
            onLevelsChanged = viewModel::setAmbientVolumes,
            onDismiss = { showAmbientMixerDialog = false }
        )
    }

    gachaMemory?.let { rolled ->
        GachaRecallModal(
            memory = rolled,
            onPullAgain = viewModel::pullRandomGachaMemory,
            onOpenPin = { target ->
                viewModel.dismissGachaMemory()
                previewMemoryId = target.id
            },
            onDismiss = viewModel::dismissGachaMemory
        )
    }

    if (showShadowPinDialog) {
        ShadowVaultPinDialog(
            expectedPin = settings.shadowVaultPin,
            onUnlocked = {
                showShadowPinDialog = false
                viewModel.unlockShadowVault()
            },
            onDismiss = { showShadowPinDialog = false }
        )
    }

    activeStoryGroup?.let { (storyTitle, storyItems) ->
        VaultStoryViewerDialog(
            storyTitle = storyTitle,
            memories = storyItems,
            onOpenPin = { target ->
                activeStoryGroup = null
                previewMemoryId = target.id
            },
            onDismiss = { activeStoryGroup = null }
        )
    }

    comparePair?.let { (first, second) ->
        SplitCompareDialog(
            first = first,
            second = second,
            onDismiss = { comparePair = null }
        )
    }
}

@Composable
private fun TabContent(
    currentTab: RecallTab,
    viewModel: RecallViewModel,
    activeName: String,
    activeAvatar: String?,
    settings: AppSettings,
    memoriesState: UiState<List<MemoryItem>>,
    filteredMemories: List<MemoryItem>,
    spaces: List<SharedList>,
    filters: com.example.ui.WorkspaceFilters,
    captureText: String,
    aiEnabled: Boolean,
    isCapturing: Boolean,
    pendingReminderMillis: Long?,
    pendingSpace: SharedList?,
    pendingPhotoUri: String?,
    pendingVideoUri: String?,
    pendingYouTubeUrl: String?,
    pendingElementMood: ElementMood?,
    pendingShadowVault: Boolean,
    duplicateYouTubePin: MemoryItem?,
    clipboardDetectedUrl: String?,
    musicTrack: MusicTrack,
    isMusicPlaying: Boolean,
    shadowVaultUnlocked: Boolean,
    briefingText: String?,
    trendingSuggestions: List<TrendingSuggestion>,
    userProfile: UserProfile?,
    youtubeOpenSavedFlag: Boolean,
    activeYouTubeUrl: String?,
    lastPoppedMemoryId: String?,
    dailyTaskStats: DailyTaskStats,
    activeReminderCount: Int,
    isDarkTheme: Boolean,
    onCelebrateDailyGoal: () -> Unit,
    onFullscreenChange: (Boolean) -> Unit,
    onNavigateToTab: (RecallTab) -> Unit,
    onPreviewMemory: (MemoryItem) -> Unit,
    onOpenMoreOptions: (MemoryItem) -> Unit,
    onOpenReminderPicker: (MemoryItem) -> Unit,
    onStartTimer: (MemoryItem) -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenProfileSheet: () -> Unit,
    unreadChatsCount: Int,
    messagesContent: @Composable () -> Unit,
    onOpenMusicStudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestShadowUnlock: () -> Unit,
    onOpenAmbientMixer: () -> Unit,
    onOpenStoryGroup: (String, List<MemoryItem>) -> Unit,
    onStartBoardPlayAll: (String) -> Unit,
    onCompareTwoPins: (MemoryItem, MemoryItem) -> Unit,
    onOpenArcade: () -> Unit,
    onWritingStateChange: (Boolean) -> Unit
) {
    when (currentTab) {
        RecallTab.ADD -> AddMemoryScreen(
            displayName = activeName,
            avatarUri = activeAvatar,
            captureText = captureText,
            pendingPhotoUri = pendingPhotoUri,
            pendingVideoUri = pendingVideoUri,
            pendingYouTubeUrl = pendingYouTubeUrl,
            pendingReminderMillis = pendingReminderMillis,
            spaces = spaces,
            pendingSpace = pendingSpace,
            aiAutoOrganizeEnabled = aiEnabled,
            isCapturing = isCapturing,
            settings = settings,
            trendingSuggestions = trendingSuggestions,
            previewInsightProvider = { txt, hasPhoto, yt ->
                viewModel.previewLocalAiOrganization(txt, hasPhoto, yt)
            },
            onTextChange = viewModel::onCaptureTextChange,
            onPhotoPicked = viewModel::setPendingPhotoUri,
            onVideoPicked = viewModel::setPendingVideoUri,
            onYouTubeUrlChange = viewModel::setPendingYouTubeUrl,
            onSelectSpace = viewModel::setPendingSpace,
            onCreateSpace = viewModel::createSharedList,
            onToggleAi = viewModel::toggleAiAutoOrganize,
            onCycleFont = viewModel::cycleFontStylePreset,
            onSelectReminderPreset = viewModel::setPendingReminderPreset,
            onSelectReminderMillis = viewModel::setPendingReminderMillis,
            onApplyTrendingSuggestion = viewModel::applyTrendingSuggestion,
            onSaveMemory = {
                viewModel.captureMemory(onSaved = {
                    onNavigateToTab(RecallTab.MEMORIES)
                })
            },
            onGoToMemTab = { onNavigateToTab(RecallTab.MEMORIES) },
            onOpenAssistant = onOpenAssistant,
            onUpdateAvatar = viewModel::updateProfileAvatar,
            onSaveImageMemory = { imgUrl, q -> viewModel.saveImageDiscoveryMemory(imgUrl, q) },
            onWritingStateChange = onWritingStateChange,
            pendingElementMood = pendingElementMood,
            onSelectElementMood = viewModel::setPendingElementMood,
            pendingShadowVault = pendingShadowVault,
            onToggleShadowVault = viewModel::setPendingShadowVault,
            duplicateYouTubePin = duplicateYouTubePin,
            onOpenDuplicatePin = onPreviewMemory,
            onDismissDuplicateGuard = viewModel::dismissDuplicateYouTubeGuard,
            clipboardDetectedUrl = clipboardDetectedUrl,
            onUseClipboardUrl = viewModel::applyClipboardYouTubeUrl,
            onDismissClipboardUrl = viewModel::dismissClipboardDetectedUrl
        )

        RecallTab.MEMORIES -> MemoriesScreen(
            memoriesState = memoriesState,
            filteredMemories = filteredMemories,
            spaces = spaces,
            filters = filters,
            briefingText = briefingText,
            settings = settings,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSelectCategory = viewModel::selectCategoryFilter,
            onSelectReminderFilter = viewModel::selectReminderFilter,
            onSelectSpaceFilter = viewModel::selectSpaceFilter,
            onToggleLayout = {
                val next = if (settings.memoriesLayout == MemoriesLayoutMode.GRID) {
                    MemoriesLayoutMode.FEED
                } else {
                    MemoriesLayoutMode.GRID
                }
                viewModel.setMemoriesLayout(next)
            },
            onOpenAssistant = onOpenAssistant,
            onRefreshBriefing = viewModel::refreshBriefing,
            onMemoryClick = onPreviewMemory,
            onOpenMoreOptions = onOpenMoreOptions,
            onToggleCompleted = viewModel::toggleCompleted,
            onOpenReminderPicker = onOpenReminderPicker,
            onStartTimer = onStartTimer,
            onGoToAddTab = { onNavigateToTab(RecallTab.ADD) },
            onOpenYouTube = viewModel::openYouTubeVideoInApp,
            onOpenMessages = onOpenMessages,
            onOpenProfileSheet = onOpenProfileSheet,
            avatarUri = activeAvatar,
            unreadChatsCount = unreadChatsCount,
            onOpenMusicStudio = onOpenMusicStudio,
            onOpenSettings = onOpenSettings,
            lastPoppedMemoryId = lastPoppedMemoryId,
            dailyTaskStats = dailyTaskStats,
            onCelebrateDailyGoal = onCelebrateDailyGoal,
            onSaveImageMemory = viewModel::saveImageDiscoveryMemory,
            activeReminderCount = activeReminderCount,
            isDarkTheme = isDarkTheme,
            onToggleTheme = {
                val next = if (isDarkTheme) AppThemeMode.CLEAN_LIGHT else AppThemeMode.DELUXE
                viewModel.setThemeMode(next)
            },
            onDeleteMemory = { viewModel.deleteMemory(it.id) },
            backButtonNearTopLeft = settings.backButtonOffsetX < 64f && settings.backButtonOffsetY < 64f,
            musicTrack = musicTrack,
            isMusicPlaying = isMusicPlaying,
            onToggleMusicPlayPause = viewModel::toggleMusicPlayPause,
            onPrevMusicTrack = { viewModel.stepMusicTrack(-1) },
            onNextMusicTrack = { viewModel.stepMusicTrack(1) },
            shadowVaultUnlocked = shadowVaultUnlocked,
            onRequestShadowVaultUnlock = onRequestShadowUnlock,
            onLockShadowVault = viewModel::lockShadowVault,
            onSelectShadowTab = viewModel::setShadowVaultViewActive,
            onSelectElementFilter = viewModel::selectElementFilter,
            onOpenGacha = viewModel::pullRandomGachaMemory,
            onOpenAmbientMixer = onOpenAmbientMixer,
            onOpenStoryGroup = onOpenStoryGroup,
            onStartBoardPlayAll = onStartBoardPlayAll,
            onCompareTwoPins = onCompareTwoPins,
            onOpenArcade = onOpenArcade,
            onBatchMoveToBoard = viewModel::batchMoveToBoard,
            onBatchSetElement = viewModel::batchSetElementMood,
            onBatchDelete = viewModel::batchDeleteMemories
        )

        RecallTab.YOUTUBE -> YouTubeScreen(
            userProfile = userProfile,
            settings = settings,
            initialSubTabSaved = youtubeOpenSavedFlag,
            targetUrlToLoad = activeYouTubeUrl,
            onTargetUrlConsumed = viewModel::clearActiveYouTubeUrl,
            onPageLoadFinished = { viewModel.markYouTubeLoadFinished() },
            onFullscreenChange = onFullscreenChange,
            onStarYouTube = viewModel::starYouTubeItem,
            onRemoveVideo = viewModel::removeSavedVideo,
            onMessage = viewModel::showMessage
        )

        RecallTab.MESSAGES -> messagesContent()
    }
}
