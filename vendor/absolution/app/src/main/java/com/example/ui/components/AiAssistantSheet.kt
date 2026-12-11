package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.magin.MaginThread
import com.example.engine.studio.absEditable
import com.example.model.AssistantMessage
import com.example.model.SearchEngineOption
import com.example.ui.AssistantUiState
import com.example.ui.maginx.MAGINX_LENS_PROMPT
import com.example.ui.maginx.MaginXAnswerActions
import com.example.ui.maginx.MaginXBackdrop
import com.example.ui.maginx.MaginXComposer
import com.example.ui.maginx.MaginXDrawer
import com.example.ui.maginx.MaginXGreeting
import com.example.ui.maginx.MaginXInk
import com.example.ui.maginx.MaginXMarkdown
import com.example.ui.maginx.MaginXOrb
import com.example.ui.maginx.MaginXSuggestionChips
import com.example.ui.maginx.MaginXUserBubble
import com.example.ui.maginx.maginXGreeting
import com.example.ui.maginx.maginXSuggestions
import com.example.util.WebSearchUtils

/**
 * v-2:5 MAGIN-X: Google-AI-style chat with threads.
 *
 * Host for the pieces in `ui/maginx/` (MaginXScreen = greeting/answers/actions, MaginXComposer, MaginXDrawer).
 * Thread storage lives in the engine (`ai/magin/MaginThreads.kt` + `MaginThreadSession.kt`); this file only
 * draws. Rendered directly in the main Activity window so imePadding() keeps the composer above the keyboard.
 *
 * Kept from the old panel: image/video vision, auto-saved memory + Undo, Save idea, Images / Fact check,
 * MAGIN exclusive images, action chips, Memory Core 🧠, Core settings ⚙, dragon host, sounds, model label.
 */
@Composable
fun AiAssistantSheet(
    messages: List<AssistantMessage>,
    assistantState: AssistantUiState,
    searchEngine: SearchEngineOption,
    activeModelLabel: String = "Auto Model • Vault recall",
    onAsk: (question: String, attachedImageUri: String?) -> Unit,
    onResetChat: () -> Unit,
    onClearError: () -> Unit,
    onSaveImageToMemory: (imageUrl: String, query: String) -> Unit = { _, _ -> },
    onUndoAutoSavedMemory: (memoryId: String, messageId: String) -> Unit = { _, _ -> },
    onSaveIdeaAsMemory: (String) -> Unit = {},
    onDismiss: () -> Unit,
    // ---- v-2:5 threads
    threads: List<MaginThread> = emptyList(),
    currentThreadId: String? = null,
    pendingDeletedThread: MaginThread? = null,
    onOpenThread: (String) -> Boolean = { false },
    onRenameThread: (String, String) -> Unit = { _, _ -> },
    onTogglePinThread: (String) -> Unit = {},
    onDeleteThread: (String) -> Boolean = { false },
    onUndoDeleteThread: () -> Unit = {},
    threadTranscript: suspend (String) -> String = { "" },
    searchThreads: suspend (String) -> List<MaginThread> = { emptyList() },
    onFeedback: (messageId: String, value: Int) -> Unit = { _, _ -> },
    onRegenerate: () -> Unit = {},
    userName: String? = null
) {
    var drawerOpen by remember { mutableStateOf(false) }
    BackHandler(onBack = { if (drawerOpen) drawerOpen = false else onDismiss() })
    SystemBarIconsEffect(darkIcons = false)

    NeonAnimeTheme {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(99f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .testTag("ai_assistant_fullscreen")
        ) {
            InkRevealBox(key = "ai_panel", origin = androidx.compose.ui.geometry.Offset(0.5f, 0.15f), modifier = Modifier.fillMaxSize()) {
                MaginXBackdrop {
                    Box(contentAlignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize()) {
                        AiAssistantContent(
                            messages = messages,
                            assistantState = assistantState,
                            searchEngine = searchEngine,
                            activeModelLabel = activeModelLabel,
                            onAsk = onAsk,
                            onResetChat = onResetChat,
                            onClearError = onClearError,
                            onSaveImageToMemory = onSaveImageToMemory,
                            onUndoAutoSavedMemory = onUndoAutoSavedMemory,
                            onSaveIdeaAsMemory = onSaveIdeaAsMemory,
                            onDismiss = onDismiss,
                            onOpenDrawer = { drawerOpen = true },
                            threadTitle = threads.firstOrNull { it.id == currentThreadId }?.title,
                            recentThreads = threads.filter { !it.archived && it.id != currentThreadId }
                                .sortedByDescending { it.updatedAt }.take(2).map { it.id to it.title },
                            onOpenThread = { onOpenThread(it) },
                            onFeedback = onFeedback,
                            onRegenerate = onRegenerate,
                            userName = userName,
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxSize()
                        )
                    }
                }
            }

            val busy = assistantState is AssistantUiState.Loading || assistantState is AssistantUiState.Streaming
            MaginXDrawer(
                visible = drawerOpen,
                threads = threads,
                currentId = currentThreadId,
                busy = busy,
                onClose = { drawerOpen = false },
                onNewChat = { onResetChat(); drawerOpen = false },
                onOpen = { id -> if (onOpenThread(id)) drawerOpen = false },
                onRename = onRenameThread,
                onTogglePin = onTogglePinThread,
                onDelete = onDeleteThread,
                transcript = threadTranscript,
                search = searchThreads
            )

            // Undo pill for a deleted thread (drawer or main screen).
            AnimatedVisibility(
                visible = pendingDeletedThread != null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 132.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xF2303236))
                        .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(50))
                        .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Text(
                        "Deleted \"${pendingDeletedThread?.title.orEmpty().take(28)}\"",
                        color = MaginXInk.Text,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Undo",
                        color = MaginXInk.Blue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onUndoDeleteThread)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("maginx_undo_delete")
                    )
                }
            }
        }
    }
}

@Composable
fun AiAssistantContent(
    messages: List<AssistantMessage>,
    assistantState: AssistantUiState,
    searchEngine: SearchEngineOption,
    activeModelLabel: String = "Auto Model • Vault recall",
    onAsk: (question: String, attachedImageUri: String?) -> Unit,
    onResetChat: () -> Unit,
    onClearError: () -> Unit,
    onSaveImageToMemory: (imageUrl: String, query: String) -> Unit = { _, _ -> },
    onUndoAutoSavedMemory: (memoryId: String, messageId: String) -> Unit = { _, _ -> },
    onSaveIdeaAsMemory: (String) -> Unit = {},
    onDismiss: (() -> Unit)?,
    onOpenDrawer: () -> Unit = {},
    threadTitle: String? = null,
    recentThreads: List<Pair<String, String>> = emptyList(),
    onOpenThread: (String) -> Unit = {},
    onFeedback: (messageId: String, value: Int) -> Unit = { _, _ -> },
    onRegenerate: () -> Unit = {},
    userName: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var promptInput by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<String?>(null) }
    var activeGoogleImageQuery by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val isBusy = assistantState is AssistantUiState.Loading || assistantState is AssistantUiState.Streaming

    val showEmpty = messages.isEmpty() && assistantState is AssistantUiState.Idle
    var showMemoryCore by remember { mutableStateOf(false) }
    var showCoreSettings by remember { mutableStateOf(false) }
    var openedMaginImage by remember { mutableStateOf<String?>(null) }
    val lastCore by com.example.ai.magin.MaginX.lastCore.collectAsState()
    val isOnline by com.example.ai.magin.MaginConnectivity.online.collectAsState()
    val greeting = remember(userName) { maginXGreeting(userName) }
    MaginAutoPreload()

    // MAGIN-X THINKING pulse sound + typing ticks while the reply streams in.
    LaunchedEffect(assistantState is AssistantUiState.Loading) {
        if (assistantState is AssistantUiState.Loading) maginSfx(context, com.example.ui.chat.Sfx.AI_PULSE, 0.7f)
    }
    var lastTickLen by remember { mutableStateOf(0) }
    var lastTickAt by remember { mutableStateOf(0L) }
    LaunchedEffect(assistantState) {
        val st = assistantState
        if (st is AssistantUiState.Streaming) {
            val now = System.currentTimeMillis()
            if (st.text.length - lastTickLen >= 12 && now - lastTickAt > 90L) {
                lastTickLen = st.text.length
                lastTickAt = now
                maginSfx(context, com.example.ui.chat.Sfx.TYPE_TICK, 0.35f)
            }
        } else {
            if (lastTickLen > 0 && st is AssistantUiState.Idle) maginSfx(context, com.example.ui.chat.Sfx.XP_ORB, 0.5f)
            lastTickLen = 0
        }
    }
    LaunchedEffect(messages.size, assistantState) {
        val total = messages.size + if (assistantState !is AssistantUiState.Idle) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    val sendAction = {
        if ((promptInput.isNotBlank() || !attachedImageUri.isNullOrBlank()) && !isBusy) {
            val q = promptInput
            val img = attachedImageUri
            promptInput = ""
            attachedImageUri = null
            onAsk(q, img)
        }
    }
    val lastAnswerId = messages.lastOrNull { !it.isUser }?.id
    val lastUserIsPhoto = messages.lastOrNull { it.isUser }?.text?.startsWith("[Photo attached]") == true

    Box(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ------------------------------------------------------------ Top bar: ≡✦ · orb · 🧠 ⚙ ⌄
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .absEditable("maginx.topbar", "MAGIN-X top bar")
            ) {
                TopIcon(onClick = onOpenDrawer, tag = "maginx_threads_btn") {
                    Box {
                        Icon(Icons.Rounded.Menu, contentDescription = "Chats", tint = MaginXInk.Text)
                        Text("✦", color = MaginXInk.Blue, fontSize = 9.sp, modifier = Modifier.align(Alignment.TopEnd))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MaginXOrb(size = 22.dp, busy = isBusy)
                        Text(
                            threadTitle ?: "MAGIN-X",
                            color = MaginXInk.Text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (isBusy) "thinking…" else (lastCore?.tag ?: if (isOnline) "⚡ online" else "📴 local") + " · " +
                            activeModelLabel.substringAfter(" • ", activeModelLabel),
                        color = MaginXInk.TextLow,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TopIcon(onClick = { showMemoryCore = true }, tag = "magin_memory_core_btn") { Text("🧠", fontSize = 17.sp) }
                TopIcon(onClick = { showCoreSettings = true }, tag = "magin_core_settings_btn") { Text("⚙️", fontSize = 15.sp) }
                if (onDismiss != null) {
                    TopIcon(onClick = onDismiss, tag = "assistant_back_btn") {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimise MAGIN-X", tint = MaginXInk.Text)
                    }
                }
            }
            MaginCoreLoadingBar()

            // ------------------------------------------------------------ Empty screen or conversation
            Box(Modifier.weight(1f).fillMaxWidth()) {
                GreetingLayer(visible = showEmpty, greeting = greeting, modifier = Modifier.align(Alignment.Center))
                if (!showEmpty) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            InkRiseIn(key = msg.id) {
                                if (msg.isUser) {
                                    MaginXUserBubble(msg.text)
                                } else {
                                    MaginXAnswer(
                                        msg = msg,
                                        isLast = msg.id == lastAnswerId,
                                        busy = isBusy,
                                        canRegenerate = msg.id == lastAnswerId && !isBusy && !lastUserIsPhoto,
                                        onGoogleImages = { q -> activeGoogleImageQuery = q },
                                        onFactCheck = { q -> WebSearchUtils.openFactCheck(context, q, searchEngine) },
                                        onSaveImage = { imgUrl -> onSaveImageToMemory(imgUrl, msg.suggestedQuery ?: "AI Assistant Image") },
                                        onUndoAutoSaved = { msg.autoSavedMemoryId?.let { memId -> onUndoAutoSavedMemory(memId, msg.id) } },
                                        onSaveIdea = { onSaveIdeaAsMemory(msg.text) },
                                        onOpenImage = { openedMaginImage = it },
                                        onFeedback = { v -> onFeedback(msg.id, v) },
                                        onRegenerate = onRegenerate
                                    )
                                }
                            }
                        }

                        when (assistantState) {
                            is AssistantUiState.Loading -> item(key = "loading") {
                                InkRiseIn(key = "loading") {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        MaginXOrb(size = 28.dp, busy = true)
                                        com.example.ui.chat.MaginThinkingPulse()
                                    }
                                }
                            }
                            is AssistantUiState.Streaming -> item(key = "streaming") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MaginXOrb(size = 22.dp, busy = true)
                                    MaginXMarkdown(assistantState.text)
                                }
                            }
                            is AssistantUiState.Error -> item(key = "error") {
                                InkRiseIn(key = assistantState.message) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(MaginXInk.Danger.copy(alpha = 0.12f))
                                            .border(1.dp, MaginXInk.Danger.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                            .padding(14.dp)
                                    ) {
                                        Text(text = assistantState.message, color = Color(0xFFFFD9E0), fontSize = 13.sp)
                                        PillAction(text = "Dismiss", icon = Icons.Rounded.Close, color = MaginXInk.Danger, onClick = onClearError)
                                    }
                                }
                            }
                            AssistantUiState.Idle -> Unit
                        }
                    }
                }
            }

            // ------------------------------------------------------------ Suggestions + composer
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)
            ) {
                AnimatedVisibility(visible = showEmpty && promptInput.isBlank(), enter = fadeIn(), exit = fadeOut()) {
                    MaginXSuggestionChips(
                        items = remember(recentThreads) { maginXSuggestions(recentThreads) },
                        onPick = { s -> if (s.threadId != null) onOpenThread(s.threadId) else onAsk(s.label, null) }
                    )
                }
                MaginXComposer(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    attachedUri = attachedImageUri,
                    onAttach = { attachedImageUri = it },
                    busy = isBusy,
                    onSend = sendAction,
                    onLens = { uri ->
                        val q = promptInput.ifBlank { MAGINX_LENS_PROMPT }
                        promptInput = ""
                        attachedImageUri = null
                        onAsk(q, uri)
                    }
                )
            }
        }
    }

    if (showMemoryCore) MaginMemoryCoreSheet(onDismiss = { showMemoryCore = false })
    if (showCoreSettings) MaginCoreSettingsSheet(onDismiss = { showCoreSettings = false })
    openedMaginImage?.let { url ->
        EdgeToEdgeDialog(onDismissRequest = { openedMaginImage = null }) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .clickable { openedMaginImage = null }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
                    contentDescription = "MAGIN exclusive image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    com.example.ui.chat.MaginExclusiveBadge()
                    SheetButton("Save to Memories", Color(0xFF22E5FF)) {
                        onSaveImageToMemory(url, "MAGIN exclusive")
                        openedMaginImage = null
                    }
                }
            }
        }
    }

    activeGoogleImageQuery?.let { query ->
        GoogleImageSearchSheet(
            initialQuery = query,
            searchEngine = searchEngine,
            onAttachReferenceToMemory = { _, _ -> },
            onSaveImageToMemory = onSaveImageToMemory,
            onDismiss = { activeGoogleImageQuery = null }
        )
    }
}

/** Kept outside any Row/Column scope so the plain AnimatedVisibility overload is used. */
@Composable
private fun GreetingLayer(visible: Boolean, greeting: String, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut() + slideOutVertically { -it / 4 },
        modifier = modifier
    ) {
        MaginXGreeting(greeting, modifier = Modifier.padding(horizontal = 28.dp))
    }
}

@Composable
private fun TopIcon(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) { content() }
}

@Composable
private fun PillAction(
    text: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        Text(text = text, color = MaginXInk.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** One MAGIN-X answer: full width, no bubble, then tool chips, media and the action row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaginXAnswer(
    msg: AssistantMessage,
    isLast: Boolean,
    busy: Boolean,
    canRegenerate: Boolean,
    onGoogleImages: (String) -> Unit,
    onFactCheck: (String) -> Unit,
    onSaveImage: (String) -> Unit,
    onUndoAutoSaved: () -> Unit,
    onSaveIdea: () -> Unit,
    onOpenImage: (String) -> Unit,
    onFeedback: (Int) -> Unit,
    onRegenerate: () -> Unit
) {
    val context = LocalContext.current
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().absEditable("maginx.answer", "MAGIN-X answer")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MaginXOrb(size = 22.dp, busy = busy && isLast)
            Text("MAGIN-X", color = MaginXInk.TextLow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        if (msg.autoSavedMemoryId != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonChip(text = "✦ Saved automatically", color = MaginXInk.Blue)
                if (!msg.autoSavedReminderLabel.isNullOrBlank()) NeonChip(text = msg.autoSavedReminderLabel, color = Color(0xFFFFB347))
                if (msg.autoSaveUndone) Text("Undone", color = MaginXInk.TextLow, fontSize = 11.sp)
                else PillAction(
                    text = "Undo",
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    color = MaginXInk.Danger,
                    onClick = onUndoAutoSaved,
                    modifier = Modifier.testTag("assistant_undo_autosave_btn")
                )
            }
        }

        MaginXMarkdown(msg.text)

        if (msg.imageThumbnails.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("assistant_image_gallery")
            ) {
                msg.imageThumbnails.forEach { imageUrl ->
                    val req = remember(imageUrl, context) { ImageRequest.Builder(context).data(imageUrl).build() }
                    AsyncImage(
                        model = req,
                        contentDescription = "Tap to save image to Memories",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 140.dp, height = 100.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(14.dp))
                            .clickable { onSaveImage(imageUrl) }
                    )
                }
            }
            Text("Tap any image to save it to Memories", color = MaginXInk.Blue, fontSize = 11.sp)
        }

        // Tool chips: core, engine, executed actions, MAGIN exclusive image.
        MaginReplyExtras(
            coreTag = msg.coreTag,
            engineLabel = msg.engineLabel,
            actionChips = msg.actionChips,
            imageQuery = msg.maginImageQuery,
            imageUrl = msg.maginImageUrl,
            imageLoading = msg.maginImageLoading,
            onOpenImage = onOpenImage
        )

        val q = msg.suggestedQuery
        if (!q.isNullOrBlank()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillAction(text = "🔎 Images", icon = Icons.Rounded.ImageSearch, color = MaginXInk.Blue, onClick = { onGoogleImages(q) })
                PillAction(text = "Fact check", icon = Icons.AutoMirrored.Rounded.FactCheck, color = Color(0xFFA142F4), onClick = { onFactCheck(q) })
            }
        }

        if (msg.text.isNotBlank()) {
            MaginXAnswerActions(
                text = msg.text,
                feedback = msg.feedback,
                canSave = msg.autoSavedMemoryId == null,
                canRegenerate = canRegenerate,
                onSave = onSaveIdea,
                onRegenerate = onRegenerate,
                onFeedback = onFeedback
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}
