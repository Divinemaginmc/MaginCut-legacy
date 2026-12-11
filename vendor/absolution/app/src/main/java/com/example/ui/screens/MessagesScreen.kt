package com.example.ui.screens

import com.example.engine.studio.absEditable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import com.example.engine.transition.absTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.chat.ChatKind
import com.example.chat.ChatMessage
import com.example.chat.ChatProtocol
import com.example.chat.Conversation
import com.example.chat.DirectoryUser
import com.example.chat.MessageStatus
import com.example.chat.MqttConnectionState
import com.example.chat.PeerPresence
import com.example.chat.PublicRoomInfo
import com.example.chat.abs.AbsolutionHub
import com.example.ui.abs.AbsolutionsPane
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.ChatGrouping
import com.example.ui.chat.GlassChip
import com.example.ui.chat.Msg27
import com.example.ui.chat.StoryAvatar
import com.example.ui.chat.messagesWallpaper
import com.example.ui.chat.ChatImages
import com.example.ui.chat.ChatNeon
import com.example.ui.chat.MemePickerSheet
import com.example.ui.chat.ChatLayoutController
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.NeonAvatar
import com.example.ui.chat.PixelCornerShape
import com.example.ui.chat.RoleBadge
import com.example.ui.chat.Sfx
import com.example.ui.chat.ShimmerBlock
import com.example.ui.chat.TypingDots
import com.example.ui.chat.badgeLabel
import com.example.ui.chat.isImageMessage
import com.example.ui.chat.neonColorFor
import com.example.ui.chat.neonGlass
import com.example.ui.chat.previewText
import com.example.ui.chat.rememberChatLayout
import com.example.ui.chat.MaginCheerBanner
import com.example.ui.chat.MaginEmotionMeter
import com.example.ui.chat.AuraBoardPill
import com.example.ui.chat.ArrowNote
import com.example.ui.chat.ArrowNoteCard
import com.example.ui.chat.MaginAiBadge
import com.example.ui.chat.MaginAvatar
import com.example.ui.chat.MaginThinkingPulse
import com.example.ui.chat.MoodPill
import com.example.ui.chat.RefereeBadge
import com.example.ui.chat.RefereeBadgeChip
import com.example.ui.chat.RefereeBannerCard
import com.example.ui.chat.RefereePill
import com.example.ui.chat.TopicShiftDivider
import com.example.ui.chat.VibeTag
import com.example.ui.chat.VibeTagText
import com.example.ui.chat.rememberMaginReferee
import com.example.ui.chat.ChatImpact
import com.example.ui.chat.ChatImpactHost
import com.example.ui.chat.MaginInstinct
import com.example.ui.chat.chatImpactCamera
import com.example.chat.ChatEngine
import com.example.ai.magin.MaginAction
import com.example.ai.magin.MaginChatAgent
import com.example.ai.magin.MaginX
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val REACTION_EMOJIS = listOf("❤️", "😂", "🔥", "😮", "😢", "👍", "🐉")

/**
 * Messages: neon-glass inbox (Direct Messages | Public Rooms) ⇄ chat room. The open conversation
 * id is hoisted so deep links (absolution://chat?user=...) and profiles can jump into a DM.
 * Includes chat sound mode.
 */
/**
 * ☁️ Light, airy neon palette for the Messages tab (sits on the CapCut Sky wallpaper).
 * Same role names as [ChatNeon] so every surface re-themes consistently: `White` = primary ink.
 */
private object Sky {
    // v-2:6 "2027": clean white paper, one accent (violet → pink), hairlines instead of outlines.
    val Ink = Msg27.Ink
    val OnAccent = Color.White
    val Obsidian = Msg27.Ink
    val Plum = Msg27.Paper
    val PlumDeep = Color(0xFFF7F8FB)
    val Glass = Msg27.Glass
    val GlassStrong = Msg27.Paper
    val GlassBorder = Msg27.Hairline
    val Pink = Msg27.Accent2
    val PinkSoft = Color(0xFFE0569F)
    val Cyan = Color(0xFF6D4AFF)
    val Violet = Msg27.Accent
    val White = Ink
    val TextMid = Msg27.TextMid
    val TextLow = Msg27.TextLow
    val XpGreen = Color(0xFF12A65A)
    val Danger = Color(0xFFE5304F)
    val SculkDeep = ChatNeon.SculkDeep
    val Sculk = ChatNeon.Sculk
    val SculkGlow = Color(0xFF00A99D)
    val ObsidianBlock = ChatNeon.ObsidianBlock
    val ObsidianFleck = ChatNeon.ObsidianFleck
}

/** Frosted white glass card with a soft periwinkle hairline (light counterpart of neonGlass). */
private fun Modifier.skyGlass(shape: Shape, border: Color = Sky.GlassBorder, fill: Color = Sky.Glass): Modifier =
    this.clip(shape).background(fill).border(BorderStroke(1.dp, border), shape)

@Composable
fun MessagesScreen(
    myChatId: String,
    connectionState: MqttConnectionState,
    conversations: List<Conversation>,
    typing: Map<String, String>,
    presence: Map<String, PeerPresence>,
    publicRooms: List<PublicRoomInfo>,
    directory: List<DirectoryUser>,
    myBadge: String?,
    onSetBadge: (String?) -> Unit,
    openConversationId: String?,
    onOpenConversation: (String?) -> Unit,
    messagesFor: (String) -> Flow<List<ChatMessage>>,
    onSend: (conversationId: String, text: String, replyTo: ChatMessage?) -> Unit,
    onReact: (conversationId: String, messageId: String, emoji: String) -> Unit,
    onTyping: (conversationId: String, typing: Boolean) -> Unit,
    onThreadMounted: (String) -> Unit,
    onThreadUnmounted: (String) -> Unit,
    onStartDm: (String) -> String,
    onJoinRoom: (String) -> String,
    onCreateRoom: (name: String, topic: String) -> String,
    onDeleteConversation: (String) -> Unit,
    onRetryConnection: () -> Unit,
    onBackToHome: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier,
    onDeleteMessage: (conversationId: String, messageId: String, forEveryone: Boolean) -> Unit = { _, _, _ -> },
    reducedMotion: Boolean = false
) {
    val context = LocalContext.current
    var showNewChat by rememberSaveable { mutableStateOf(false) }
    var showCreateRoom by rememberSaveable { mutableStateOf(false) }
    var showBadgePicker by rememberSaveable { mutableStateOf(false) }
    var roomsTab by rememberSaveable { mutableStateOf(false) }
    var soundOn by remember { mutableStateOf(ChatFxPrefs.sound(context)) }
    var whiteWallpaper by remember { mutableStateOf(ChatFxPrefs.whiteWallpaper(context)) }

    LaunchedEffect(Unit) { ChatSounds.init(context) }
    // 🏰 Absolutions (Discord-style servers): start syncing + surface their toasts.
    LaunchedEffect(Unit) {
        AbsolutionHub.start(context)
        AbsolutionHub.toasts.collect { onShowToast(it) }
    }
    val latestSound by rememberUpdatedState(soundOn)
    val sfx: (Sfx, Float) -> Unit = remember(context) {
        { s, vol -> if (latestSound) ChatSounds.play(context, s, vol) }
    }

    val fx = rememberChatLayout()

    // MAGIN-X [ACTION:SOUND_ON/OFF] from the AI DM flips the chat sound toggle live.
    LaunchedEffect(Unit) {
        MaginX.uiEvents.collect { action ->
            if (action is MaginAction.Sound) soundOn = action.on
        }
    }

    val joinRoomWithFlyby: (String) -> Unit = { roomId ->
        onOpenConversation(onJoinRoom(roomId))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // v-2:6: clean white wallpaper by default (chat ⋯ → Wallpaper switches to the app wallpaper).
            .messagesWallpaper(whiteWallpaper)
    ) {
        // Inbox ⇄ conversation: Transition Studio moments "Open chat" and "Back".
        val chatStep = com.example.engine.transition.rememberNavStep(
            openConversationId, com.example.engine.transition.NavStep(com.example.engine.transition.Moment.OPEN_CHAT, 1)
        ) { _, to ->
            if (to == null) com.example.engine.transition.NavStep(com.example.engine.transition.Moment.BACK, -1)
            else com.example.engine.transition.NavStep(com.example.engine.transition.Moment.OPEN_CHAT, 1)
        }
        val chatFx = com.example.engine.transition.rememberResolvedTransition(chatStep, reducedMotion)
        AnimatedContent(
            targetState = openConversationId,
            transitionSpec = { com.example.engine.transition.absContentTransform(chatFx) },
            label = "messages_inbox_thread",
            modifier = Modifier.fillMaxSize()
        ) { conversationId ->
          Box(Modifier.fillMaxSize().then(absTransition(chatFx))) {
            if (conversationId == null) {
                ChatInbox(
                    myChatId = myChatId,
                    myBadge = myBadge,
                    connectionState = connectionState,
                    conversations = conversations,
                    typing = typing,
                    presence = presence,
                    publicRooms = publicRooms,
                    directory = directory,
                    roomsTab = roomsTab,
                    onRoomsTab = { roomsTab = it },
                    onOpen = { onOpenConversation(it) },
                    onJoinRoom = joinRoomWithFlyby,
                    onStartDm = { onOpenConversation(onStartDm(it)) },
                    onNewChat = { showNewChat = true },
                    onCreateRoom = { showCreateRoom = true },
                    onPickBadge = { showBadgePicker = true },
                    onDelete = onDeleteConversation,
                    onRetry = onRetryConnection,
                    onBack = onBackToHome,
                    onShowToast = onShowToast
                )
            } else {
                BackHandler { onOpenConversation(null) }
                val conversation = conversations.firstOrNull { it.id == conversationId }
                val roomInfo = if (conversationId.startsWith("room:")) {
                    publicRooms.firstOrNull { ChatProtocol.roomConversationId(it.room.id) == conversationId }
                } else null
                val absServers by AbsolutionHub.servers.collectAsState()
                val absLock = if (conversationId.startsWith("room:")) remember(absServers, conversationId) { AbsolutionHub.postLock(conversationId.removePrefix("room:")) } else null
                ChatThread(
                    conversationId = conversationId,
                    conversation = conversation,
                    roomInfo = roomInfo,
                    postLock = absLock,
                    myChatId = myChatId,
                    connectionState = connectionState,
                    typingName = typing[conversationId],
                    presence = presence,
                    directory = directory,
                    messagesFor = messagesFor,
                    onSend = onSend,
                    onReact = onReact,
                    onTyping = onTyping,
                    onMounted = onThreadMounted,
                    onUnmounted = onThreadUnmounted,
                    onRetry = onRetryConnection,
                    onBack = { onOpenConversation(null) },
                    onShowToast = onShowToast,
                    fx = fx,
                    soundOn = soundOn,
                    onToggleSound = {
                        soundOn = !soundOn
                        ChatFxPrefs.setSound(context, soundOn)
                        if (soundOn) ChatSounds.play(context, Sfx.XP_ORB, 0.7f)
                    },
                    sfx = sfx,
                    onDeleteMessage = onDeleteMessage,
                    whiteWallpaper = whiteWallpaper,
                    onToggleWallpaper = {
                        whiteWallpaper = !whiteWallpaper
                        ChatFxPrefs.setWhiteWallpaper(context, whiteWallpaper)
                        onShowToast(if (whiteWallpaper) "White wallpaper on" else "App wallpaper on")
                    }
                )
            }
          }
        }
    }

    if (showNewChat) {
        NewChatSheet(
            myChatId = myChatId,
            directory = directory,
            presence = presence,
            onDismiss = { showNewChat = false },
            onStartDm = { id ->
                showNewChat = false
                onOpenConversation(onStartDm(id))
            },
            onJoinRoom = { room ->
                showNewChat = false
                joinRoomWithFlyby(room)
            }
        )
    }
    if (showCreateRoom) {
        CreateRoomDialog(
            existing = publicRooms.map { it.room.id }.toSet(),
            onDismiss = { showCreateRoom = false },
            onCreate = { name, topic ->
                showCreateRoom = false
                onOpenConversation(onCreateRoom(name, topic))
                onShowToast("#${ChatProtocol.normalizeId(name)} created — share it with friends!")
            }
        )
    }
    if (showBadgePicker) {
        BadgePickerDialog(
            current = myBadge,
            onDismiss = { showBadgePicker = false },
            onPick = {
                showBadgePicker = false
                onSetBadge(it)
                sfx(Sfx.AMETHYST_CHIME, 0.8f)
                onShowToast(if (it == null) "Badge removed" else "Badge set: ${badgeLabel(it)}")
            }
        )
    }
}

// ============================================================================ inbox

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatInbox(
    myChatId: String,
    myBadge: String?,
    connectionState: MqttConnectionState,
    conversations: List<Conversation>,
    typing: Map<String, String>,
    presence: Map<String, PeerPresence>,
    publicRooms: List<PublicRoomInfo>,
    directory: List<DirectoryUser>,
    roomsTab: Boolean,
    onRoomsTab: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onJoinRoom: (String) -> Unit,
    onStartDm: (String) -> Unit,
    onNewChat: () -> Unit,
    onCreateRoom: () -> Unit,
    onPickBadge: () -> Unit,
    onDelete: (String) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onShowToast: (String) -> Unit
) {
    var pendingDelete by remember { mutableStateOf<Conversation?>(null) }
    val inboxContext = LocalContext.current
    val maginConversation = remember(conversations) { conversations.firstOrNull { it.id == ChatEngine.MAGIN_CONVERSATION_ID } }
    val dms = remember(conversations) { conversations.filter { it.kind == ChatKind.DM && it.id != ChatEngine.MAGIN_CONVERSATION_ID } }
    val roomConversations = remember(conversations) { conversations.filter { it.kind == ChatKind.ROOM } }
    val dmUnread = dms.sumOf { it.unread }
    val roomUnread = roomConversations.sumOf { it.unread }
    val now = System.currentTimeMillis()
    val activePeople = remember(directory, myChatId, presence) {
        val t = System.currentTimeMillis()
        directory.filter { it.id != myChatId }
            .filter { u ->
                val online = presence[u.id]?.online == true
                val age = t - u.lastSeenMillis
                // Ghost hygiene: nobody unseen for 30 days, and nameless default "Shadow_01" cards
                // (old/test installs that never set a name) only while they're actually around.
                online || (age < 30L * 24 * 3600_000L && !(u.name == "Shadow_01" && u.accountHash == null && age > 48L * 3600_000L))
            }
            .sortedByDescending { if (presence[it.id]?.online == true) Long.MAX_VALUE else it.lastSeenMillis }
            .take(20)
    }
    var personMenu by remember { mutableStateOf<DirectoryUser?>(null) }
    var hiddenCount by remember { mutableStateOf(ChatEngine.get(inboxContext).hiddenPeopleCount()) }

    Box(modifier = Modifier.fillMaxSize().testTag("messages_inbox")) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 14.dp, top = 6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("messages_back_home_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Plus tab", tint = Sky.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Messages",
                        color = Msg27.Ink,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                        letterSpacing = (-0.6).sp,
                        modifier = Modifier.absEditable("msg.inbox.header", "Messages title", text = true)
                    )
                }
                // 🎬 Replay the 5-minute ABSOLUTION anime trailer any time.
                com.example.ui.cinema.WatchTrailerBadge(modifier = Modifier.padding(end = 8.dp))
                NeonConnectionPill(state = connectionState, onRetry = onRetry)
            }

            // My ID card
            MyIdCard(
                myChatId = myChatId,
                myBadge = myBadge,
                onPickBadge = onPickBadge,
                onShowToast = onShowToast,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )

            // Direct Messages | Public Rooms
            NeonSegmentedTabs(
                roomsSelected = roomsTab,
                dmBadge = dmUnread,
                roomBadge = roomUnread,
                onSelect = onRoomsTab,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )

            AnimatedContent(
                targetState = roomsTab,
                transitionSpec = {
                    val dir = if (targetState) 1 else -1
                    (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { dir * it / 4 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(180)) { -dir * it / 4 } + fadeOut(tween(120)))
                },
                label = "inbox_tabs",
                modifier = Modifier.weight(1f)
            ) { rooms ->
                if (!rooms) {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize().testTag("messages_conversation_list")
                    ) {
                        item(key = "magin_x_pinned") {
                            MaginPinnedRow(
                                conversation = maginConversation,
                                onClick = { onOpen(ChatEngine.get(inboxContext).ensureMaginDm()) },
                                modifier = Modifier.testTag("conversation_row_magin_x")
                            )
                        }
                        if (activePeople.isNotEmpty()) {
                            item(key = "active_people") {
                                ActivePeopleStrip(
                                    people = activePeople, presence = presence, now = now, onStartDm = onStartDm,
                                    onLongPress = { personMenu = it },
                                    hiddenCount = hiddenCount,
                                    onRestoreHidden = {
                                        ChatEngine.get(inboxContext).unhideAllPeople()
                                        hiddenCount = 0
                                        onShowToast("Restored hidden people")
                                    }
                                )
                            }
                        } else if (hiddenCount > 0) {
                            item(key = "active_people_restore") {
                                TextButton(onClick = {
                                    ChatEngine.get(inboxContext).unhideAllPeople()
                                    hiddenCount = 0
                                }) { Text("Restore $hiddenCount hidden people", color = Sky.TextLow, fontSize = 11.sp) }
                            }
                        }
                        if (dms.isEmpty()) {
                            item(key = "empty") { EmptyInbox(onNewChat = onNewChat) }
                        }
                        items(dms, key = { it.id }) { conversation ->
                            ConversationRow(
                                conversation = conversation,
                                typingName = typing[conversation.id],
                                online = presence[conversation.targetId]?.online == true,
                                badge = directory.firstOrNull { it.id == conversation.targetId }?.badge,
                                onDelete = { pendingDelete = conversation },
                                modifier = Modifier
                                    .animateItem()
                                    .clip(RoundedCornerShape(18.dp))
                                    .combinedClickable(
                                        onClick = { onOpen(conversation.id) },
                                        onLongClick = { pendingDelete = conversation }
                                    )
                                    .testTag("conversation_row_${conversation.id}")
                            )
                        }
                    }
                } else {
                    // 🏰 Discord-style Absolutions (Public Rooms now live inside "Absolution HQ").
                    AbsolutionsPane(
                        conversations = conversations,
                        onOpenConversation = onOpen,
                        onStartDm = onStartDm,
                        onShowToast = onShowToast
                    )
                }
            }
        }

        // FAB (the Absolutions tab has its own ＋ in the server rail)
        if (!roomsTab) Surface(
            onClick = if (roomsTab) onCreateRoom else onNewChat,
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 18.dp, bottom = 22.dp)
                .testTag(if (roomsTab) "messages_create_room_btn" else "messages_new_chat_btn")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(Sky.Pink, Sky.Violet)))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Icon(if (roomsTab) Icons.Rounded.Groups else Icons.Rounded.Add, contentDescription = null, tint = Sky.OnAccent)
                Spacer(Modifier.width(8.dp))
                Text(if (roomsTab) "Create Room" else "New Chat", color = Sky.OnAccent, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
            }
        }
    }

    personMenu?.let { user ->
        AlertDialog(
            onDismissRequest = { personMenu = null },
            containerColor = Sky.Plum,
            titleContentColor = Sky.White,
            textContentColor = Sky.TextMid,
            title = { Text(user.name) },
            text = { Text("Remove ${user.name} from “On Absolution Chat”? You can restore hidden people any time from the strip.") },
            confirmButton = {
                TextButton(onClick = {
                    ChatEngine.get(inboxContext).hidePerson(user.id)
                    hiddenCount += 1
                    personMenu = null
                    onShowToast("Removed ${user.name}")
                }) { Text("Remove", color = Sky.Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { personMenu = null; onStartDm(user.id) }) { Text("Message", color = Sky.TextMid) }
            }
        )
    }

    pendingDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = Sky.Plum,
            titleContentColor = Sky.White,
            textContentColor = Sky.TextMid,
            title = { Text(if (conversation.kind == ChatKind.ROOM) "Leave room?" else "Delete chat?") },
            text = { Text("Remove “${conversation.title}” and its history from this device?") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(conversation.id)
                    pendingDelete = null
                }) { Text("Delete", color = Sky.Danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = Sky.TextMid) } }
        )
    }
}

@Composable
private fun MyIdCard(
    myChatId: String,
    myBadge: String?,
    onPickBadge: () -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // v-2:6: the big "YOUR CHAT ID" card became a small copyable chip next to your avatar + rank badge.
    val clipboard = LocalClipboardManager.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("messages_my_id_card")
            .absEditable("messages.idcard", "Messages ID card")
    ) {
        StoryAvatar(name = myChatId.ifBlank { "me" }, size = 34.dp, online = true, hasNew = false)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Msg27.PaperTint)
                .border(1.dp, Msg27.Hairline, RoundedCornerShape(50))
                .clickable {
                    if (myChatId.isNotBlank()) {
                        clipboard.setText(AnnotatedString(myChatId))
                        onShowToast("Chat ID copied: $myChatId")
                    }
                }
                .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                .testTag("messages_copy_id_btn")
        ) {
            Text(
                text = myChatId.ifBlank { "setting up…" },
                color = Msg27.TextMid,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp).testTag("messages_my_id")
            )
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy chat ID", tint = Msg27.TextLow, modifier = Modifier.size(14.dp))
        }
        Surface(
            onClick = onPickBadge,
            shape = RoundedCornerShape(50),
            color = Color.Transparent,
            modifier = Modifier.testTag("messages_badge_btn")
        ) {
            Box(modifier = Modifier.padding(4.dp)) {
                if (myBadge != null) RoleBadge(myBadge) else Text("+ Badge", color = Msg27.TextLow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun NeonSegmentedTabs(
    roomsSelected: Boolean,
    dmBadge: Int,
    roomBadge: Int,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(50))
            .background(Msg27.PaperTint)
            .padding(4.dp)
            .testTag("messages_segmented_tabs")
            .absEditable("messages.tabs", "Messages tabs")
    ) {
        val half = maxWidth / 2
        val indicatorX by animateDpAsState(
            targetValue = if (roomsSelected) half else 0.dp,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "tab_indicator"
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorX)
                .width(half)
                .fillMaxSize()
                .shadow(2.dp, RoundedCornerShape(50), clip = false)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            SegmentLabel("Direct Messages", selected = !roomsSelected, badge = dmBadge, onClick = { onSelect(false) }, modifier = Modifier.weight(1f).testTag("messages_tab_dm"))
            SegmentLabel("Absolutions", selected = roomsSelected, badge = roomBadge, onClick = { onSelect(true) }, modifier = Modifier.weight(1f).testTag("messages_tab_rooms"))
        }
    }
}

@Composable
private fun SegmentLabel(text: String, selected: Boolean, badge: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Text(
            text,
            color = if (selected) Msg27.Ink else Sky.TextLow,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp
        )
        if (badge > 0) {
            Spacer(Modifier.width(6.dp))
            UnreadBadge(badge, color = if (selected) Msg27.Accent2 else Sky.Cyan)
        }
    }
}

@Composable
private fun UnreadBadge(count: Int, color: Color = Sky.Cyan) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 18.dp)
            .widthIn(min = 18.dp)
            .clip(CircleShape)
            .background(color)
            .padding(horizontal = 5.dp)
            .testTag("conversation_unread_badge")
    ) {
        Text(if (count > 99) "99+" else count.toString(), color = if (color == Sky.OnAccent) Sky.Ink else Sky.OnAccent, fontSize = 10.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ActivePeopleStrip(
    people: List<DirectoryUser>,
    presence: Map<String, PeerPresence>,
    now: Long,
    onStartDm: (String) -> Unit,
    onLongPress: (DirectoryUser) -> Unit = {},
    hiddenCount: Int = 0,
    onRestoreHidden: () -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.absEditable("chats.people", "Active people strip")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ON ABSOLUTION CHAT", color = Sky.TextLow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
            Spacer(Modifier.weight(1f))
            Text(
                if (hiddenCount > 0) "Restore $hiddenCount" else "Hold to remove",
                color = Sky.TextLow.copy(alpha = 0.7f),
                fontSize = 10.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (hiddenCount > 0) Modifier.clickable { onRestoreHidden() } else Modifier)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(people, key = { "p_${it.id}" }) { user ->
                val online = presence[user.id]?.online == true || now - user.lastSeenMillis < ChatProtocol.LIVE_WINDOW_MS
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(62.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .combinedClickable(onClick = { onStartDm(user.id) }, onLongClick = { onLongPress(user) })
                        .padding(vertical = 2.dp)
                        .testTag("active_person_${user.id}")
                ) {
                    NeonAvatar(name = user.name, size = 52.dp, online = online)
                    Spacer(Modifier.height(4.dp))
                    Text(user.name, color = Sky.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun EmptyInbox(onNewChat: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 40.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Sky.Cyan.copy(alpha = 0.22f), Sky.Pink.copy(alpha = 0.22f))))
        ) {
            Icon(Icons.Rounded.Forum, contentDescription = null, tint = Sky.Cyan, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("No direct messages yet", color = Sky.White, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Share your chat ID, reveal a friend's ID in Discover Users, or hop into a Public Room.",
            color = Sky.TextMid,
            textAlign = TextAlign.Center,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = onNewChat) { Text("Start a chat", color = Sky.Pink, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    typingName: String?,
    online: Boolean,
    badge: String?,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null
) {
    val unread = conversation.unread > 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.absEditable("msg.row", "Conversation rows")
            .fillMaxWidth()
            // v-2:6: no card borders: rows on paper with a thin separator, story ring when something is new.
            .drawBehind {
                drawRect(Msg27.Separator, topLeft = Offset(78.dp.toPx(), size.height - 1f), size = Size(size.width - 78.dp.toPx(), 1f))
            }
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        StoryAvatar(name = conversation.title, size = 54.dp, online = online, hasNew = unread, isRoom = conversation.kind == ChatKind.ROOM)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = conversation.title,
                    color = Sky.White,
                    fontWeight = if (unread) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badge != null) {
                    Spacer(Modifier.width(6.dp))
                    RoleBadge(badge)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatListTime(conversation.lastTimestampMillis),
                    fontSize = 11.sp,
                    color = if (unread) Sky.Cyan else Sky.TextLow
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (typingName != null) {
                    TypingDots(dotSize = 5.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (conversation.kind == ChatKind.ROOM) "$typingName is typing…" else "typing…",
                        color = Sky.Cyan,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    if (conversation.lastOutgoing && conversation.lastStatus != null) {
                        StatusTick(conversation.lastStatus, onBubble = false)
                        Spacer(Modifier.width(4.dp))
                    }
                    val text = previewText(conversation.lastText)
                    val preview = when {
                        conversation.lastText.isBlank() -> if (conversation.kind == ChatKind.ROOM) "Room joined — say hi!" else "Say hi 👋"
                        conversation.lastOutgoing -> "You: $text"
                        conversation.kind == ChatKind.ROOM -> "${conversation.lastSenderName}: $text"
                        else -> text
                    }
                    Text(
                        text = preview,
                        color = if (unread) Sky.White else Sky.TextMid,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (unread) {
                    Spacer(Modifier.width(8.dp))
                    UnreadBadge(conversation.unread)
                }
            }
        }
        // (Delete moved to long-press on the row: no trash icon on every chat.)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PublicRoomsList(
    publicRooms: List<PublicRoomInfo>,
    roomConversations: List<Conversation>,
    typing: Map<String, String>,
    onJoinRoom: (String) -> Unit,
    onOpen: (String) -> Unit,
    onLongPress: (Conversation) -> Unit
) {
    val directoryIds = publicRooms.map { ChatProtocol.roomConversationId(it.room.id) }.toSet()
    val privateRooms = roomConversations.filter { it.id !in directoryIds }
    val sorted = remember(publicRooms) {
        publicRooms.sortedWith(compareByDescending<PublicRoomInfo> { it.room.id == "general" }.thenByDescending { it.activeCount }.thenBy { it.room.name })
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().testTag("public_rooms_list")
    ) {
        item(key = "hangout_lounge") {
            val loungeCtx = LocalContext.current
            com.example.ui.components.HangoutLoungeBar(
                modifier = Modifier.padding(bottom = 4.dp),
                onToast = { msg -> android.widget.Toast.makeText(loungeCtx, msg, android.widget.Toast.LENGTH_SHORT).show() }
            )
        }
        item(key = "rooms_header") {
            Text("LIVE ROOMS", color = Sky.TextLow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
        }
        items(sorted, key = { "room_${it.room.id}" }) { info ->
            val convId = ChatProtocol.roomConversationId(info.room.id)
            val conversation = roomConversations.firstOrNull { it.id == convId }
            PublicRoomRow(
                info = info,
                unread = conversation?.unread ?: 0,
                typingName = typing[convId],
                lastLine = conversation?.takeIf { it.lastText.isNotBlank() }?.let { "${if (it.lastOutgoing) "You" else it.lastSenderName}: ${previewText(it.lastText)}" },
                onLeave = conversation?.let { c -> { onLongPress(c) } },
                modifier = Modifier
                    .animateItem()
                    .clip(RoundedCornerShape(18.dp))
                    .combinedClickable(
                        onClick = { if (conversation != null) onOpen(convId) else onJoinRoom(info.room.id) },
                        onLongClick = { conversation?.let(onLongPress) }
                    )
                    .testTag("public_room_${info.room.id}")
            )
        }
        if (privateRooms.isNotEmpty()) {
            item(key = "private_header") {
                Text("YOUR PRIVATE ROOMS", color = Sky.TextLow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 8.dp))
            }
            items(privateRooms, key = { it.id }) { conversation ->
                ConversationRow(
                    conversation = conversation,
                    typingName = typing[conversation.id],
                    online = false,
                    badge = null,
                    onDelete = { onLongPress(conversation) },
                    modifier = Modifier
                        .animateItem()
                        .clip(RoundedCornerShape(18.dp))
                        .combinedClickable(onClick = { onOpen(conversation.id) }, onLongClick = { onLongPress(conversation) })
                )
            }
        }
    }
}

@Composable
private fun PublicRoomRow(
    info: PublicRoomInfo,
    unread: Int,
    typingName: String?,
    lastLine: String?,
    modifier: Modifier = Modifier,
    onLeave: (() -> Unit)? = null
) {
    val live = info.activeCount > 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.absEditable("chats.room", "Public room rows")
            .fillMaxWidth()
            .skyGlass(RoundedCornerShape(18.dp), border = if (info.joined) Sky.Pink.copy(alpha = 0.5f) else Sky.GlassBorder)
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        NeonAvatar(name = info.room.name, size = 50.dp, online = live, isRoom = true)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${info.room.name}", color = Sky.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                LiveCountPill(info.activeCount)
                Spacer(Modifier.weight(1f))
                if (unread > 0) UnreadBadge(unread)
            }
            Spacer(Modifier.height(3.dp))
            when {
                typingName != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    TypingDots(dotSize = 5.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("$typingName is typing…", color = Sky.Cyan, fontSize = 13.sp, maxLines = 1)
                }
                else -> Text(info.room.topic, color = Sky.TextMid, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (lastLine != null && typingName == null) {
                Text(lastLine, color = Sky.TextLow, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (info.activeMembers.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    info.activeMembers.take(5).forEachIndexed { i, m ->
                        NeonAvatar(name = m.name, size = 22.dp, online = false, modifier = Modifier.offset(x = (-6 * i).dp))
                    }
                    if (info.activeCount > 5) {
                        Text("+${info.activeCount - 5}", color = Sky.TextLow, fontSize = 11.sp, modifier = Modifier.offset(x = (-24).dp))
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (info.joined) "OPEN" else "JOIN",
            color = if (info.joined) Sky.Cyan else Sky.OnAccent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(if (info.joined) Sky.Cyan.copy(alpha = 0.14f) else Sky.Pink)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        if (info.joined && onLeave != null) {
            IconButton(onClick = onLeave, modifier = Modifier.size(36.dp).testTag("room_leave_${info.room.id}")) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Leave room", tint = Sky.TextLow, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun LiveCountPill(count: Int) {
    val transition = rememberInfiniteTransition(label = "live_pill")
    val a by transition.animateFloat(0.4f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "live_alpha")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background((if (count > 0) Sky.XpGreen else Sky.TextLow).copy(alpha = 0.13f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Box(
            Modifier
                .size(6.dp)
                .alpha(if (count > 0) a else 0.6f)
                .clip(CircleShape)
                .background(if (count > 0) Sky.XpGreen else Sky.TextLow)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            if (count > 0) "$count online" else "quiet",
            color = if (count > 0) Sky.XpGreen else Sky.TextLow,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

// ============================================================================ thread

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatThread(
    conversationId: String,
    conversation: Conversation?,
    roomInfo: PublicRoomInfo?,
    myChatId: String,
    connectionState: MqttConnectionState,
    typingName: String?,
    presence: Map<String, PeerPresence>,
    directory: List<DirectoryUser>,
    messagesFor: (String) -> Flow<List<ChatMessage>>,
    onSend: (String, String, ChatMessage?) -> Unit,
    onReact: (String, String, String) -> Unit,
    onTyping: (String, Boolean) -> Unit,
    onMounted: (String) -> Unit,
    onUnmounted: (String) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onShowToast: (String) -> Unit,
    fx: ChatLayoutController,
    soundOn: Boolean,
    onToggleSound: () -> Unit,
    sfx: (Sfx, Float) -> Unit,
    onDeleteMessage: (conversationId: String, messageId: String, forEveryone: Boolean) -> Unit = { _, _, _ -> },
    /** Non-null = read-only for me (📣 announcement chambers): the reason shown in the composer. */
    postLock: String? = null,
    whiteWallpaper: Boolean = true,
    onToggleWallpaper: () -> Unit = {}
) {
    val latestMounted by rememberUpdatedState(onMounted)
    val latestUnmounted by rememberUpdatedState(onUnmounted)
    val mobHostContext = LocalContext.current
    DisposableEffect(conversationId) {
        latestMounted(conversationId)
        onDispose {
            latestUnmounted(conversationId)
            fx.typing = false
            com.example.voice.VoiceQueueManager.stopAll() // leaving the chat silences every voice
        }
    }

    // ⚔️ Arcade / 🎧 Lounge live channel (MQTT side topic + Supabase Realtime Broadcast).
    DisposableEffect(conversationId) {
        com.example.social.ArcadeHub.start(mobHostContext)
        com.example.social.ArcadeNet.open(mobHostContext, conversationId)
        onDispose { com.example.social.ArcadeNet.close(mobHostContext, conversationId) }
    }

    val scope = rememberCoroutineScope()
    val messagesFlow = remember(conversationId) { messagesFor(conversationId) }
    val messages by messagesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val listState = rememberLazyListState()
    var draft by rememberSaveable(conversationId) { mutableStateOf("") }
    var replyTo by remember(conversationId) { mutableStateOf<ChatMessage?>(null) }
    var showMemes by rememberSaveable { mutableStateOf(false) }
    var showArcade by rememberSaveable { mutableStateOf(false) }
    var arcadeGame by rememberSaveable { mutableStateOf<String?>(null) }
    var showVault by rememberSaveable { mutableStateOf(false) }
    val title = if (conversationId == ChatEngine.MAGIN_CONVERSATION_ID) ChatEngine.MAGIN_NAME
        else conversation?.title ?: conversationId.substringAfter(':').let { if (conversationId.startsWith("room:")) "#$it" else it }
    val isRoom = conversation?.kind == ChatKind.ROOM || conversationId.startsWith("room:")
    val peerId = conversation?.targetId ?: conversationId.substringAfter(':')
    val peerPresence = if (!isRoom) presence[peerId] else null
    val peerBadge = if (!isRoom) directory.firstOrNull { it.id == peerId }?.badge else null
    val rows = remember(messages) { buildThreadRows(messages) }
    val activeIds = remember(roomInfo) { roomInfo?.activeMembers?.map { it.userId }?.toSet() ?: emptySet() }
    val badgeOf = remember(directory) { directory.associate { it.id to it.badge } }
    val isOnline: (String) -> Boolean = { id -> id in activeIds || presence[id]?.online == true }
    val mentionTokens = remember(myChatId) { listOf("@$myChatId", "@everyone", "@here").filter { it.length > 1 } }

    // ── MAGIN-X: AI DM, live referee, @ai and ✨ AI Reply
    val threadContext = LocalContext.current
    val isMaginDm = conversationId == ChatEngine.MAGIN_CONVERSATION_ID
    val referee: com.example.ui.chat.MaginRefereeController? = rememberMaginReferee(conversationId, messages)
    val bubbleBounds = remember(conversationId) { HashMap<String, Rect>() }
    val maginThinking by MaginChatAgent.thinking.collectAsState()
    val maginBusy = conversationId in maginThinking
    val maginStreams by MaginChatAgent.streaming.collectAsState()
    val maginLive = maginStreams[conversationId]
    var aiChips by remember(conversationId) { mutableStateOf<List<String>>(emptyList()) }
    var aiChipsLoading by remember(conversationId) { mutableStateOf(false) }
    /** True once the chips on screen came from MAGIN-X (vs. the instant on-device set). */
    var aiChipsSmart by remember(conversationId) { mutableStateOf(false) }
    var chipsDismissedFor by remember(conversationId) { mutableStateOf<String?>(null) }
    var chipSalt by remember(conversationId) { mutableIntStateOf(0) }
    val maginCore by MaginX.lastCore.collectAsState()

    // Turbo memes: disk cache + thumbnails warmed the moment a chat opens, so the picker is instant.
    LaunchedEffect(Unit) {
        com.example.data.MemeFeed.attach(threadContext)
        ChatImpact.attach(threadContext)
        withContext(Dispatchers.IO) {
            runCatching { com.example.data.MemeFeed.prefetch { ChatImages.warm(threadContext, it) } }
        }
    }

    // Smart replies BEFORE you type: instant on-device chips the moment a message lands, then
    // MAGIN-X (who can see memes/GIFs/videos) swaps in six fresh AI replies a beat later.
    val lastIncoming = messages.lastOrNull { !it.outgoing && it.text.isNotBlank() }
    val lastIsMine = messages.lastOrNull()?.outgoing == true
    LaunchedEffect(lastIncoming?.id, chipSalt) {
        val last = lastIncoming ?: return@LaunchedEffect
        if (isMaginDm || lastIsMine && chipSalt == 0 || chipsDismissedFor == last.id) return@LaunchedEffect
        aiChips = MaginInstinct.suggest(last, messages, salt = chipSalt)
        aiChipsSmart = false
        aiChipsLoading = true
        val ctxLines = messages.takeLast(8).map { m -> "${if (m.outgoing) "Me" else m.senderName}: ${previewText(m.text).take(200)}" }
        val visual = if (com.example.ai.magin.MaginVision.isVisual(last.text)) com.example.ai.magin.MaginVision.load(threadContext, last.text) else null
        val smart = runCatching { MaginX.quickReplies(last.senderName, previewText(last.text), ctxLines, image = visual) }
            .getOrDefault(emptyList()).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        aiChipsLoading = false
        if (smart.size >= 3 && lastIncoming?.id == last.id && draft.isBlank()) {
            aiChips = (smart + aiChips.filter { it !in smart }).take(6)
            aiChipsSmart = true
        }
    }

    LaunchedEffect(draft.isNotBlank()) { fx.typing = draft.isNotBlank() }

    // Auto-scroll to the newest message (and to the typing / MAGIN-X indicators when they appear).
    LaunchedEffect(rows.size, typingName != null, maginBusy) {
        val last = rows.size + (if (typingName != null) 1 else 0) + (if (maginBusy) 1 else 0) - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }
    LaunchedEffect(maginBusy) { if (maginBusy) sfx(Sfx.AI_PULSE, 0.6f) }

    // Event FX: incoming message → click (or a heartbeat on @mention); reactions → chime.
    var primed by remember(conversationId) { mutableStateOf(false) }
    var lastMessageId by remember(conversationId) { mutableStateOf<String?>(null) }
    var lastReactionTotal by remember(conversationId) { mutableIntStateOf(0) }
    val reactionTotal = messages.sumOf { it.reactions.size }
    LaunchedEffect(messages) {
        val last = messages.lastOrNull()
        if (!primed) {
            if (messages.isNotEmpty() || last == null) {
                lastMessageId = last?.id
                lastReactionTotal = reactionTotal
                delay(600)
                primed = true
            }
            return@LaunchedEffect
        }
        if (last != null && last.id != lastMessageId) {
            lastMessageId = last.id
            // Social tokens get their own sound (works for both sides).
            com.example.social.SocialTokens.parse(last.text)?.let { tok ->
                when (tok.kind) {
                    "drop" -> sfx(Sfx.AMETHYST_CHIME, 0.9f)
                    "lobby" -> sfx(Sfx.LEVEL_UP, 0.6f)
                    else -> Unit
                }
            }
            if (!last.outgoing) {
                val mentioned = mentionTokens.any { last.text.contains(it, ignoreCase = true) }
                if (mentioned) ChatImpact.thump()
                sfx(if (mentioned) Sfx.WARDEN_HEARTBEAT else Sfx.SCULK_CLICK, if (mentioned) 1f else 0.8f)
            }
        }
        if (reactionTotal > lastReactionTotal) sfx(Sfx.AMETHYST_CHIME, 0.85f)
        lastReactionTotal = reactionTotal
    }

    fun send(text: String) {
        var clean = text.trim()
        if (clean.isEmpty() || myChatId.isBlank()) return
        aiChips = emptyList()
        aiChipsLoading = false
        chipsDismissedFor = lastIncoming?.id
        val lower = clean.lowercase()
        // In the MAGIN-X DM a roast battle is just a message: MAGIN-X claps back itself.
        if (lower.startsWith("/roastbattle") && !isMaginDm) {
            if (com.example.social.ChatGames.busy(conversationId)) { onShowToast("A chat game is already running here"); return }
            val arg = clean.substringAfter(' ', "").trim().removePrefix("@").trim()
            val opponent: Pair<String, String>? = when {
                arg.isBlank() && !isRoom -> peerId to title
                arg.isBlank() -> null
                else -> directory.firstOrNull { it.id.equals(arg, true) || it.name.equals(arg, true) }?.let { it.id to it.name }
                    ?: directory.firstOrNull { it.name.startsWith(arg, true) }?.let { it.id to it.name }
                    ?: messages.lastOrNull { !it.outgoing && it.senderId != ChatEngine.MAGIN_ID && (it.senderName.equals(arg, true) || it.senderId.equals(arg, true) || it.senderName.startsWith(arg, true)) }
                        ?.let { it.senderId to it.senderName }
                    ?: if (!isRoom) peerId to title else null
            }
            if (opponent == null || opponent.first == myChatId) { onShowToast("Who? Use /roastbattle @name (someone in this chat)"); return }
            com.example.social.ChatGames.startRoastBattle(threadContext, conversationId, opponent.first, opponent.second)
            ChatImpact.wardenBoom()
            return
        }
        com.example.social.XpLedger.onChatMessage(clean)
        when {
            isMaginDm -> {
                onSend(conversationId, clean, replyTo)
                MaginChatAgent.replyInMaginDm(threadContext, clean, messages)
            }
            MaginChatAgent.isAiCommand(clean) -> {
                // @ai <prompt>: my message goes out normally, then this phone answers as MAGIN-X for everyone.
                val askId = java.util.UUID.randomUUID().toString()
                val target = replyTo
                ChatEngine.get(threadContext).send(conversationId, clean, target, presetId = askId)
                MaginChatAgent.answer(
                    context = threadContext,
                    conversationId = conversationId,
                    isRoom = isRoom,
                    rawText = clean,
                    askerMessageId = askId,
                    askerName = ChatEngine.get(threadContext).currentUserName.ifBlank { myChatId },
                    replyTarget = target,
                    recent = messages
                )
            }
            else -> onSend(conversationId, clean, replyTo)
        }
        replyTo = null
        sfx(Sfx.BOW_SHOOT, 0.9f)
        scope.launch {
            delay(260)
            sfx(Sfx.XP_ORB, 0.7f)
        }
    }

    var rootTop by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootTop = it.boundsInRoot().top }
            .testTag("chat_thread_$conversationId")
    ) {
        Column(modifier = Modifier.fillMaxSize().chatImpactCamera().imePadding()) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth().absEditable("chat.header", "Chat header")
                    // v-2:6: one slim glass bar with a hairline.
                    .background(Msg27.Glass)
                    .drawBehind {
                        drawRect(Msg27.Hairline, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
                    }
                    .statusBarsPadding()
                    .padding(start = 2.dp, end = 4.dp, top = 4.dp, bottom = 6.dp)
                    .onGloballyPositioned { fx.headerBottomPx = it.boundsInRoot().bottom - rootTop }
            ) {
                IconButton(onClick = onBack, modifier = Modifier.absEditable("chat.back", "Back button").testTag("chat_thread_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to inbox", tint = Sky.White)
                }
                if (isMaginDm) {
                    MaginAvatar(size = 40.dp)
                } else {
                    StoryAvatar(name = title, size = 40.dp, online = if (isRoom) (roomInfo?.activeCount ?: 0) > 0 else peerPresence?.online == true, hasNew = false, isRoom = isRoom)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            color = Sky.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).absEditable("chat.title", "Chat title", text = true).testTag("chat_thread_title")
                        )
                        if (isMaginDm) {
                            Spacer(Modifier.width(6.dp))
                            MaginAiBadge()
                        } else if (peerBadge != null) {
                            Spacer(Modifier.width(6.dp))
                            RoleBadge(peerBadge)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isMaginDm) {
                            Text(
                                text = if (maginBusy) "thinking…" else (maginCore?.tag ?: "⚡ supreme AI core"),
                                color = Sky.Cyan,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (typingName != null) {
                            TypingDots(dotSize = 4.dp)
                            Spacer(Modifier.width(5.dp))
                        }
                        if (!isMaginDm) {
                        val subtitle = when {
                            typingName != null -> if (isRoom) "$typingName is typing…" else "typing…"
                            isRoom -> roomInfo?.let { "${it.activeCount} online · ${it.room.topic}" } ?: "Room · $peerId"
                            peerPresence?.online == true -> "online"
                            peerPresence?.lastSeenMillis != null -> "last seen ${formatListTime(peerPresence.lastSeenMillis)}"
                            else -> "@$peerId"
                        }
                        Text(
                            text = subtitle,
                            color = if (typingName != null) Sky.Cyan else if (peerPresence?.online == true) Sky.XpGreen else Sky.TextLow,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        }
                    }
                }
                // v-2:6: voices and wallpaper live in one ⋯ menu.
                // The most-used one (sound) keeps its own icon.
                val voiceCtx = LocalContext.current
                var voicesOn by remember { mutableStateOf(com.example.voice.NeuralVoice.enabled(voiceCtx)) }
                var moreOpen by remember { mutableStateOf(false) }
                val speaking by com.example.voice.VoiceQueueManager.speaking.collectAsState()
                IconButton(onClick = onToggleSound, modifier = Modifier.size(40.dp).testTag("chat_sound_toggle")) {
                    Icon(
                        if (soundOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = if (soundOn) "Mute chat sounds" else "Unmute chat sounds",
                        tint = if (soundOn) Msg27.Ink else Sky.TextLow
                    )
                }
                Box {
                    IconButton(onClick = { moreOpen = true }, modifier = Modifier.size(40.dp).testTag("chat_more_btn")) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = Msg27.Ink)
                    }
                    androidx.compose.material3.DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(if (!voicesOn) "🔇  Voices: off" else if (speaking != null) "🔊  Voices: speaking" else "🎙️  Voices: on") },
                            onClick = {
                                com.example.voice.NeuralVoice.unlock()
                                voicesOn = com.example.voice.NeuralVoice.toggle(voiceCtx)
                                if (!voicesOn) com.example.voice.VoiceQueueManager.stopAll()
                            },
                            modifier = Modifier.testTag("chat_voice_toggle")
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(if (whiteWallpaper) "🖼️  Wallpaper: white" else "🖼️  Wallpaper: app") },
                            onClick = { moreOpen = false; onToggleWallpaper() },
                            modifier = Modifier.testTag("chat_wallpaper_toggle")
                        )
                    }
                }
                ConnectionDot(state = connectionState, onRetry = onRetry)
            }

            if (referee != null) {
                // v-2:6: one thin strip; ˄ folds it away, and it hides itself while you scroll up through history.
                var stripOpen by rememberSaveable { mutableStateOf(true) }
                val readingHistory by remember { derivedStateOf { listState.canScrollForward && listState.firstVisibleItemIndex > 2 } }
                AnimatedVisibility(visible = stripOpen && !readingHistory) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Msg27.Glass)
                        .drawBehind { drawRect(Msg27.Hairline, topLeft = Offset(0f, size.height - 1f), size = Size(size.width, 1f)) }
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .absEditable("chat.strip", "Referee strip")
                ) {
                    RefereePill(
                        enabled = referee.enabled,
                        elected = referee.isElected,
                        thinking = referee.thinking,
                        onToggle = {
                            referee.toggle()
                            sfx(if (referee.enabled) Sfx.AMETHYST_CHIME else Sfx.SCULK_CLICK, 0.7f)
                            onShowToast(if (referee.enabled) "👁️ MAGIN-X is watching this chat" else "AI Referee off")
                        },
                        modifier = Modifier.absEditable("chat.referee", "AI referee pill").testTag("chat_ai_referee_pill")
                    )
                    if (referee.enabled) MoodPill(mood = referee.mood)
                    MaginEmotionMeter()
                    Spacer(Modifier.width(6.dp))
                    AuraBoardPill(conversationId = conversationId)
                    Text(
                        "˄",
                        color = Msg27.TextLow,
                        fontSize = 16.sp,
                        modifier = Modifier.clip(CircleShape).clickable { stripOpen = false }.padding(horizontal = 8.dp)
                    )
                }
                }
                if (!stripOpen) {
                    Text(
                        "˅ Referee · vibe",
                        color = Msg27.TextLow,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 10.dp, top = 2.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Msg27.Glass)
                            .clickable { stripOpen = true }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                            .testTag("chat_strip_open")
                    )
                }
                // Banners removed: MAGIN-X never clouds the chat (opinions arrive as one short reply instead).
            }

            // Messages
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat_message_list")
            ) {
                if (rows.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = if (isRoom) "Welcome to $title ✦\nMessages here are public to everyone in the room."
                            else "Say hi to $title 👋\nSwipe a message to reply · double-tap to ❤",
                            color = Sky.TextMid,
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().padding(top = 40.dp, start = 24.dp, end = 24.dp)
                        )
                    }
                }
                items(rows, key = { it.key }) { row ->
                    when (row) {
                        is ThreadRow.DayHeader -> DayChip(row.label)
                        is ThreadRow.Bubble -> Column(modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                            if (referee != null && referee.topicDividers.containsKey(row.message.id)) TopicShiftDivider()
                            MessageBubble(
                                message = row.message,
                                isRoom = isRoom,
                                firstInGroup = row.firstInGroup,
                                lastInGroup = row.lastInGroup,
                                myChatId = myChatId,
                                senderOnline = isOnline(row.message.senderId),
                                senderBadge = row.message.senderBadge ?: badgeOf[row.message.senderId],
                                onReply = { replyTo = it },
                                onReact = { emoji -> onReact(conversationId, row.message.id, emoji) },
                                onCopy = onShowToast,
                                refereeBadge = referee?.badges?.get(row.message.id),
                                vibeTag = referee?.vibeTags?.get(row.message.senderId),
                                arrowNote = referee?.arrowNotes?.get(row.message.id),
                                showMaginSender = !isMaginDm,
                                onBounds = { r -> bubbleBounds[row.message.id] = Rect(r.left, r.top - rootTop, r.right, r.bottom - rootTop) },
                                canUnsend = row.message.outgoing || isMaginDm,
                                onDelete = { everyone ->
                                    onDeleteMessage(conversationId, row.message.id, everyone)
                                    onShowToast(if (everyone) "Deleted for everyone 🗑️" else "Deleted for you 🗑️")
                                }
                            )
                        }
                    }
                }
                if (typingName != null) {
                    item(key = "typing_indicator") { TypingBubble(name = typingName) }
                }
                if (maginBusy) {
                    item(key = "magin_thinking") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp, start = 2.dp)) {
                            MaginAvatar(size = 28.dp)
                            Spacer(Modifier.width(8.dp))
                            if (maginLive.isNullOrBlank()) MaginThinkingPulse()
                            else Text(
                                maginLive + " ▍",
                                color = Msg27.Ink,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                modifier = if (isMaginDm) Modifier.weight(1f, fill = false)
                                else Modifier
                                    .widthIn(max = 290.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFFF6F3FF))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // ✨ AI Reply chips
            AnimatedVisibility(
                visible = (aiChips.isNotEmpty() || aiChipsLoading) && draft.isBlank(),
                enter = expandVertically(spring(dampingRatio = 0.8f)) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Sky.PlumDeep.copy(alpha = 0.9f))
                        .absEditable("chat.replychips", "AI reply chips").testTag("chat_ai_reply_chips")
                ) {
                    item(key = "chips_head") {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 6.dp)) {
                            if (aiChipsLoading) MaginThinkingPulse(label = if (aiChips.isEmpty()) "MAGIN-X COOKING…" else "⚡")
                            else Text(if (aiChipsSmart) "✨" else "⚡", fontSize = 16.sp)
                        }
                    }
                    items(aiChips, key = { it }) { chip ->
                        Text(
                            text = chip,
                            color = Sky.White,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Brush.linearGradient(listOf(Sky.Cyan.copy(alpha = 0.22f), Sky.Violet.copy(alpha = 0.22f))))
                                .border(1.dp, (if (aiChipsSmart) Sky.Cyan else Sky.PinkSoft).copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .animateItem()
                                .clickable {
                                    aiChips = emptyList()
                                    send(chip)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    item(key = "chips_close") {
                        IconButton(onClick = { chipsDismissedFor = lastIncoming?.id; aiChips = emptyList(); aiChipsLoading = false }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Hide AI replies", tint = Sky.TextMid)
                        }
                    }
                }
            }

            // Reply preview
            AnimatedVisibility(
                visible = replyTo != null,
                enter = expandVertically(spring(dampingRatio = 0.8f)) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val r = replyTo
                if (r != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Sky.PlumDeep.copy(alpha = 0.94f))
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp)
                            .testTag("chat_reply_preview")
                    ) {
                        Box(Modifier.width(3.dp).height(34.dp).background(Sky.Pink))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Replying to ${if (r.outgoing) "yourself" else r.senderName}", color = Sky.PinkSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(previewText(r.text), color = Sky.TextMid, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { replyTo = null }) { Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", tint = Sky.TextMid) }
                    }
                }
            }

            // 📋 Smart Clipboard Image Auto-Catch: copy an image / GIF / video link (or "Copy image"
            // anywhere) and it's offered right above the input the moment you come back.
            var clipOffer by remember(conversationId) { mutableStateOf<com.example.ui.chat.MediaSanitizer.ClipImage?>(null) }
            var clipCheck by remember { mutableStateOf(0) }
            var clipUploading by remember { mutableStateOf(false) }
            val clipLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
            DisposableEffect(clipLifecycle) {
                val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
                    if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) clipCheck++
                }
                clipLifecycle.lifecycle.addObserver(obs)
                onDispose { clipLifecycle.lifecycle.removeObserver(obs) }
            }
            LaunchedEffect(clipCheck, conversationId) {
                delay(450) // Android 10+ only lets the focused window read the clipboard
                com.example.ui.chat.MediaSanitizer.peekClipboardImage(threadContext)?.let { c ->
                    com.example.ui.chat.MediaSanitizer.markOffered(c)
                    clipOffer = c
                }
            }
            val offer = clipOffer
            if (offer != null && myChatId.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Sky.PlumDeep.copy(alpha = 0.94f))
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp)
                        .testTag("chat_clipboard_catch")
                ) {
                    AsyncImage(
                        model = offer.uri ?: offer.url,
                        imageLoader = remember(threadContext) { ChatImages.loader(threadContext) },
                        contentDescription = "Copied image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Sky.Cyan.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (clipUploading) "Uploading copied image…" else "📋 Send the image you copied?",
                        color = Sky.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Send",
                        color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Sky.Cyan)
                            .clickable(enabled = !clipUploading) {
                                val url = offer.url
                                val uri = offer.uri
                                if (url != null) {
                                    send(url)
                                    clipOffer = null
                                } else if (uri != null) {
                                    clipUploading = true
                                    scope.launch {
                                        val up = com.example.ui.chat.MediaSanitizer.upload(threadContext, uri, offer.mime)
                                        clipUploading = false
                                        if (up != null) { send(up); clipOffer = null } else onShowToast("Couldn't upload the image — check your connection")
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("chat_clipboard_send")
                    )
                    IconButton(onClick = { clipOffer = null }) { Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Sky.TextMid) }
                }
            }

            // Input bar (v-2:6): ＋ · one rounded glass box (memes · field · ✨) · mic ⇄ send
            val speechLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val heard = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!heard.isNullOrBlank()) {
                    draft = if (draft.isBlank()) heard else "$draft $heard"
                    onTyping(conversationId, true)
                }
            }
            var plusOpen by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth().absEditable("chat.composer", "Message composer")
                    .onGloballyPositioned { fx.inputTopPx = it.boundsInRoot().top - rootTop }
                    .background(Brush.verticalGradient(listOf(Msg27.Paper.copy(alpha = 0f), Msg27.Paper.copy(alpha = if (whiteWallpaper) 0.94f else 0.7f))))
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Msg27.PaperTint)
                            .clickable { plusOpen = true }
                            .testTag("chat_plus_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Attach", tint = Msg27.Ink)
                    }
                    androidx.compose.material3.DropdownMenu(expanded = plusOpen, onDismissRequest = { plusOpen = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("🎞  Memes & GIFs") },
                            onClick = { plusOpen = false; showMemes = true }
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("🎮  Games") },
                            onClick = { plusOpen = false; showArcade = true },
                            modifier = Modifier.absEditable("chat.arcade", "Arcade button").testTag("chat_arcade_btn")
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Msg27.Glass)
                        .border(1.dp, Msg27.Hairline, RoundedCornerShape(24.dp))
                        .padding(horizontal = 2.dp)
                ) {
                    IconButton(
                        onClick = { showMemes = true },
                        modifier = Modifier.absEditable("chat.meme", "Meme button").padding(bottom = 2.dp).testTag("chat_meme_btn")
                    ) {
                        Icon(Icons.Rounded.EmojiEmotions, contentDescription = "Memes, GIFs and emoji", tint = Msg27.TextLow)
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { value ->
                            draft = value
                            onTyping(conversationId, value.isNotBlank())
                        },
                        enabled = postLock == null,
                        placeholder = { Text(if (postLock != null) postLock else if (myChatId.isBlank()) "Setting up your chat ID…" else if (isMaginDm) "Ask MAGIN-X anything" else "Message · @ai to summon", color = Sky.TextLow, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        minLines = 1,
                        maxLines = 6,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            disabledBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedTextColor = Msg27.Ink,
                            unfocusedTextColor = Msg27.Ink,
                            disabledTextColor = Msg27.TextLow,
                            cursorColor = Msg27.Accent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .onFocusChanged { if (it.isFocused) clipCheck++ }
                            .absEditable("chat.input", "Message field").testTag("chat_input_field")
                    )
                    if (!isMaginDm) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(bottom = 6.dp, end = 4.dp)
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Msg27.PaperTint)
                            .clickable {
                                // ✨ = fresh batch (never the same six twice).
                                if (lastIncoming == null) {
                                    onShowToast("Nothing to reply to yet")
                                } else {
                                    chipsDismissedFor = null
                                    chipSalt++
                                    sfx(Sfx.AI_PULSE, 0.5f)
                                }
                            }
                            .testTag("chat_ai_reply_btn")
                        ) {
                            Text("✨", fontSize = 16.sp)
                        }
                    }
                }
                val canSend = draft.isNotBlank() && myChatId.isNotBlank() && postLock == null
                val sendScale by animateFloatAsStateCompat(if (canSend) 1f else 0.94f)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .absEditable("chat.send", "Send button").padding(bottom = 2.dp)
                        .size(48.dp)
                        .scale(sendScale)
                        .clip(CircleShape)
                        .background(if (canSend) Msg27.MineBrush else Brush.linearGradient(listOf(Msg27.PaperTint, Msg27.PaperTint)))
                        .clickable(enabled = postLock == null && myChatId.isNotBlank()) {
                            if (canSend) {
                                send(draft)
                                draft = ""
                                onTyping(conversationId, false)
                            } else {
                                // Mic: speech to text into the box (empty box = mic, text = send).
                                runCatching {
                                    speechLauncher.launch(
                                        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Say your message…")
                                    )
                                }.onFailure { onShowToast("Speech input isn't available on this phone") }
                            }
                        }
                        .testTag("chat_send_btn")
                ) {
                    if (canSend) Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                    else Icon(Icons.Rounded.Mic, contentDescription = "Speak a message", tint = Msg27.Ink)
                }
            }
        }
        ChatImpactHost()

        // MAGIN-X cheer toast under the header.
        val hudDensity = LocalDensity.current
        val headerDp = with(hudDensity) { fx.headerBottomPx.coerceAtLeast(0f).toDp() }
        MaginCheerBanner(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = headerDp + 40.dp, start = 14.dp, end = 14.dp)
        )

        // 👑 Arcade / roast-battle victory: banner + chord, a cool flash for my win, a boom otherwise.
        com.example.ui.components.ArcadeVictoryBanner(conversationId) { v ->
            when {
                v.iWon -> {
                    ChatImpact.cool()
                    if (ChatFxPrefs.haptics(threadContext)) ChatImpact.haptic(ChatImpact.Haptic.TAP)
                }
                v.iPlayed -> ChatImpact.wardenBoom()
                else -> Unit
            }
        }
        LaunchedEffect(conversationId) {
            com.example.social.ArcadeHub.xpBursts.collect { b ->
                if (b.conversationId != conversationId) return@collect
                sfx(Sfx.XP_ORB, 1f)
                if (b.mine) {
                    onShowToast("+${b.amount} XP 🟢")
                    if (ChatFxPrefs.haptics(threadContext)) ChatImpact.haptic(ChatImpact.Haptic.TICK)
                }
            }
        }
    }

    if (showMemes) {
        MemePickerSheet(
            onSend = { meme ->
                showMemes = false
                com.example.data.MemeFeed.registerShare(meme)
                com.example.ai.magin.MemeCaptions.remember(meme.url, meme.title, meme.thumb)
                send(meme.url)
            },
            onDismiss = { showMemes = false }
        )
    }
    if (showArcade) {
        com.example.ui.components.ArcadeLauncherSheet(conversationId = conversationId, initialGameId = arcadeGame, onDismiss = { showArcade = false; arcadeGame = null })
    }
    if (showVault) {
        com.example.ui.components.VaultSheet(
            onDismiss = { showVault = false },
            onSendHere = { item ->
                showVault = false
                val me = ChatEngine.get(threadContext).currentUserName.ifBlank { "Me" }
                if (item.type == "meme") send(item.content)
                else onSend(conversationId, com.example.social.SocialTokens.encode("drop", item.toDrop(me)), null)
            },
            onToast = onShowToast
        )
    }
}

@Composable
private fun animateFloatAsStateCompat(target: Float) =
    androidx.compose.animation.core.animateFloatAsState(target, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "send_scale")

@Composable
private fun neonFieldColors(accent: Color): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Sky.White,
    unfocusedTextColor = Sky.White,
    focusedBorderColor = accent,
    unfocusedBorderColor = Sky.GlassBorder,
    focusedContainerColor = Sky.Glass,
    unfocusedContainerColor = Sky.Glass,
    cursorColor = accent,
    focusedLabelColor = accent,
    unfocusedLabelColor = Sky.TextLow,
    focusedPrefixColor = accent,
    unfocusedPrefixColor = Sky.TextLow,
    focusedSupportingTextColor = Sky.TextLow,
    unfocusedSupportingTextColor = Sky.TextLow
)

private sealed class ThreadRow(val key: String) {
    class DayHeader(val label: String) : ThreadRow("day_$label")
    class Bubble(val message: ChatMessage, val firstInGroup: Boolean, var lastInGroup: Boolean = true) : ThreadRow(message.id)
}

private fun buildThreadRows(messages: List<ChatMessage>): List<ThreadRow> {
    val rows = ArrayList<ThreadRow>(messages.size + 4)
    var lastDay = ""
    var previous: ChatMessage? = null
    messages.forEach { m ->
        val day = formatDay(m.timestampMillis)
        var newDay = false
        if (day != lastDay) {
            rows += ThreadRow.DayHeader(day)
            lastDay = day
            newDay = true
        }
        val prev = previous
        val first = ChatGrouping.startsGroup(prev?.senderId, prev?.timestampMillis, m.senderId, m.timestampMillis, newDay)
        rows += ThreadRow.Bubble(m, first)
        previous = m
    }
    // v-2:6: one time per group: only the last bubble of a group shows it (and gets the tail corner).
    for (i in rows.indices) {
        val b = rows[i] as? ThreadRow.Bubble ?: continue
        val next = rows.getOrNull(i + 1)
        b.lastInGroup = next !is ThreadRow.Bubble || next.firstInGroup
    }
    return rows
}

@Composable
private fun DayChip(label: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        GlassChip(label)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isRoom: Boolean,
    firstInGroup: Boolean,
    myChatId: String,
    lastInGroup: Boolean = true,
    senderOnline: Boolean,
    senderBadge: String?,
    onReply: (ChatMessage) -> Unit,
    onReact: (String) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
    refereeBadge: RefereeBadge? = null,
    vibeTag: VibeTag? = null,
    arrowNote: ArrowNote? = null,
    showMaginSender: Boolean = true,
    onBounds: (Rect) -> Unit = {},
    canUnsend: Boolean = false,
    onDelete: ((forEveryone: Boolean) -> Unit)? = null
) {
    val outgoing = message.outgoing
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Sky.Plum,
            titleContentColor = Sky.White,
            textContentColor = Sky.TextMid,
            title = { Text("Delete message?") },
            text = {
                Text(
                    if (canUnsend) "Delete for everyone removes it from every phone in this chat and from your synced history."
                    else "This removes the message from this phone only."
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (canUnsend) {
                        TextButton(onClick = { confirmDelete = false; onDelete(true) }, modifier = Modifier.testTag("delete_for_everyone_btn")) {
                            Text("Delete for everyone", color = Sky.Danger, fontWeight = FontWeight.Bold)
                        }
                    }
                    TextButton(onClick = { confirmDelete = false; onDelete(false) }, modifier = Modifier.testTag("delete_for_me_btn")) {
                        Text("Delete for me", color = Sky.Danger)
                    }
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Sky.TextMid) } }
        )
    }
    val isMagin = message.senderId == ChatEngine.MAGIN_ID && !outgoing
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val replyThresholdPx = with(density) { 64.dp.toPx() }
    var dragX by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var heartPop by remember { mutableIntStateOf(0) }
    val token = remember(message.text) { com.example.social.SocialTokens.parse(message.text) }
    val image = token != null || isImageMessage(message.text)
    val skinId by com.example.social.Skins.bubble.collectAsState()
    val bubbleContext = LocalContext.current
    val shareScope = rememberCoroutineScope()
    val showSender = (isRoom && !outgoing && firstInGroup) || (isMagin && firstInGroup && showMaginSender)
    val myReaction = message.reactions.firstOrNull { it.userId == myChatId }?.emoji

    // Spring pop-in for messages that just arrived.
    val entrance = remember(message.id) {
        Animatable(if (System.currentTimeMillis() - message.timestampMillis < 4_000L) 0.75f else 1f)
    }
    LaunchedEffect(message.id) {
        if (entrance.value < 1f) entrance.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMediumLow))
    }

    // v-2:6: 20 dp corners, small tail corner on the last bubble of a group, no borders.
    val maginPlain = isMagin && !showMaginSender && token == null
    val shape: Shape = when {
        outgoing -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = if (lastInGroup) 6.dp else 20.dp)
        else -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (lastInGroup) 6.dp else 20.dp, bottomEnd = 20.dp)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (firstInGroup) 6.dp else 0.dp)
    ) {
        // swipe-to-reply hint icon
        val progress = (abs(dragX) / replyThresholdPx).coerceIn(0f, 1f)
        if (progress > 0.05f) {
            Icon(
                Icons.AutoMirrored.Rounded.Reply,
                contentDescription = null,
                tint = Sky.Cyan.copy(alpha = progress),
                modifier = Modifier
                    .align(if (outgoing) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 10.dp)
                    .scale(0.6f + 0.6f * progress)
            )
        }
        Row(
            horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .graphicsLayer {
                    scaleX = entrance.value
                    scaleY = entrance.value
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (outgoing) 1f else 0f, 1f)
                }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        // Incoming swipes right, outgoing swipes left; rubber-band past the threshold.
                        val next = dragX + delta * (if (abs(dragX) > replyThresholdPx) 0.35f else 1f)
                        dragX = if (outgoing) next.coerceIn(-replyThresholdPx * 1.6f, 0f) else next.coerceIn(0f, replyThresholdPx * 1.6f)
                        val nowArmed = abs(dragX) >= replyThresholdPx
                        if (nowArmed && !armed) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        armed = nowArmed
                    },
                    onDragStopped = {
                        if (armed) onReply(message)
                        armed = false
                        animate(dragX, 0f, animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)) { v, _ -> dragX = v }
                    }
                )
        ) {
            if ((isRoom && !outgoing) || (isMagin && showMaginSender)) {
                if (firstInGroup) {
                    if (isMagin) MaginAvatar(size = 32.dp) else NeonAvatar(name = message.senderName, size = 32.dp, online = senderOnline)
                } else {
                    Spacer(Modifier.width(32.dp))
                }
                Spacer(Modifier.width(6.dp))
            }
            Column(horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = if (maginPlain) 640.dp else 290.dp)) {
                if (showSender) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)) {
                        Text(message.senderName, color = if (isMagin) Sky.Cyan else neonColorFor(message.senderName), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        if (isMagin) {
                            Spacer(Modifier.width(5.dp))
                            MaginAiBadge()
                        } else if (senderBadge != null) {
                            Spacer(Modifier.width(5.dp))
                            RoleBadge(senderBadge)
                        }
                        if (vibeTag != null) {
                            Spacer(Modifier.width(4.dp))
                            VibeTagText(vibeTag)
                        }
                    }
                }
                Box {
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                            .absEditable(if (isMagin) "chat.bubble.magin" else if (outgoing) "chat.bubble.out" else "chat.bubble.in", if (isMagin) "MAGIN bubbles" else if (outgoing) "My bubbles" else "Their bubbles")
                            .then(if (isMagin && token == null && !maginPlain) Modifier.maginGlow(shape) else Modifier)
                            // Theirs: frosted white with a soft shadow (opaque, so the shadow never shows through).
                            .then(if (!outgoing && !isMagin && token == null && !image) Modifier.shadow(1.5.dp, shape, clip = false, ambientColor = Color(0x220F172A), spotColor = Color(0x220F172A)) else Modifier)
                            .clip(shape)
                            .then(
                                when {
                                    token != null -> Modifier
                                    maginPlain -> Modifier
                                    isMagin -> maginBubbleBackground(shape)
                                    else -> bubbleBackground(outgoing, message.id, shape, skinId)
                                }
                            )
                            .combinedClickable(
                                onClick = {},
                                onDoubleClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (myReaction != "❤️") onReact("❤️")
                                    heartPop++
                                },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showPicker = true
                                }
                            )
                            .padding(if (image) 4.dp else 0.dp)
                            .testTag(if (outgoing) "chat_bubble_outgoing" else "chat_bubble_incoming")
                    ) {
                        Column(modifier = Modifier.padding(start = if (image) 0.dp else 12.dp, end = if (image) 0.dp else 10.dp, top = if (image) 0.dp else 7.dp, bottom = 6.dp)) {
                            if (message.replyToId != null) {
                                ReplyQuote(name = message.replyToName ?: "message", text = message.replyToText.orEmpty(), outgoing = outgoing)
                                Spacer(Modifier.height(5.dp))
                            }
                            val textColor = bubbleTextColor(outgoing)
                            if (token != null) {
                                com.example.ui.components.SocialTokenCard(
                                    conversationId = message.conversationId,
                                    token = token,
                                    outgoing = outgoing,
                                    timestampMillis = message.timestampMillis,
                                    onToast = onCopy
                                )
                            } else if (image) {
                                ChatImage(url = message.text.trim())
                            } else {
                                Text(text = remember(message.text) { com.example.ui.chat.ChatMarkdown.render(message.text) }, color = textColor, fontSize = 15.sp, lineHeight = 20.sp)
                            }
                            if (lastInGroup) Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.align(Alignment.End).padding(end = if (image) 6.dp else 0.dp, top = 2.dp)
                            ) {
                                Text(formatTime(message.timestampMillis), fontSize = 10.sp, color = textColor.copy(alpha = 0.6f))
                                if (outgoing) {
                                    Spacer(Modifier.width(3.dp))
                                    StatusTick(message.status, onBubble = true)
                                }
                            }
                        }
                    }
                    // Double-tap heart pop
                    HeartPop(trigger = heartPop, modifier = Modifier.align(Alignment.Center))
                    // MAGIN-X referee stamp ("🔥 THAT'S HOT", "😎 CERTIFIED COOL"…)
                    // (No text stamps on bubbles any more — the 3D mobs raise their own signs.)

                    if (showPicker) {
                        Popup(
                            alignment = if (outgoing) Alignment.TopEnd else Alignment.TopStart,
                            offset = IntOffset(0, with(density) { (-58).dp.roundToPx() }),
                            onDismissRequest = { showPicker = false },
                            properties = PopupProperties(focusable = true)
                        ) {
                            ReactionPicker(
                                onDelete = if (onDelete == null) null else ({
                                    showPicker = false
                                    confirmDelete = true
                                }),
                                selected = myReaction,
                                onPick = { emoji ->
                                    showPicker = false
                                    onReact(emoji)
                                },
                                onReply = {
                                    showPicker = false
                                    onReply(message)
                                },
                                onCopy = {
                                    showPicker = false
                                    clipboard.setText(AnnotatedString(message.text))
                                    onCopy(if (image) "Image link copied" else "Message copied")
                                },
                                onVault = if (token != null) null else ({
                                    showPicker = false
                                    val body = message.text.trim()
                                    val type = when {
                                        isImageMessage(body) -> "meme"
                                        isMagin -> "roast"
                                        else -> com.example.social.VaultItem.guessType(body)
                                    }
                                    val saved = com.example.social.VaultStore.save(bubbleContext, type, if (type == "roast") "MAGIN-X" else message.senderName, body, message.senderName)
                                    onCopy(if (saved) "Saved to your Vault 🗄️" else "Already in your Vault")
                                }),
                                onShareCard = if (token == null && isImageMessage(message.text)) null else ({
                                    showPicker = false
                                    val tokenData = token?.data
                                    val spec = when {
                                        token?.kind == "battle" -> com.example.social.ShareCard.Spec(
                                            "⚔️ ROAST BATTLE",
                                            "${tokenData?.optString("an").orEmpty()} vs ${tokenData?.optString("bn").orEmpty()}",
                                            tokenData?.optString("r").orEmpty().ifBlank { "Judged by MAGIN-X" }
                                        )
                                        token?.kind == "share" -> com.example.social.ShareCard.Spec(
                                            tokenData?.optString("kicker").orEmpty().ifBlank { "🔥 ABSOLUTION" },
                                            tokenData?.optString("title").orEmpty(),
                                            tokenData?.optString("body").orEmpty()
                                        )
                                        token != null -> com.example.social.ShareCard.Spec("✨ ABSOLUTION", message.senderName, com.example.social.SocialTokens.preview(message.text) ?: "")
                                        isMagin -> com.example.social.ShareCard.Spec("🔥 MAGIN-X ROAST", "MAGIN-X has spoken", message.text.trim().take(600))
                                        else -> com.example.social.ShareCard.Spec("💬 ${message.senderName.uppercase().take(24)}", message.senderName, message.text.trim().take(600), 0xFF22E5FF.toInt())
                                    }
                                    shareScope.launch {
                                        val ok = com.example.social.ShareCard.share(bubbleContext, spec)
                                        if (!ok) onCopy("Couldn't build the share card")
                                    }
                                })
                            )
                        }
                    }
                }
                if (message.reactions.isNotEmpty()) {
                    ReactionChips(
                        message = message,
                        myChatId = myChatId,
                        onToggle = onReact,
                        modifier = Modifier.offset(y = (-4).dp).padding(horizontal = 6.dp)
                    )
                }
                if (arrowNote != null) {
                    ArrowNoteCard(note = arrowNote, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

private fun bubbleTextColor(outgoing: Boolean): Color = when {
    outgoing -> Sky.OnAccent
    else -> Sky.White
}

/** Bubble fill: the unlocked bubble skin for my own bubbles, otherwise the neon gradient / white. */
private fun bubbleBackground(outgoing: Boolean, seed: String, shape: Shape, skinId: String = "nexus"): Modifier = when {
    // Unlocked bubble skin (Settings → Skins) wins over the theme for my own bubbles.
    outgoing && skinId != "nexus" -> com.example.social.Skins.bubbleSkin(skinId).let { sk ->
        Modifier
            .background(Brush.verticalGradient(listOf(sk.top, sk.bottom)))
            .border(BorderStroke(1.5.dp, sk.border.copy(alpha = 0.85f)), shape)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(sk.border.copy(alpha = 0.18f), Color.Transparent)), size = Size(size.width, size.height * 0.45f))
                if (skinId == "obsidian" || skinId == "netherite") drawBlockTexture(seed, sk.border.copy(alpha = 0.14f))
            }
    }
    outgoing -> Modifier.background(Msg27.MineBrush)
    else -> Modifier.background(Color.White)
}

/** Deterministic pixel flecks for the obsidian / netherite bubble skins. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBlockTexture(seed: String, color: Color) {
    val px = 4.dp.toPx()
    var h = seed.hashCode()
    val cols = (size.width / px).toInt().coerceAtLeast(1)
    val rowsN = (size.height / px).toInt().coerceAtLeast(1)
    val count = (cols * rowsN / 9).coerceIn(4, 60)
    repeat(count) {
        h = h * 1103515245 + 12345
        val x = ((h ushr 8) and 0xFFFF) % cols
        h = h * 1103515245 + 12345
        val y = ((h ushr 8) and 0xFFFF) % rowsN
        drawRect(color, topLeft = Offset(x * px, y * px), size = Size(px, px))
    }
}

@Composable
private fun ReplyQuote(name: String, text: String, outgoing: Boolean) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (outgoing) Color.Black.copy(alpha = 0.16f) else Sky.Cyan.copy(alpha = 0.10f))
            .padding(end = 8.dp)
            .heightIn(min = 34.dp)
    ) {
        Box(Modifier.width(3.dp).height(38.dp).background(Sky.Cyan))
        Column(modifier = Modifier.padding(start = 7.dp, top = 3.dp, bottom = 3.dp)) {
            Text(name, color = Sky.Cyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(previewText(text), color = if (outgoing) Sky.OnAccent.copy(alpha = 0.85f) else Sky.TextMid, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChatImage(url: String) {
    val context = LocalContext.current
    val loader = remember(context) { ChatImages.loader(context) }
    // Strict sanitizer: &amp; decoded, .gifv → .gif, no Referer, mp4 → inline muted looping video.
    val src = remember(url) { com.example.ui.chat.MediaSanitizer.clean(url) }
    val video = remember(src) { com.example.ui.chat.MediaSanitizer.isVideo(src) }
    var retry by remember(url) { mutableIntStateOf(0) }
    var loaded by remember(url, retry) { mutableStateOf(false) }
    var failed by remember(url, retry) { mutableStateOf(false) }
    if (failed) {
        // Never a dark box: a "tap to retry" card takes its place (v-2:2 meme fix).
        Text(
            "🖼️ Couldn't load this picture · tap to retry",
            color = Sky.Cyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { retry++ }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("chat_media_fallback")
        )
        return
    }
    Box(
        modifier = Modifier
            .widthIn(max = 260.dp)
            .heightIn(min = if (loaded) 0.dp else 160.dp)
            .clip(RoundedCornerShape(12.dp))
    ) {
        // v-2:2: videos never auto-play: a ▶ card first, the clip starts only after a tap.
        var tappedPlay by remember(src) { mutableStateOf(false) }
        if (video && !tappedPlay) {
            LaunchedEffect(src) { loaded = true }
            Box(
                Modifier.width(240.dp).height(160.dp)
                    .background(Color(0xFF101018))
                    .clickable { loaded = false; tappedPlay = true }
                    .testTag("chat_video_tap_to_play"),
                contentAlignment = Alignment.Center
            ) { Text("▶  Tap to play", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        } else if (video) {
            com.example.ui.chat.InlineLoopVideo(
                url = src,
                onError = { failed = true },
                onReady = { loaded = true },
                modifier = Modifier.heightIn(max = 340.dp)
            )
        } else {
            AsyncImage(
                model = remember(src, retry) {
                    ImageRequest.Builder(context).data(src).crossfade(120).apply {
                        if (retry > 0) memoryCachePolicy(coil.request.CachePolicy.WRITE_ONLY)
                        com.example.ui.chat.MediaSanitizer.HEADERS.forEach { (k, v) -> setHeader(k, v) }
                    }.build()
                },
                imageLoader = loader,
                contentDescription = "Meme",
                contentScale = ContentScale.FillWidth,
                onSuccess = { loaded = true },
                onError = { failed = true },
                modifier = Modifier.width(240.dp).heightIn(max = 340.dp)
            )
        }
        if (!loaded) ShimmerBlock(Modifier.width(240.dp).height(160.dp))
    }
}

@Composable
private fun HeartPop(trigger: Int, modifier: Modifier = Modifier) {
    if (trigger == 0) return
    val scale = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        scale.snapTo(0.2f)
        alpha.snapTo(1f)
        launch { scale.animateTo(1.25f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow)) }
        delay(450)
        alpha.animateTo(0f, tween(350, easing = FastOutSlowInEasing))
    }
    Text(
        "❤️",
        fontSize = 44.sp,
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            this.alpha = alpha.value
        }
    )
}

@Composable
private fun ReactionPicker(selected: String?, onPick: (String) -> Unit, onReply: () -> Unit, onCopy: () -> Unit, onVault: (() -> Unit)? = null, onShareCard: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val appear = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer {
                scaleX = appear.value
                scaleY = appear.value
                alpha = appear.value.coerceIn(0f, 1f)
            }
            .clip(RoundedCornerShape(50))
            .background(Sky.Plum)
            .border(BorderStroke(1.dp, Brush.horizontalGradient(listOf(Sky.Pink, Sky.Cyan))), RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("chat_reaction_picker")
    ) {
        REACTION_EMOJIS.forEach { emoji ->
            Text(
                emoji,
                fontSize = 24.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (emoji == selected) Sky.Pink.copy(alpha = 0.3f) else Color.Transparent)
                    .clickable { onPick(emoji) }
                    .padding(5.dp)
                    .testTag("reaction_$emoji")
            )
        }
        Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(Sky.GlassBorder))
        IconButton(onClick = onReply, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = "Reply", tint = Sky.Cyan, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = Sky.TextMid, modifier = Modifier.size(18.dp))
        }
        if (onVault != null) {
            Text(
                "🗄️",
                fontSize = 18.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onVault).padding(6.dp).testTag("reaction_save_vault")
            )
        }
        if (onShareCard != null) {
            Text(
                "📸",
                fontSize = 18.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onShareCard).padding(6.dp).testTag("reaction_share_card")
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp).testTag("reaction_delete")) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete message", tint = Sky.Danger, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ReactionChips(message: ChatMessage, myChatId: String, onToggle: (String) -> Unit, modifier: Modifier = Modifier) {
    val groups = remember(message.reactions) { message.reactions.groupBy { it.emoji }.entries.sortedByDescending { it.value.size } }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = modifier) {
        groups.forEach { (emoji, list) ->
            val mine = list.any { it.userId == myChatId }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (mine) Sky.Pink.copy(alpha = 0.28f) else Sky.Plum)
                    .border(BorderStroke(1.dp, if (mine) Sky.Pink else Sky.GlassBorder), RoundedCornerShape(50))
                    .clickable { onToggle(emoji) }
                    .padding(horizontal = 7.dp, vertical = 2.dp)
                    .testTag("reaction_chip_$emoji")
            ) {
                Text(emoji, fontSize = 13.sp)
                if (list.size > 1) {
                    Spacer(Modifier.width(3.dp))
                    Text(list.size.toString(), color = Sky.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StatusTick(status: MessageStatus, onBubble: Boolean) {
    val (icon, label) = when (status) {
        MessageStatus.SENDING -> Icons.Rounded.Schedule to "Sending"
        MessageStatus.SENT -> Icons.Rounded.Done to "Sent"
        MessageStatus.DELIVERED -> Icons.Rounded.DoneAll to "Delivered"
    }
    val tint = when {
        status == MessageStatus.DELIVERED -> Sky.Cyan
        onBubble -> Sky.OnAccent.copy(alpha = 0.75f)
        else -> Sky.TextLow
    }
    Icon(
        imageVector = icon,
        contentDescription = label,
        tint = tint,
        modifier = Modifier.size(15.dp).testTag("status_${status.wire}")
    )
}

@Composable
private fun TypingBubble(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp).testTag("chat_typing_indicator")) {
        NeonAvatar(name = name, size = 28.dp, online = true)
        Spacer(Modifier.width(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Sky.GlassStrong)
                .border(BorderStroke(1.dp, Sky.Cyan.copy(alpha = 0.35f)), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            TypingDots(color = Sky.Cyan)
        }
        Spacer(Modifier.width(8.dp))
        Text("$name is typing…", color = Sky.TextLow, fontSize = 12.sp)
    }
}

// ============================================================================ shared bits

@Composable
private fun NeonConnectionPill(state: MqttConnectionState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val (label, color) = when (state) {
        MqttConnectionState.CONNECTED -> "LIVE" to Sky.XpGreen
        MqttConnectionState.CONNECTING -> "LINKING" to Color(0xFFFFC233)
        MqttConnectionState.OFFLINE -> "OFFLINE" to Sky.Danger
    }
    val pulse = rememberInfiniteTransition(label = "conn_pulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(if (state == MqttConnectionState.CONNECTING) 450 else 1100), RepeatMode.Reverse),
        label = "conn_dot_alpha"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, color.copy(alpha = 0.55f)), RoundedCornerShape(50))
            .clickable(enabled = state == MqttConnectionState.OFFLINE, onClick = onRetry)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("chat_connection_pill")
    ) {
        Box(Modifier.size(7.dp).alpha(dotAlpha).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = color)
    }
}

@Composable
private fun ConnectionDot(state: MqttConnectionState, onRetry: () -> Unit) {
    val color = when (state) {
        MqttConnectionState.CONNECTED -> Sky.XpGreen
        MqttConnectionState.CONNECTING -> Color(0xFFFFC233)
        MqttConnectionState.OFFLINE -> Sky.Danger
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(enabled = state == MqttConnectionState.OFFLINE, onClick = onRetry)
            .testTag("chat_connection_pill")
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewChatSheet(
    myChatId: String,
    directory: List<DirectoryUser>,
    presence: Map<String, PeerPresence>,
    onDismiss: () -> Unit,
    onStartDm: (String) -> Unit,
    onJoinRoom: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var roomMode by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    val normalized = ChatProtocol.normalizeId(input)
    val isSelf = !roomMode && normalized.isNotBlank() && normalized == ChatProtocol.normalizeId(myChatId)
    val valid = normalized.length >= 2 && !isSelf
    val now = System.currentTimeMillis()
    val people = remember(directory, input, myChatId) {
        val q = input.trim().lowercase(Locale.ROOT)
        directory.filter { it.id != myChatId && (q.isBlank() || it.name.lowercase(Locale.ROOT).contains(q) || it.id.contains(q)) }
            .sortedByDescending { it.lastSeenMillis }
            .take(40)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Sky.PlumDeep,
        contentColor = Sky.White,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 44.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Sky.Pink, Sky.Cyan)))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding()
                .testTag("new_chat_sheet")
        ) {
            Text("NEW CHAT", color = Sky.White, fontWeight = FontWeight.Black, fontSize = 20.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(12.dp))
            NeonSegmentedTabs(
                roomsSelected = roomMode,
                dmBadge = 0,
                roomBadge = 0,
                onSelect = { roomMode = it }
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(40) },
                singleLine = true,
                label = { Text(if (roomMode) "Room name (e.g. general)" else "Search people or paste an abs_… ID") },
                prefix = { Text(if (roomMode) "#" else "@") },
                leadingIcon = { Icon(if (roomMode) Icons.Rounded.Groups else Icons.Rounded.Search, contentDescription = null, tint = Sky.Cyan) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (valid) if (roomMode) onJoinRoom(normalized) else onStartDm(normalized) }),
                isError = isSelf,
                supportingText = {
                    Text(
                        when {
                            isSelf -> "That's your own ID."
                            roomMode -> "Anyone with the same room name joins the same room."
                            else -> "Tip: tap “Reveal ID” on someone in Discover Users to copy theirs."
                        }
                    )
                },
                shape = RoundedCornerShape(15.dp),
                colors = neonFieldColors(Sky.Pink),
                modifier = Modifier.fillMaxWidth().testTag("new_chat_input")
            )
            Spacer(Modifier.height(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        if (valid) Brush.horizontalGradient(listOf(Sky.Pink, Sky.Violet))
                        else Brush.horizontalGradient(listOf(Sky.GlassStrong, Sky.Glass))
                    )
                    .clickable(enabled = valid) { if (roomMode) onJoinRoom(normalized) else onStartDm(normalized) }
                    .testTag("new_chat_start_btn")
            ) {
                Text(
                    if (roomMode) "Join #${normalized.ifBlank { "room" }}" else "Message @${normalized.ifBlank { "…" }}",
                    color = if (valid) Sky.OnAccent else Sky.TextLow,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            if (!roomMode && people.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("PEOPLE ON CHAT", color = Sky.TextLow, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(people, key = { it.id }) { user ->
                        val online = presence[user.id]?.online == true || now - user.lastSeenMillis < ChatProtocol.LIVE_WINDOW_MS
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(15.dp))
                                .skyGlass(RoundedCornerShape(15.dp))
                                .clickable { onStartDm(user.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("new_chat_person_${user.id}")
                        ) {
                            NeonAvatar(name = user.name, size = 40.dp, online = online)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(user.name, color = Sky.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    user.badge?.let {
                                        Spacer(Modifier.width(6.dp))
                                        RoleBadge(it)
                                    }
                                }
                                Text(user.id, color = Sky.TextLow, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                            Text(if (online) "online" else formatListTime(user.lastSeenMillis), color = if (online) Sky.XpGreen else Sky.TextLow, fontSize = 11.sp)
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun CreateRoomDialog(existing: Set<String>, onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("") }
    val id = ChatProtocol.normalizeId(name)
    val exists = id in existing
    val valid = id.length >= 2
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sky.Plum,
        titleContentColor = Sky.White,
        textContentColor = Sky.TextMid,
        icon = { Icon(Icons.Rounded.Groups, contentDescription = null, tint = Sky.Pink) },
        title = { Text("Create a Public Room", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    singleLine = true,
                    label = { Text("Room name") },
                    prefix = { Text("#") },
                    supportingText = { Text(if (exists) "#$id already exists — you'll join it." else "Everyone can find and join it in Public Rooms.") },
                    colors = neonFieldColors(Sky.Pink),
                    shape = RoundedCornerShape(15.dp),
                    modifier = Modifier.fillMaxWidth().testTag("create_room_name")
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it.take(120) },
                    label = { Text("Topic (optional)") },
                    maxLines = 3,
                    colors = neonFieldColors(Sky.Cyan),
                    shape = RoundedCornerShape(15.dp),
                    modifier = Modifier.fillMaxWidth().testTag("create_room_topic")
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onCreate(id, topic) }, modifier = Modifier.testTag("create_room_confirm")) {
                Text(if (exists) "Join" else "Create", color = if (valid) Sky.Pink else Sky.TextLow, fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Sky.TextMid) } }
    )
}

@Composable
private fun BadgePickerDialog(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sky.Plum,
        titleContentColor = Sky.White,
        textContentColor = Sky.TextMid,
        title = { Text("Your role badge", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Shown next to your name in chats and rooms.", fontSize = 13.sp)
                ChatProtocol.BADGES.chunked(3).forEach { rowBadges ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowBadges.forEach { badge ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (badge == current) Sky.Pink.copy(alpha = 0.22f) else Color.Transparent)
                                    .border(BorderStroke(1.dp, if (badge == current) Sky.Pink else Sky.GlassBorder), RoundedCornerShape(8.dp))
                                    .clickable { onPick(badge) }
                                    .padding(8.dp)
                                    .testTag("badge_option_$badge")
                            ) { RoleBadge(badge) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("No badge", color = Sky.TextMid) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close", color = Sky.Pink, fontWeight = FontWeight.Bold) } }
    )
}

// ============================================================================ formatting

private fun formatTime(millis: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))

private fun formatDay(millis: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "Today"
        sameYear && dayDiff == 1 -> "Yesterday"
        sameYear -> SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))
    }
}

private fun formatListTime(millis: Long): String {
    if (millis <= 0L) return ""
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> formatTime(millis)
        sameYear && dayDiff == 1 -> "Yesterday"
        sameYear && dayDiff in 2..6 -> SimpleDateFormat("EEE", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(millis))
    }
}


// ============================================================================ MAGIN-X helpers

/** Glowing neon-cyan aura behind a MAGIN-X bubble. */
private fun Modifier.maginGlow(shape: Shape): Modifier = this.drawBehind {
    drawRoundRect(
        Brush.radialGradient(listOf(Sky.Cyan.copy(alpha = 0.10f), Color.Transparent), center = center, radius = size.maxDimension * 0.75f),
        topLeft = Offset(-10f, -10f),
        size = Size(size.width + 20f, size.height + 20f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(40f)
    )
}

private fun maginBubbleBackground(shape: Shape): Modifier = Modifier
    // v-2:6: MAGIN-X in group chats = a slim lavender glass card (no neon outline).
    .background(Brush.linearGradient(listOf(Color(0xFFF6F3FF), Color(0xFFFFF5FA))))
    .border(1.dp, Msg27.Hairline, shape)

/** Pinned MAGIN-X DM at the top of Direct Messages. */
@Composable
private fun MaginPinnedRow(conversation: Conversation?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "magin_row")
    val glow by tr.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "magin_row_glow")
    val unread = (conversation?.unread ?: 0) > 0
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.absEditable("chats.magin", "MAGIN pinned row")
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFF4F0FF), Color(0xFFFFF0F7).copy(alpha = 0.9f + 0.1f * glow))))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        MaginAvatar(size = 50.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MAGIN-X", color = Msg27.Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.width(6.dp))
                MaginAiBadge()
                Spacer(Modifier.width(6.dp))
                Text("📌", fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                if (conversation != null && conversation.lastTimestampMillis > 0L) {
                    Text(formatListTime(conversation.lastTimestampMillis), fontSize = 11.sp, color = Sky.TextLow)
                }
            }
            Spacer(Modifier.height(3.dp))
            val preview = conversation?.lastText?.takeIf { it.isNotBlank() }?.let { previewText(it) }
                ?: "Supreme AI core · roasts, answers, memes. Tap to talk."
            Text(
                text = if (conversation?.lastOutgoing == true) "You: $preview" else preview,
                color = if (unread) Sky.White else Sky.TextMid,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
