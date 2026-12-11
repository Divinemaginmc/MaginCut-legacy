package com.example.ui.components

import com.example.R
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.AccentPalette
import com.example.model.AlarmSoundPreference
import com.example.model.AppSettings
import com.example.model.AppStartJingle
import com.example.model.AppThemeMode
import com.example.model.BackdropMode
import com.example.model.FontScalePreset
import com.example.model.FontStylePreset
import com.example.model.MemoriesLayoutMode
import com.example.model.MusicTrack
import com.example.model.SearchEngineOption
import com.example.model.UserProfile
import com.example.model.YouTubePlaybackMode
import com.example.model.YouTubeStarBehavior
import com.example.ui.RecallViewModel
import com.example.ui.screens.DiscoverUsersScreen
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.YtBlue
import com.example.ui.theme.YtEmerald
import com.example.ui.theme.YtRed
import kotlin.math.roundToInt

private enum class SettingsTopTab {
    SETTINGS,
    USERS
}

private enum class SettingsBranch(val title: String, val subtitle: String) {
    ROOT("Settings", "Customize every layer of Absolution"),
    APPEARANCE("Appearance & Theme", "Themes, accents, writing fonts & motion speed"),
    BACKDROP("Backdrop & Glass", "Canvas imagery, blur depth, glass opacity & watermark"),
    YOUTUBE("YouTube & Star (★)", "Capture rules & saved clip playback behavior"),
    AI_SEARCH("AI & Search Discovery", "Auto-organize, ink hints, recalls & search engine"),
    MUSIC_STUDIO("Music & Start Sound", "Generated tracks, looping studio audio & phone startup chimes"),
    ALARMS("Alarm & Recall Chimes", "Self-reminder chimes & timer feedback"),
    ACCOUNT_VAULT("Account & Cloud Vault", "Profile photo, Google sync, friends & vault"),
    CODEX("Absolution Codex", "The living architecture of arcane sovereignty"),
    ENGINES("AbsoluteMagin Engines", "Engines, versions, storage cleanup & Experimental"),
    TRANSITIONS("Transition Studio", "Edit every screen transition like a video editor"),
    DIRECTOR("Absolution Director 🔑", "Owner editor: edit placement, looks, motion & text of the whole app"),
    HELP_DATA("Help, privacy & data", "Report a problem · Data Saver · Smoothness · Reminders · Updates · Delete account")
}

private data class BranchTileSpec(
    val branch: SettingsBranch,
    val icon: ImageVector,
    val badgeBg: Color,
    val badgeTint: Color,
    val keywords: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    userProfile: UserProfile?,
    displayName: String,
    userId: String,
    isGuestMode: Boolean,
    settings: AppSettings,
    viewModel: RecallViewModel,
    allUsers: List<UserProfile> = emptyList(),
    initialBranchKey: String = "ROOT",
    onShareWithUser: (UserProfile) -> Unit = {},
    onMessageChatUser: ((String) -> Unit)? = null,
    onOpenCommunity: () -> Unit,
    onConnectGoogle: () -> Unit,
    onSignOut: () -> Unit,
    onReplayWalkthrough: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val actionPulse by viewModel.actionPulse.collectAsStateWithLifecycle()
    val currentMusicTrack by viewModel.currentMusicTrack.collectAsStateWithLifecycle()
    val isMusicPlaying by viewModel.isMusicPlaying.collectAsStateWithLifecycle()
    val chatDirectory by viewModel.chatDirectory.collectAsStateWithLifecycle()
    val chatIdLookup: (String) -> String? = remember(chatDirectory) { { uid -> viewModel.chatIdForAccount(uid) } }

    var selectedTopTab by rememberSaveable(initialBranchKey) {
        mutableStateOf(
            if (initialBranchKey == "USERS") SettingsTopTab.USERS else SettingsTopTab.SETTINGS
        )
    }
    var activeBranch by rememberSaveable(initialBranchKey) {
        mutableStateOf(
            SettingsBranch.entries.firstOrNull { it.name == initialBranchKey } ?: SettingsBranch.ROOT
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var expandedItemId by remember { mutableStateOf<String?>(null) }
    var expandedChapterId by remember { mutableStateOf<String?>("sovereignty") }
    var expandedSubsectionId by remember { mutableStateOf<String?>("beyond_incantation") }

    var nameInput by remember(userProfile?.displayName, displayName) {
        mutableStateOf(userProfile?.displayName?.ifBlank { displayName } ?: displayName)
    }
    var watermarkInput by remember(settings.watermarkText) {
        mutableStateOf(settings.watermarkText)
    }
    var confirmClearVault by remember { mutableStateOf(false) }
    var showJsonRestoreDialog by remember { mutableStateOf(false) }
    var restoreJsonInput by remember { mutableStateOf("") }
    var showSetShadowPinDialog by remember { mutableStateOf(false) }

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.updateProfileAvatar(uri.toString())
    }

    val customBackdropPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.setCustomBackdropUri(uri.toString())
    }

    val saveCapsuleJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportVaultBackupToUri(context, uri)
    }

    val importCapsuleJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importVaultBackupFromUri(context, uri)
    }

    val branchTiles = remember {
        listOf(
            BranchTileSpec(
                branch = SettingsBranch.HELP_DATA,
                icon = Icons.Rounded.Settings,
                badgeBg = Color(0xFF7DFFAF),
                badgeTint = Color(0xFF2BE4FF),
                keywords = "help report problem bug feedback privacy data saver gps location exif video autoplay smoothness refresh 90 120 hz quality reminders alarms exact update version film download delete account"
            ),
            BranchTileSpec(
                branch = SettingsBranch.DIRECTOR,
                icon = Icons.Rounded.AutoFixHigh,
                badgeBg = Color(0xFFFFD23F),
                badgeTint = Color(0xFFFF1F8F),
                keywords = "director admin owner editor edit capcut placement position move scale rotate layout composition animation motion speed welcome intro text effect publish"
            ),
            BranchTileSpec(
                branch = SettingsBranch.ENGINES,
                icon = Icons.Rounded.Memory,
                badgeBg = Color(0xFFFF1F8F),
                badgeTint = Color(0xFFFF7AC0),
                keywords = "engine engines absolutemagin magin-x version update about experimental performance fps hud storage cache clean optimise animation text theme"
            ),
            BranchTileSpec(
                branch = SettingsBranch.TRANSITIONS,
                icon = Icons.Rounded.MovieFilter,
                badgeBg = Color(0xFF2A2BFF),
                badgeTint = Color(0xFF58FFD0),
                keywords = "transition transitions studio animation motion swipe slide fade dissolve wipe glitch cube page curve easing spring preset editor video"
            ),
            BranchTileSpec(
                branch = SettingsBranch.APPEARANCE,
                icon = Icons.Rounded.Palette,
                badgeBg = Color(0xFFFF3DA8),
                badgeTint = Color(0xFF9D5CFF),
                keywords = "theme dark light neon font scale typography layout motion welcome manifesto"
            ),
            BranchTileSpec(
                branch = SettingsBranch.BACKDROP,
                icon = Icons.Rounded.Image,
                badgeBg = Color(0xFF9D5CFF),
                badgeTint = Color(0xFF2BE4FF),
                keywords = "background photo artwork blur dim opacity glass watermark absolution"
            ),
            BranchTileSpec(
                branch = SettingsBranch.YOUTUBE,
                icon = Icons.Rounded.Star,
                badgeBg = Color(0xFFFFB84D),
                badgeTint = Color(0xFFFF4D6D),
                keywords = "youtube star favorites save playback in-app browser"
            ),
            BranchTileSpec(
                branch = SettingsBranch.AI_SEARCH,
                icon = Icons.Rounded.AutoAwesome,
                badgeBg = Color(0xFF2BE4FF),
                badgeTint = Color(0xFF7DFFAF),
                keywords = "ai organize suggestions ink proactive recalls google search engine"
            ),
            BranchTileSpec(
                branch = SettingsBranch.MUSIC_STUDIO,
                icon = Icons.Rounded.MusicNote,
                badgeBg = Color(0xFF9D5CFF),
                badgeTint = Color(0xFFFF3DA8),
                keywords = "music track audio lofi synth anime ambient phone boot startup jingle chime"
            ),
            BranchTileSpec(
                branch = SettingsBranch.ALARMS,
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                badgeBg = Color(0xFFFF4D6D),
                badgeTint = Color(0xFFFFB84D),
                keywords = "alarm chime sound timer reminder notification phone"
            ),
            BranchTileSpec(
                branch = SettingsBranch.ACCOUNT_VAULT,
                icon = Icons.Rounded.Person,
                badgeBg = Color(0xFF2BE4FF),
                badgeTint = Color(0xFF8AB4FF),
                keywords = "profile avatar name google sync friends collaborators clear vault sign out json backup restore html capsule share pin shadow vault"
            )
        )
    }

    val directorOn by com.example.core.telemetry.OwnerAccess.unlocked.collectAsState()
    var askOwnerForDirector by remember { mutableStateOf(false) }
    if (askOwnerForDirector) {
        OwnerUnlockDialog(
            onUnlocked = { askOwnerForDirector = false; activeBranch = SettingsBranch.DIRECTOR },
            onDismiss = { askOwnerForDirector = false },
        )
    }
    val filteredBranches = remember(searchQuery, branchTiles, directorOn) {
        val q = searchQuery.trim()
        // The Director tile is always listed (it used to hide until the owner unlocked, which made it hard
        // to find). Locked, it asks for the owner passphrase first.
        val visible = branchTiles
        if (q.isBlank()) {
            visible
        } else {
            visible.filter {
                it.branch.title.contains(q, ignoreCase = true) ||
                    it.branch.subtitle.contains(q, ignoreCase = true) ||
                    it.keywords.contains(q, ignoreCase = true)
            }
        }
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
      NeonAnimeTheme {
        NeonAnimeBackdrop(
            bannerRes = R.drawable.bg_nexus_pink,
            bannerHeight = 250.dp,
            bannerAlpha = 0.5f,
            modifier = Modifier.testTag("branch_settings_dialog")
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                ) {
                    BackHandler(enabled = true) {
                        if (selectedTopTab == SettingsTopTab.USERS) {
                            selectedTopTab = SettingsTopTab.SETTINGS
                        } else if (activeBranch != SettingsBranch.ROOT) {
                            activeBranch = SettingsBranch.ROOT
                        } else {
                            onDismiss()
                        }
                    }

                    // Neon header: glass back button + accent title over the anime banner.
                    val atRoot = selectedTopTab == SettingsTopTab.USERS || activeBranch == SettingsBranch.ROOT
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(NeonInk.PanelGlass)
                                .border(1.dp, NeonInk.Hairline, CircleShape)
                                .clickable {
                                    if (selectedTopTab == SettingsTopTab.SETTINGS && activeBranch != SettingsBranch.ROOT) {
                                        activeBranch = SettingsBranch.ROOT
                                    } else {
                                        onDismiss()
                                    }
                                }
                                .testTag("settings_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = if (selectedTopTab == SettingsTopTab.SETTINGS && activeBranch != SettingsBranch.ROOT) "Back to Settings" else "Close Settings",
                                tint = NeonInk.TextHigh
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            if (atRoot) {
                                NeonAccentTitle(
                                    lead = if (selectedTopTab == SettingsTopTab.USERS) "Discover " else "Your ",
                                    accent = if (selectedTopTab == SettingsTopTab.USERS) "Users" else "Settings",
                                    fontSize = 28.sp
                                )
                            } else {
                                Text(
                                    text = activeBranch.title,
                                    color = NeonInk.TextHigh,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (selectedTopTab == SettingsTopTab.USERS) "Find people & share your vault" else activeBranch.subtitle,
                                color = NeonInk.TextLow,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Segmented glass pill: Settings | Users, with a sliding gradient thumb.
                    if (atRoot) {
                        val thumbFraction by animateFloatAsState(
                            targetValue = if (selectedTopTab == SettingsTopTab.USERS) 1f else 0f,
                            animationSpec = tween(360, easing = InkMotion.EaseOut),
                            label = "settings_tab_thumb"
                        )
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NeonInk.PanelGlass)
                                .border(1.dp, NeonInk.Hairline, RoundedCornerShape(50))
                                .padding(4.dp)
                        ) {
                            val half = maxWidth / 2
                            Box(
                                modifier = Modifier
                                    .offset(x = half * thumbFraction)
                                    .width(half)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(Brush.linearGradient(listOf(NeonInk.Magenta.copy(alpha = 0.85f), NeonInk.Violet.copy(alpha = 0.85f))))
                            )
                            Row(modifier = Modifier.fillMaxSize()) {
                                listOf(SettingsTopTab.SETTINGS, SettingsTopTab.USERS).forEach { tab ->
                                    val sel = selectedTopTab == tab
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(50))
                                            .clickable { selectedTopTab = tab }
                                            .testTag(if (tab == SettingsTopTab.SETTINGS) "settings_root_tab" else "settings_users_tab")
                                    ) {
                                        Icon(
                                            imageVector = if (tab == SettingsTopTab.SETTINGS) Icons.Rounded.Settings else Icons.Rounded.Group,
                                            contentDescription = null,
                                            tint = if (sel) Color.White else NeonInk.TextLow,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        Text(
                                            text = if (tab == SettingsTopTab.SETTINGS) "Settings" else if (allUsers.isNotEmpty()) "Users (${allUsers.size})" else "Users",
                                            color = if (sel) Color.White else NeonInk.TextLow,
                                            fontSize = 14.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (selectedTopTab == SettingsTopTab.USERS) {
                        DiscoverUsersScreen(
                            currentUserId = userId,
                            users = allUsers,
                            onConnectUser = onShareWithUser,
                            onCopiedMessage = { msg -> viewModel.showMessage(msg) },
                            onConnectGoogle = {
                                onDismiss()
                                onConnectGoogle()
                            },
                            chatIdForAccount = chatIdLookup,
                            onMessageUser = onMessageChatUser,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        AnimatedContent(
                            targetState = activeBranch,
                            transitionSpec = {
                                // Ink glide: content drifts a short distance and settles; no hard slide.
                                val dir = if (targetState == SettingsBranch.ROOT) -1 else 1
                                (fadeIn(tween(340, delayMillis = 60, easing = InkMotion.EaseOut)) +
                                    slideInHorizontally(tween(460, easing = InkMotion.EaseOut)) { dir * it / 10 }) togetherWith
                                    (fadeOut(tween(160, easing = InkMotion.EaseIn)) +
                                        slideOutHorizontally(tween(220, easing = InkMotion.EaseIn)) { -dir * it / 14 })
                            },
                            label = "settings_branch_nav",
                            modifier = Modifier.weight(1f)
                        ) { branch ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                                .padding(bottom = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            when (branch) {
                                SettingsBranch.ROOT -> {
                                    // Rounded "Search settings" bar
                                    TextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text("Search settings", color = NeonInk.TextLow) },
                                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = NeonInk.Cyan) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(50),
                                        colors = TextFieldDefaults.colors(
                                            focusedContainerColor = NeonInk.PanelGlass,
                                            unfocusedContainerColor = NeonInk.PanelGlass,
                                            focusedIndicatorColor = Color.Transparent,
                                            unfocusedIndicatorColor = Color.Transparent,
                                            cursorColor = NeonInk.Cyan
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                1.dp,
                                                Brush.linearGradient(listOf(NeonInk.Cyan.copy(alpha = 0.45f), NeonInk.Magenta.copy(alpha = 0.35f))),
                                                RoundedCornerShape(50)
                                            )
                                            .testTag("settings_search_input")
                                    )

                                    Text(
                                        text = "BRANCHES & CONTROLS",
                                        color = NeonInk.TextLow,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.6.sp,
                                        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                                    )

                                    filteredBranches.forEachIndexed { index, spec ->
                                        InkRiseIn(key = spec.branch, delayMillis = index * 45) {
                                            BranchSummaryRowCard(
                                                spec = spec,
                                                onClick = {
                                                    if (spec.branch == SettingsBranch.DIRECTOR && !directorOn) askOwnerForDirector = true
                                                    else activeBranch = spec.branch
                                                }
                                            )
                                        }
                                    }

                                    // Discreet bottom appendix disclosure for the Codex (hidden away from top)
                                    var showCodexHint by remember { mutableStateOf(false) }
                                    Spacer(Modifier.height(6.dp))
                                    Surface(
                                        onClick = { showCodexHint = !showCodexHint },
                                        shape = nexusCutShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_codex_bottom_disclosure")
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                    Text(
                                                        text = "Codex Appendix",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = if (showCodexHint) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            AnimatedVisibility(visible = showCodexHint) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = "Read full Codex chapters",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(
                                                        onClick = { activeBranch = SettingsBranch.CODEX },
                                                        modifier = Modifier.testTag("settings_codex_hero_card")
                                                    ) {
                                                        Text("Open")
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Privacy disclosure + toggle, version, hidden Owner Console entry.
                                    Spacer(Modifier.height(4.dp))
                                    MonitoringFooter()
                                }

                                SettingsBranch.APPEARANCE -> {
                                    BranchHeaderSummary(
                                        icon = Icons.Rounded.Palette,
                                        subtitle = "Tap any row to open nested palettes, font presets, and live speed controls."
                                    )

                                    // 🟢 XP bar + unlockable bubble skins + Skeleton arrow colours.
                                    ProgressSkinsCard()

                                    ExpandableBranchCard(
                                        id = "visual_theme",
                                        title = "Visual Theme",
                                        summary = settings.themeMode.displayName,
                                        description = "Deluxe Edition (default) re-colours everything from one palette: Hot Magenta, Neon Night or Electric Blue. Or pick a classic look: Clean Light, Neon Anime, YouTube Dark, AMOLED Black.",
                                        isExpanded = expandedItemId == "visual_theme",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "visual_theme") null else "visual_theme"
                                        }
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AppThemeMode.entries.forEach { mode ->
                                                FilterChip(
                                                    selected = settings.themeMode == mode,
                                                    onClick = { viewModel.setThemeMode(mode) },
                                                    label = { Text(mode.displayName) },
                                                    modifier = Modifier.testTag("theme_chip_${mode.name}")
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            "DELUXE PALETTE",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        com.example.engine.ui.DeluxePalettePicker(onPicked = {
                                            if (settings.themeMode != AppThemeMode.DELUXE) viewModel.setThemeMode(AppThemeMode.DELUXE)
                                        })
                                    }

                                    ExpandableBranchCard(
                                        id = "accent_palette",
                                        title = "Accent Palette",
                                        summary = settings.accentPalette.displayName,
                                        description = "Primary highlight colour for the classic themes. Deluxe Edition takes its colours from the Deluxe palette above.",
                                        isExpanded = expandedItemId == "accent_palette",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "accent_palette") null else "accent_palette"
                                        }
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AccentPalette.entries.forEach { accent ->
                                                FilterChip(
                                                    selected = settings.accentPalette == accent,
                                                    onClick = { viewModel.setAccentPalette(accent) },
                                                    label = { Text(accent.displayName) },
                                                    modifier = Modifier.testTag("accent_chip_${accent.name}")
                                                )
                                            }
                                        }
                                    }

                                    ExpandableBranchCard(
                                        id = "writing_font",
                                        title = "Writing Font Style & Text Size",
                                        summary = "${settings.fontStylePreset.displayName} • ${settings.fontScalePreset.displayName}",
                                        description = "Locally bundled typographic voices switched live in the Plus composer and preview cards.",
                                        isExpanded = expandedItemId == "writing_font",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "writing_font") null else "writing_font"
                                        }
                                    ) {
                                        Text("Font Family", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(6.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FontStylePreset.entries.forEach { font ->
                                                FilterChip(
                                                    selected = settings.fontStylePreset == font,
                                                    onClick = { viewModel.setFontStylePreset(font) },
                                                    label = { Text(font.displayName) }
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Text("Scale", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(6.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FontScalePreset.entries.forEach { preset ->
                                                FilterChip(
                                                    selected = settings.fontScalePreset == preset,
                                                    onClick = { viewModel.setFontScalePreset(preset) },
                                                    label = { Text(preset.displayName) }
                                                )
                                            }
                                        }
                                    }

                                    ExpandableBranchCard(
                                        id = "memories_layout",
                                        title = "Memories Board Layout",
                                        summary = settings.memoriesLayout.displayName,
                                        description = "Display memories as a Pinterest-style 2-column staggered masonry board or spacious single-column feed.",
                                        isExpanded = expandedItemId == "memories_layout",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "memories_layout") null else "memories_layout"
                                        }
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            MemoriesLayoutMode.entries.forEach { layout ->
                                                FilterChip(
                                                    selected = settings.memoriesLayout == layout,
                                                    onClick = { viewModel.setMemoriesLayout(layout) },
                                                    label = { Text(layout.displayName) }
                                                )
                                            }
                                        }
                                    }

                                    BranchSwitchCard(
                                        icon = Icons.Rounded.WavingHand,
                                        title = "Launch Welcome Greeting",
                                        description = "Show the animated ink-drawn welcome shimmer when launching Absolution.",
                                        checked = settings.showWelcomeOnLaunch,
                                        onCheckedChange = { viewModel.setShowWelcomeOnLaunch(it) }
                                    )

                                    BranchSwitchCard(
                                        icon = Icons.Rounded.Speed,
                                        title = "Reduced Motion Mode",
                                        description = "Bypass spring choreography and heavy transition fades for instant raw responsiveness.",
                                        checked = settings.reducedMotion,
                                        onCheckedChange = { viewModel.setReducedMotion(it) }
                                    )

                                    ExpandableBranchCard(
                                        id = "hud_transition_pacing",
                                        title = "HUD & Transition Pacing",
                                        summary = "Instant opaque 2s+ hold · smooth fade-out",
                                        description = "Tab-colored opaque anime crest transitions with a single Codex card (no skip overlay).",
                                        isExpanded = expandedItemId == "hud_transition_pacing",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "hud_transition_pacing") null else "hud_transition_pacing"
                                        }
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "Major switches snap immediately to full opacity, hold for at least 2 seconds (or until YouTube finishes loading), display 1 Codex highlight, and fade out smoothly.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "Opaque Hold Floor",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${settings.hudDurationSeconds}s",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Slider(
                                                value = settings.hudDurationSeconds.toFloat(),
                                                onValueChange = { viewModel.setHudDurationSeconds(it.roundToInt().coerceIn(1, 10)) },
                                                valueRange = 1f..10f,
                                                steps = 8,
                                                modifier = Modifier.fillMaxWidth().testTag("settings_major_hud_duration_slider")
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onReplayWalkthrough()
                                        },
                                        shape = nexusCutShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_replay_walkthrough_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.TouchApp,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Replay Interactive App Tour")
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            viewModel.replayManifesto()
                                        },
                                        shape = nexusCutShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Replay Neon First-Launch Statement")
                                    }
                                }

                                SettingsBranch.BACKDROP -> {
                                    BranchHeaderSummary(
                                        icon = Icons.Rounded.Image,
                                        subtitle = "Layer studio artwork, custom photos, blur depth, and diagonal watermarks."
                                    )

                                    ExpandableBranchCard(
                                        id = "backdrop_mode",
                                        title = "Canvas Backdrop",
                                        summary = settings.backdropMode.displayName,
                                        description = "Deluxe Glow (pink Deluxe look), CapCut Sky (white Absolution; switches to Clean Light), Clean Studio, the neon anime wallpaper, or your own photo.",
                                        isExpanded = expandedItemId == "backdrop_mode",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "backdrop_mode") null else "backdrop_mode"
                                        }
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            BackdropMode.entries.forEach { mode ->
                                                FilterChip(
                                                    selected = settings.backdropMode == mode,
                                                    onClick = {
                                                        if (mode == BackdropMode.CUSTOM_PHOTO && settings.customBackdropUri.isNullOrBlank()) {
                                                            customBackdropPickerLauncher.launch(
                                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                            )
                                                        } else {
                                                            viewModel.setBackdropMode(mode)
                                                        }
                                                    },
                                                    label = { Text(mode.displayName) },
                                                    modifier = Modifier.testTag("backdrop_chip_${mode.name}")
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = {
                                                customBackdropPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            shape = nexusCutShape(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Choose Custom Background Photo")
                                        }
                                    }

                                    if (settings.backdropMode != BackdropMode.CLEAN_SURFACE && settings.backdropMode != BackdropMode.CAPCUT_SKY && settings.backdropMode != BackdropMode.DELUXE_GLOW) {
                                        ExpandableBranchCard(
                                            id = "backdrop_tuning",
                                            title = "Glass Blur & Opacity",
                                            summary = "${settings.backdropBlurDp.roundToInt()}dp blur • ${(settings.cardOpacity * 100).roundToInt()}% glass",
                                            description = "Fine-tune background blur radius, contrast scrim dim, and translucent card surface opacity.",
                                            isExpanded = expandedItemId == "backdrop_tuning",
                                            onToggleExpand = {
                                                expandedItemId = if (expandedItemId == "backdrop_tuning") null else "backdrop_tuning"
                                            }
                                        ) {
                                            SettingsSliderRow(
                                                title = "Background Blur",
                                                valueLabel = "${settings.backdropBlurDp.roundToInt()} dp",
                                                value = settings.backdropBlurDp,
                                                range = 0f..24f,
                                                onValueChange = { viewModel.setBackdropBlurDp(it) }
                                            )
                                            SettingsSliderRow(
                                                title = "Background Dim",
                                                valueLabel = "${(settings.backdropDimAlpha * 100).roundToInt()}%",
                                                value = settings.backdropDimAlpha,
                                                range = 0f..0.85f,
                                                onValueChange = { viewModel.setBackdropDimAlpha(it) }
                                            )
                                            SettingsSliderRow(
                                                title = "Card Glass Opacity",
                                                valueLabel = "${(settings.cardOpacity * 100).roundToInt()}%",
                                                value = settings.cardOpacity,
                                                range = 0.55f..1.0f,
                                                onValueChange = { viewModel.setCardOpacity(it) }
                                            )
                                        }
                                    }

                                    BranchSwitchCard(
                                        icon = Icons.AutoMirrored.Rounded.BrandingWatermark,
                                        title = "Faint Watermark Overlay",
                                        description = "Displays subtle diagonal '${settings.watermarkText}' typography across the canvas.",
                                        checked = settings.watermarkEnabled,
                                        onCheckedChange = { viewModel.setWatermarkEnabled(it) }
                                    )

                                    if (settings.watermarkEnabled) {
                                        Surface(
                                            shape = nexusCutShape(11.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.padding(14.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    OutlinedTextField(
                                                        value = watermarkInput,
                                                        onValueChange = { watermarkInput = it },
                                                        label = { Text("Watermark Text") },
                                                        singleLine = true,
                                                        shape = nexusCutShape(7.dp),
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Button(
                                                        onClick = { viewModel.setWatermarkText(watermarkInput) },
                                                        shape = nexusCutShape(7.dp)
                                                    ) {
                                                        Text("Apply")
                                                    }
                                                }
                                                SettingsSliderRow(
                                                    title = "Watermark Visibility",
                                                    valueLabel = "${(settings.watermarkOpacity * 100).roundToInt()}%",
                                                    value = settings.watermarkOpacity,
                                                    range = 0.02f..0.35f,
                                                    onValueChange = { viewModel.setWatermarkOpacity(it) }
                                                )
                                            }
                                        }
                                    }
                                }

                                SettingsBranch.YOUTUBE -> {
                                    BranchHeaderSummary(
                                        icon = Icons.Rounded.Star,
                                        subtitle = "Configure what happens when you tap Star ★ inside the YouTube watch tab."
                                    )

                                    YouTubeStarBehavior.entries.forEach { behavior ->
                                        val selected = settings.youtubeStarBehavior == behavior
                                        Surface(
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            shape = nexusCutShape(11.dp),
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(nexusCutShape(11.dp))
                                                .clickable { viewModel.setYouTubeStarBehavior(behavior) }
                                                .testTag("yt_star_behavior_${behavior.name}")
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                Text(
                                                    text = behavior.displayName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = behavior.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    ExpandableBranchCard(
                                        id = "yt_playback",
                                        title = "Saved Clip Playback Mode",
                                        summary = settings.youtubePlaybackMode.displayName,
                                        description = "Open starred YouTube links inside the in-app watch tab or launch the external YouTube app.",
                                        isExpanded = expandedItemId == "yt_playback",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "yt_playback") null else "yt_playback"
                                        }
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            YouTubePlaybackMode.entries.forEach { mode ->
                                                FilterChip(
                                                    selected = settings.youtubePlaybackMode == mode,
                                                    onClick = { viewModel.setYouTubePlaybackMode(mode) },
                                                    label = { Text(mode.displayName) }
                                                )
                                            }
                                        }
                                    }
                                }

                                SettingsBranch.AI_SEARCH -> {
                                    BranchHeaderSummary(
                                        icon = Icons.Rounded.AutoAwesome,
                                        subtitle = "Fine-tune offline intelligence, cycling ink suggestions, and default search providers."
                                    )

                                    // What MAGIN-X is feeling right now (drives savage vs soft behaviour).
                                    MaginEmotionCard()

                                    NvidiaBudgetCard()

                                    OfflineBrainCard()

                                    ChatEffectsCard()

                                    // 🎙️ Neural voices.
                                    NeuralVoiceCard()

                                    ProgressSkinsCard()

                                    ProAiRoutingCard()
                                    Spacer(Modifier.height(12.dp))
                                    GroqVoiceCard()

                                    BranchSwitchCard(
                                        icon = Icons.Rounded.AutoAwesome,
                                        title = "Magin AI Auto-Organize",
                                        description = "Automatically tag, categorize, and extract date/time recall hints from notes.",
                                        checked = settings.aiAutoOrganize,
                                        onCheckedChange = { viewModel.setAiAutoOrganizeSetting(it) }
                                    )

                                    BranchSwitchCard(
                                        icon = Icons.Rounded.AutoAwesome,
                                        title = "Ink-Writing Prompt Suggestions",
                                        description = "Display compact fading ink prompts inside the Gemini response card on the Plus tab.",
                                        checked = settings.aiTrendingSuggestions,
                                        onCheckedChange = { viewModel.setAiTrendingSuggestions(it) }
                                    )

                                    BranchSwitchCard(
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "Proactive Recall Banner",
                                        description = "Surface urgent and upcoming recall alerts neatly at the top of Memories.",
                                        checked = settings.aiProactiveReminders,
                                        onCheckedChange = { viewModel.setAiProactiveReminders(it) }
                                    )

                                    ExpandableBranchCard(
                                        id = "search_engine",
                                        title = "Search & Fact-Check Engine",
                                        summary = settings.searchEngine.displayName,
                                        description = "Select the search engine used by the full-screen Google G menu and Memories Fact Check.",
                                        isExpanded = expandedItemId == "search_engine",
                                        onToggleExpand = {
                                            expandedItemId = if (expandedItemId == "search_engine") null else "search_engine"
                                        }
                                    ) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            SearchEngineOption.entries.forEach { engine ->
                                                FilterChip(
                                                    selected = settings.searchEngine == engine,
                                                    onClick = { viewModel.setSearchEngine(engine) },
                                                    label = { Text(engine.displayName) }
                                                )
                                            }
                                        }
                                    }
                                }

                                SettingsBranch.MUSIC_STUDIO -> {
                                    BranchHeaderSummary(
                                        icon = Icons.Rounded.MusicNote,
                                        subtitle = "Built-in synthesized music tracks and smartphone/app-start chimes — runs offline with automatic media ducking."
                                    )

                                    val displayTrack = if (currentMusicTrack != MusicTrack.OFF) currentMusicTrack else settings.selectedMusicTrack
                                    Surface(
                                        shape = nexusCutShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.padding(16.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isMusicPlaying) "NOW PLAYING" else "MUSIC STUDIO",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = displayTrack.displayName,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = if (displayTrack.bpm > 0) "${displayTrack.mood} · ${displayTrack.bpm} BPM" else displayTrack.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Button(
                                                onClick = { viewModel.toggleMusicPlayPause() },
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier.testTag("music_studio_play_pause_btn")
                                            ) {
                                                Icon(
                                                    imageVector = if (isMusicPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (isMusicPlaying) "Pause music" else "Play music",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isMusicPlaying) "Pause" else "Play")
                                            }
                                        }
                                    }

                                    BranchSwitchCard(
                                        icon = Icons.Rounded.MusicNote,
                                        title = "Auto-Play Music on App Start",
                                        description = "Automatically begin your chosen music track whenever you launch Absolution.",
                                        checked = settings.autoPlayMusicOnStart,
                                        onCheckedChange = { viewModel.setAutoPlayMusicOnStart(it) }
                                    )

                                    Surface(
                                        shape = nexusCutShape(11.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            SettingsSliderRow(
                                                title = "Music Studio Volume",
                                                valueLabel = "${(settings.musicVolume * 100).roundToInt()}%",
                                                value = settings.musicVolume,
                                                range = 0f..1f,
                                                onValueChange = { viewModel.setMusicVolume(it) }
                                            )
                                        }
                                    }

                                    Text(
                                        text = "Phone & App-Start Jingles",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )

                                    AppStartJingle.entries.forEach { jingle ->
                                        val selected = settings.appStartJingle == jingle
                                        Surface(
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            shape = nexusCutShape(10.dp),
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(nexusCutShape(10.dp))
                                                .clickable { viewModel.setAppStartJingle(jingle) }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.padding(14.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(jingle.displayName, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        text = jingle.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(onClick = { viewModel.previewAppStartJingle(jingle) }) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayCircle,
                                                        contentDescription = "Audition ${jingle.displayName}",
                                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        text = "Generated Soundscapes (${MusicTrack.entries.size - 1} Tracks)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )

                                    MusicTrack.entries.forEach { track ->
                                        val selected = settings.selectedMusicTrack == track
                                        val activePlaying = isMusicPlaying && currentMusicTrack == track
                                        Surface(
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            shape = nexusCutShape(10.dp),
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(nexusCutShape(10.dp))
                                                .clickable { viewModel.selectAndPlayMusicTrack(track) }
                                                .testTag("music_track_${track.name}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.padding(14.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(track.displayName, fontWeight = FontWeight.Bold)
                                                        if (track.bpm > 0) {
                                                            Surface(
                                                                shape = RoundedCornerShape(50),
                                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                            ) {
                                                                Text(
                                                                    text = "${track.mood} · ${track.bpm} BPM",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = track.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = if (activePlaying) Icons.Rounded.Pause else Icons.Rounded.PlayCircle,
                                                    contentDescription = track.displayName,
                                                    tint = if (selected || activePlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                SettingsBranch.ALARMS -> {
                                    BranchHeaderSummary(
                                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                                        subtitle = "Tap any chime to audition and assign it as your self-reminder alert sound."
                                    )

                                    MorningBriefingSetting()

                                    AlarmSoundPreference.entries.forEach { sound ->
                                        val selected = settings.alarmSound == sound
                                        Surface(
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            shape = nexusCutShape(10.dp),
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(nexusCutShape(10.dp))
                                                .clickable {
                                                    viewModel.setAlarmSoundPreference(sound)
                                                    viewModel.previewAlarmSound(context, sound)
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.padding(14.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(sound.displayName, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        text = sound.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayCircle,
                                                    contentDescription = "Preview sound",
                                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                SettingsBranch.ACCOUNT_VAULT -> {
                                    BranchHeaderSummary(
                                        icon = Icons.Rounded.Person,
                                        subtitle = "Manage your identity, Google Cloud sync, shared albums, and vault storage."
                                    )

                                    Surface(
                                        shape = nexusCutShape(11.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier.size(58.dp),
                                                    contentAlignment = Alignment.BottomEnd
                                                ) {
                                                    val avatar = userProfile?.avatarUri ?: settings.guestAvatarUri
                                                    ProfileAvatar(
                                                        avatarUri = avatar,
                                                        displayName = nameInput,
                                                        size = 58.dp
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(22.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.primary)
                                                            .clickable {
                                                                avatarPickerLauncher.launch(
                                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                                )
                                                            },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CameraAlt,
                                                            contentDescription = "Change avatar",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                    }
                                                }

                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = nameInput.ifBlank { "Creator" },
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (isGuestMode) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDone,
                                                            contentDescription = null,
                                                            tint = if (isGuestMode) YtBlue else YtEmerald,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                        Text(
                                                            text = if (isGuestMode) "Local Mode" else "Synced · ${userId.take(6)}…",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedTextField(
                                                    value = nameInput,
                                                    onValueChange = { nameInput = it },
                                                    label = { Text("Display Name") },
                                                    singleLine = true,
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Button(
                                                    onClick = { viewModel.updateDisplayName(nameInput) },
                                                    shape = nexusCutShape(7.dp)
                                                ) {
                                                    Text("Save")
                                                }
                                            }

                                            if (isGuestMode) {
                                                Button(
                                                    onClick = {
                                                        onDismiss()
                                                        onConnectGoogle()
                                                    },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("settings_connect_google_btn")
                                                ) {
                                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Sign in with Google & Sync Vault", fontWeight = FontWeight.Bold)
                                                }
                                            } else {
                                                com.example.mesh.MeshStatusLine()
                                                OutlinedButton(
                                                    onClick = {
                                                        onDismiss()
                                                        onOpenCommunity()
                                                    },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Connected Friends & Collaborators")
                                                }
                                            }
                                        }
                                    }

                                    // Zero-Loss All-in-One Vault Capsule Backup & Restore
                                    CyberHudFrameCard(
                                        cutCorner = 14.dp,
                                        accentColor = IchigoCyan,
                                        backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.padding(16.dp)
                                        ) {
                                            Text(
                                                text = "ALL-IN-ONE VAULT CAPSULE (BACKUP & RESTORE)",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = IchigoCyan
                                            )
                                            Text(
                                                text = "Export everything — Pinterest pins, YouTube timestamps, Boards and custom avatar — into Absolution-Vault-Backup.json, or restore in 1 tap after updating the APK.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Button(
                                                    onClick = { saveCapsuleJsonLauncher.launch("Absolution-Vault-Backup.json") },
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = IchigoCyan,
                                                        contentColor = Color(0xFF002026)
                                                    ),
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("save_json_backup_file_btn")
                                                ) {
                                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Save .json File", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                                OutlinedButton(
                                                    onClick = { importCapsuleJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("import_json_backup_file_btn")
                                                ) {
                                                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Import Backup", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Button(
                                                    onClick = { viewModel.exportVaultJsonAndShare(context) },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("export_json_backup_btn")
                                                ) {
                                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Share JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                                OutlinedButton(
                                                    onClick = { showJsonRestoreDialog = true },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("restore_json_backup_btn")
                                                ) {
                                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Paste JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val json = viewModel.buildVaultJsonString()
                                                        clipboardManager.setText(AnnotatedString(json))
                                                        viewModel.showMessage("Copied JSON Vault to clipboard")
                                                    },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("copy_json_backup_btn")
                                                ) {
                                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Copy JSON", fontSize = 12.sp)
                                                }
                                                OutlinedButton(
                                                    onClick = { viewModel.exportHtmlCapsuleAndShare(context) },
                                                    shape = nexusCutShape(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("export_html_capsule_btn")
                                                ) {
                                                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(".html Capsule", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = nexusCutShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(16.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Rounded.Share, contentDescription = null, tint = IchigoCyan, modifier = Modifier.size(18.dp))
                                                Text(
                                                    text = "Android Share Target & Shadow Lock",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Text(
                                                text = "Tap Share -> Absolution inside YouTube or Chrome (or open absolution://share) to launch directly into Plus Studio pre-filled.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            OutlinedButton(
                                                onClick = { showSetShadowPinDialog = true },
                                                shape = nexusCutShape(7.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("change_shadow_pin_btn")
                                            ) {
                                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFFA855F7))
                                                Spacer(Modifier.width(8.dp))
                                                Text("Change 4-Digit Shadow Vault PIN (Default 0000)")
                                            }
                                        }
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        OutlinedButton(
                                            onClick = { confirmClearVault = true },
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                            shape = nexusCutShape(8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Clear Vault")
                                        }

                                        Button(
                                            onClick = {
                                                onDismiss()
                                                onSignOut()
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = YtRed, contentColor = Color.White),
                                            shape = nexusCutShape(8.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("sign_out_button")
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isGuestMode) "Switch Account" else "Sign Out", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    // v-2:2 Identity: account deletion (also under Help, privacy & data).
                                    com.example.engine.settings.DeleteAccountButton()
                                }

                                SettingsBranch.ENGINES -> {
                                    com.example.engine.ui.EnginesPanel()
                                }

                                SettingsBranch.TRANSITIONS -> {
                                    com.example.engine.transition.TransitionStudio(reducedMotion = settings.reducedMotion)
                                }

                                SettingsBranch.DIRECTOR -> {
                                    com.example.engine.studio.DirectorPanel(onStartEditing = onDismiss)
                                }

                                SettingsBranch.HELP_DATA -> {
                                    com.example.engine.settings.EssentialsPanel()
                                }

                                SettingsBranch.CODEX -> {
                                    // Stylized Literary Preface + Progressive Branching Chapters
                                    Surface(
                                        shape = nexusCutShape(13.dp),
                                        color = Color(0xFF101423),
                                        border = BorderStroke(1.dp, IchigoCyan.copy(alpha = 0.35f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.padding(18.dp)
                                        ) {
                                            Text(
                                                text = "PROLOGUE · THE LOOM OF IMAGINATION",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = IchigoCyan
                                            )
                                            Text(
                                                text = AbsoluteMaginCodex.preface,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PlayfairDisplayFontFamily),
                                                color = Color(0xFFF3F6FF)
                                            )
                                        }
                                    }

                                    AbsoluteMaginCodex.chapters.forEach { chapter ->
                                        val isChapOpen = expandedChapterId == chapter.id
                                        Surface(
                                            shape = nexusCutShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChapOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(nexusCutShape(12.dp))
                                                .clickable {
                                                    expandedChapterId = if (isChapOpen) null else chapter.id
                                                }
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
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
                                                        Surface(
                                                            color = MaterialTheme.colorScheme.primaryContainer,
                                                            shape = nexusCutShape(6.dp)
                                                        ) {
                                                            Text(
                                                                text = chapter.roman,
                                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = PlayfairDisplayFontFamily),
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                        Column {
                                                            Text(
                                                                text = chapter.title,
                                                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = PlayfairDisplayFontFamily),
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                            Text(
                                                                text = chapter.subtitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                    Icon(
                                                        imageVector = if (isChapOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                        contentDescription = null
                                                    )
                                                }

                                                AnimatedVisibility(
                                                    visible = isChapOpen,
                                                    enter = fadeIn() + expandVertically(),
                                                    exit = fadeOut() + shrinkVertically()
                                                ) {
                                                    Column(
                                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                                        modifier = Modifier.padding(top = 12.dp)
                                                    ) {
                                                        chapter.subsections.forEach { sub ->
                                                            val isSubOpen = expandedSubsectionId == sub.id
                                                            Surface(
                                                                shape = nexusCutShape(8.dp),
                                                                color = MaterialTheme.colorScheme.surface,
                                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .clip(nexusCutShape(8.dp))
                                                                    .clickable {
                                                                        expandedSubsectionId = if (isSubOpen) null else sub.id
                                                                    }
                                                            ) {
                                                                Column(
                                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                                    modifier = Modifier.padding(12.dp)
                                                                ) {
                                                                    Row(
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                                        modifier = Modifier.fillMaxWidth()
                                                                    ) {
                                                                        Column(modifier = Modifier.weight(1f)) {
                                                                            Text(
                                                                                text = sub.title,
                                                                                style = MaterialTheme.typography.labelLarge,
                                                                                fontWeight = FontWeight.Bold,
                                                                                color = MaterialTheme.colorScheme.primary
                                                                            )
                                                                            Text(
                                                                                text = sub.summary,
                                                                                style = MaterialTheme.typography.bodySmall,
                                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                            )
                                                                        }
                                                                        Icon(
                                                                            imageVector = if (isSubOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                                            contentDescription = null,
                                                                            modifier = Modifier.size(18.dp)
                                                                        )
                                                                    }

                                                                    AnimatedVisibility(visible = isSubOpen) {
                                                                        Column {
                                                                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                                                            Text(
                                                                                text = sub.body,
                                                                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PlayfairDisplayFontFamily),
                                                                                color = MaterialTheme.colorScheme.onSurface
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                // Non-blocking Centered Neon Ichigo Pulse HUD right inside Settings!
                NeonIchigoActionHud(
                    event = actionPulse,
                    reducedMotion = settings.reducedMotion,
                    majorDurationSeconds = settings.hudDurationSeconds,
                    minorDurationSeconds = settings.minorHudDurationSeconds,
                    minorDismissable = settings.minorHudDismissable,
                    onFinished = viewModel::clearActionPulse
                )
            }
        }
      }
    }

    if (confirmClearVault) {
        AlertDialog(
            onDismissRequest = { confirmClearVault = false },
            title = { Text("Clear All Saved Memories?") },
            text = { Text("This deletes all memories in your vault. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllMemories()
                        confirmClearVault = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearVault = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showJsonRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showJsonRestoreDialog = false },
            title = { Text("Restore Vault from JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste an exported Absolution JSON backup below to merge boards and pins into your vault.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = restoreJsonInput,
                        onValueChange = { restoreJsonInput = it },
                        placeholder = { Text("{\"version\":1,\"memories\":[...]}") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importVaultJson(restoreJsonInput)
                        restoreJsonInput = ""
                        showJsonRestoreDialog = false
                    },
                    enabled = restoreJsonInput.isNotBlank()
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJsonRestoreDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSetShadowPinDialog) {
        ShadowVaultPinDialog(
            expectedPin = settings.shadowVaultPin,
            isSettingNewPin = true,
            onUnlocked = {},
            onSaveNewPin = { newPin ->
                viewModel.updateShadowVaultPin(newPin)
                showSetShadowPinDialog = false
            },
            onDismiss = { showSetShadowPinDialog = false }
        )
    }
}

@Composable
private fun BranchSummaryRowCard(
    spec: BranchTileSpec,
    onClick: () -> Unit
) {
    NeonGlassCard(
        accent = spec.badgeTint,
        corner = 22.dp,
        contentPadding = 0.dp,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_branch_${spec.branch.name}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            NeonIconOrb(icon = spec.icon, colors = listOf(spec.badgeTint, spec.badgeBg), size = 46.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.branch.title,
                    color = NeonInk.TextHigh,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = spec.branch.subtitle,
                    color = NeonInk.TextLow,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(spec.badgeTint.copy(alpha = 0.14f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = spec.badgeTint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun BranchHeaderSummary(
    icon: ImageVector,
    subtitle: String
) {
    NeonGlassCard(corner = 20.dp, contentPadding = 14.dp, accent = NeonInk.Violet, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            NeonIconOrb(icon = icon, colors = listOf(NeonInk.Cyan, NeonInk.Magenta), size = 44.dp)
            Text(
                text = subtitle,
                color = NeonInk.TextLow,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ExpandableBranchCard(
    id: String,
    title: String,
    summary: String,
    description: String,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    expandedContent: @Composable () -> Unit
) {
    val chevron by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(380, easing = InkMotion.EaseOut),
        label = "expand_chevron_$id"
    )
    NeonGlassCard(
        accent = if (isExpanded) NeonInk.Cyan else null,
        corner = 20.dp,
        contentPadding = 16.dp,
        onClick = onToggleExpand,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expandable_setting_$id")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = NeonInk.TextHigh, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = summary,
                    color = NeonInk.Cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = NeonInk.TextLow,
                modifier = Modifier.graphicsLayer { rotationZ = chevron }
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(300, delayMillis = 60, easing = InkMotion.EaseOut)) +
                expandVertically(tween(420, easing = InkMotion.EaseOut)),
            exit = fadeOut(tween(140, easing = InkMotion.EaseIn)) +
                shrinkVertically(tween(280, easing = InkMotion.EaseOut))
        ) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                Text(
                    text = description,
                    color = NeonInk.TextLow,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(12.dp))
                expandedContent()
            }
        }
    }
}

@Composable
private fun BranchSwitchCard(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    var showDetail by remember { mutableStateOf(false) }

    NeonGlassCard(
        accent = if (checked) NeonInk.Lime else null,
        corner = 20.dp,
        contentPadding = 14.dp,
        onClick = { showDetail = !showDetail },
        modifier = Modifier.fillMaxWidth()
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
                NeonIconOrb(
                    icon = icon,
                    colors = if (checked) listOf(NeonInk.Lime, NeonInk.Cyan) else listOf(NeonInk.TextLow, NeonInk.Violet),
                    size = 36.dp,
                    iconSize = 18.dp
                )
                Text(text = title, color = NeonInk.TextHigh, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = NeonInk.Magenta,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = NeonInk.TextLow,
                    uncheckedTrackColor = NeonInk.PanelHigh,
                    uncheckedBorderColor = NeonInk.Hairline
                )
            )
        }

        AnimatedVisibility(
            visible = showDetail,
            enter = fadeIn(tween(260, easing = InkMotion.EaseOut)) + expandVertically(tween(360, easing = InkMotion.EaseOut)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(240, easing = InkMotion.EaseOut))
        ) {
            Text(
                text = description,
                color = NeonInk.TextLow,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = title, style = MaterialTheme.typography.labelLarge)
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
    }
}


/**
 * Smart AI routing explainer + optional Pro AI (NVIDIA NIM) key. Simple questions use the normal
 * AI (instant local answers / Gemini); only complicated tasks spend the keyed model.
 */
@Composable
private fun ProAiRoutingCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val buildKeyPresent = remember { com.example.ai.NvidiaNimClient().hasConfiguredKey() }
    var saved by remember { mutableStateOf(com.example.ai.AiKeyStore.runtimeNvidiaKey) }
    var draft by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    val status = when {
        saved.isNotBlank() -> "Pro AI key set on this device (${com.example.ai.AiKeyStore.maskedPreview(saved)})"
        buildKeyPresent -> "Pro AI key built into this app"
        else -> "No Pro AI key — everything runs on the normal AI"
    }
    NeonGlassCard(accent = NeonInk.Magenta, modifier = Modifier.fillMaxWidth()) {
        NexusKicker("Smart AI routing")
        Spacer(Modifier.height(8.dp))
        Text(
            "Greetings, quick questions, time/date and maths are answered instantly on-device or by the normal AI (Gemini). " +
                "Only complicated work — code, long or multi-part prompts, analysis, planning, writing and image questions — uses the Pro AI key.",
            style = MaterialTheme.typography.bodySmall,
            color = NeonInk.TextLow
        )
        Spacer(Modifier.height(10.dp))
        Text(status, style = MaterialTheme.typography.labelLarge, color = NeonInk.TextHigh)
        Spacer(Modifier.height(10.dp))
        if (editing) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                label = { Text("NVIDIA API key (nvapi-…)") },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NexusButton(
                    text = "Save key",
                    onClick = {
                        com.example.ai.AiKeyStore.setNvidiaKey(context, draft)
                        saved = com.example.ai.AiKeyStore.runtimeNvidiaKey
                        draft = ""
                        editing = false
                    },
                    enabled = draft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { editing = false; draft = "" }) { Text("Cancel") }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NexusButton(
                    text = if (saved.isBlank()) "Add Pro AI key" else "Replace key",
                    onClick = { editing = true },
                    modifier = Modifier.weight(1f)
                )
                if (saved.isNotBlank()) {
                    TextButton(onClick = {
                        com.example.ai.AiKeyStore.setNvidiaKey(context, "")
                        saved = ""
                    }) { Text("Remove") }
                }
            }
        }
    }
}


/**
 * 🎭 MAGIN-X voice — Groq Orpheus key box. Paste a `gsk_…` key, see today's remaining voice budget
 * and hear each mob's acted voice (one request per new line; repeats come from the cache).
 */
@Composable
private fun GroqVoiceCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val status by com.example.voice.GroqTts.status.collectAsStateWithLifecycle()
    var saved by remember { mutableStateOf(com.example.voice.VoiceKeys.runtimeGroqKey) }
    var draft by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var next by remember { mutableStateOf(0) }
    val buildKey = remember { com.example.voice.VoiceKeys.buildGroqKey.startsWith("gsk_") }
    val keyLine = when {
        saved.isNotBlank() -> "Your key on this device (${com.example.voice.VoiceKeys.masked(saved)})"
        buildKey -> "Groq key built into this app"
        else -> "No Groq key — MAGIN-X uses Edge / Kokoro voices"
    }
    val cast = remember { listOf(com.example.voice.VoiceCharacter.MAGIN_X) }
    NeonGlassCard(accent = NeonInk.Cyan, modifier = Modifier.fillMaxWidth()) {
        NexusKicker("MAGIN-X voice · Groq Orpheus")
        Spacer(Modifier.height(8.dp))
        Text(
            "MAGIN-X gets an acted voice with emotion (groans, sighs, laughs), its own speed and its own filter. " +
                "Free Groq keys allow about 100 new lines a day; lines you've heard before replay from the cache, and when the budget runs out the Edge voices take over.",
            style = MaterialTheme.typography.bodySmall,
            color = NeonInk.TextLow
        )
        Spacer(Modifier.height(10.dp))
        Text(keyLine, style = MaterialTheme.typography.labelLarge, color = NeonInk.TextHigh)
        Text(
            "${status.message} · ${status.remaining}/100 left today",
            style = MaterialTheme.typography.bodySmall,
            color = if (status.ok) NeonInk.TextLow else NeonInk.Magenta
        )
        Spacer(Modifier.height(10.dp))
        if (editing) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                label = { Text("Groq API key (gsk_…)") },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NexusButton(
                    text = "Save key",
                    onClick = {
                        com.example.voice.VoiceKeys.setGroqKey(context, draft)
                        saved = com.example.voice.VoiceKeys.runtimeGroqKey
                        draft = ""
                        editing = false
                    },
                    enabled = draft.trim().startsWith("gsk_"),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { editing = false; draft = "" }) { Text("Cancel") }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                NexusButton(
                    text = if (saved.isBlank()) "Paste Groq key" else "Replace key",
                    onClick = { editing = true },
                    modifier = Modifier.weight(1f)
                )
                if (saved.isNotBlank()) {
                    TextButton(onClick = {
                        com.example.voice.VoiceKeys.setGroqKey(context, "")
                        saved = ""
                    }) { Text("Remove") }
                }
            }
            Spacer(Modifier.height(8.dp))
            val who = cast[next % cast.size]
            NexusButton(
                text = "${who.emoji} Hear ${who.displayName}",
                onClick = {
                    com.example.voice.VoiceQueueManager.attach(context)
                    com.example.voice.VoiceQueueManager.stopAll()
                    com.example.voice.VoiceQueueManager.say(
                        who,
                        com.example.voice.VoiceSamples.line(who),
                        com.example.voice.VoiceQueueManager.Priority.CINEMATIC,
                        force = true
                    )
                    next++
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(14.dp))
        VoiceLab(remaining = status.remaining)
    }
}

/**
 * 🎚️ Voice Lab: Smooth mode, today's Groq budget, and every character with its logo, the engine that
 * voiced its last line and a Play button. Smooth mode = studio EQ + light room only at 1.0× speed, the
 * "no lag, no scratch" setting for weak phones and earphones.
 */
@Composable
private fun VoiceLab(remaining: Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val smooth by com.example.voice.NeuralVoice.smoothFlow.collectAsStateWithLifecycle()
    val engines by com.example.voice.NeuralVoice.engines.collectAsStateWithLifecycle()
    val cast = remember { listOf(com.example.voice.VoiceCharacter.MAGIN_X) }
    NexusKicker("Voice Lab")
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Smooth mode", style = MaterialTheme.typography.labelLarge, color = NeonInk.TextHigh)
            Text(
                "Natural voices: no echo tricks, normal speed. Turn this on if any voice sounds laggy or scratchy.",
                style = MaterialTheme.typography.bodySmall, color = NeonInk.TextLow
            )
        }
        Switch(checked = smooth, onCheckedChange = { com.example.voice.NeuralVoice.setSmooth(context, it) })
    }
    Spacer(Modifier.height(10.dp))
    val frac = (remaining.coerceIn(0, 100) / 100f)
    Text("Groq voices left today: $remaining / 100", style = MaterialTheme.typography.bodySmall, color = NeonInk.TextLow)
    Spacer(Modifier.height(4.dp))
    Box(
        Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))
    ) {
        Box(
            Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(3.dp))
                .background(if (frac > 0.25f) NeonInk.Cyan else NeonInk.Magenta)
        )
    }
    Spacer(Modifier.height(10.dp))
    cast.forEach { ch ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            Text(ch.emoji, fontSize = 22.sp, modifier = Modifier.width(30.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(ch.displayName, style = MaterialTheme.typography.labelLarge, color = NeonInk.TextHigh)
                Text(
                    engines[ch.id] ?: "Groq · ${ch.groqVoice}",
                    style = MaterialTheme.typography.bodySmall, color = NeonInk.TextLow, maxLines = 1
                )
            }
            TextButton(onClick = {
                com.example.voice.VoiceQueueManager.attach(context)
                com.example.voice.VoiceQueueManager.stopAll()
                com.example.voice.VoiceQueueManager.say(
                    ch, com.example.voice.VoiceSamples.line(ch), com.example.voice.VoiceQueueManager.Priority.CINEMATIC, force = true
                )
            }) { Text("▶ Play") }
        }
    }
}
