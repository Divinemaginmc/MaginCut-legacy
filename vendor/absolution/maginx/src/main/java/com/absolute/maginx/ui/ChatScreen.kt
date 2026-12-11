package com.absolute.maginx.ui

import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.R
import com.absolute.maginx.ai.Persona
import com.absolute.maginx.ai.Personas
import com.absolute.maginx.data.ChatMsg
import com.absolute.maginx.util.Media
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: MxViewModel, onMenu: () -> Unit, onStatus: () -> Unit, onVoice: () -> Unit, onImage: (String) -> Unit) {
    val ctx = LocalContext.current
    val thread = vm.current
    val messages = thread?.messages.orEmpty()
    val persona = Personas.byId(vm.currentPersonaId)
    var text by rememberSaveable { mutableStateOf("") }
    var showPlus by remember { mutableStateOf(false) }
    var showPersona by remember { mutableStateOf(false) }
    LaunchedEffect(vm.pluginsTick) { vm.refreshLinkChip() }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) text = if (text.isBlank()) said else "$text $said"
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) Media.importPhoto(ctx, uri, vm.store.photosDir)?.let { vm.pendingPhotos.add(it.absolutePath) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp: Bitmap? ->
        if (bmp != null) Media.saveBitmap(bmp, vm.store.photosDir)?.let { vm.pendingPhotos.add(it.absolutePath) }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            Media.importFile(ctx, uri, vm.store.libraryDir)?.let { f ->
                if (Media.isImage(f.path)) vm.pendingPhotos.add(f.absolutePath) else vm.pendingFile = f
                vm.refreshLibrary()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Mx.Bg).imePadding()) {
        // ------------------------------------------------- top bar: wordmark (menu) + live chip (status)
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onMenu).padding(horizontal = 4.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) { PixelWordmark(17.dp) }
            Spacer(Modifier.weight(1f))
            // `$` toggle: opens Full Isolated Graphical Termux immediately; tiny green dot shows when a background PTY is warm.
            val warmShell = vm.termux.sessions.any { it.running }
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(50))
                    .background(if (vm.termuxMode) Mx.Brand.copy(alpha = 0.20f) else Color(0xFF080F1C))
                    .clickable {
                        vm.termux.tab = com.absolute.maginx.termux.TermuxConsole.TAB_CONSOLE
                        vm.setTermuxModePref(true)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("$", color = if (vm.termuxMode) Mx.Brand else Mx.Sub, fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                if (warmShell) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(5.dp)
                            .size(5.dp).clip(CircleShape).background(Mx.Ok)
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF080F1C))
                    .clickable(onClick = onStatus).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (vm.phoneLinkUp) Mx.Ok else Mx.Faint))
                Spacer(Modifier.size(8.dp))
                Text("ADB Live", color = Mx.Sub, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.size(4.dp))
            RoundIcon(Icons.Outlined.EditNote, "New chat", { vm.newChat() }, bg = Color.Transparent, tint = Mx.Faint)
        }

        // ---------------------------------------------------------------- body
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                EmptyState(persona, vm.aboutName, vm.currentId)
            } else {
                MessageList(vm, messages, onImage)
            }
        }

        // ---------------------------------------------------------------- composer
        Composer(
            vm = vm,
            text = text,
            onText = { text = it },
            persona = persona,
            onPlus = { showPlus = true },
            onPersona = { showPersona = true },
            onMic = {
                val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to MAGIN X")
                runCatching { speech.launch(i) }
            },
            onSend = {
                vm.send(text)
                text = ""
            }
        )
    }

    if (showPlus) {
        ModalBottomSheet(onDismissRequest = { showPlus = false }, sheetState = rememberModalBottomSheetState(), containerColor = Mx.Surface) {
            PlusSheet(
                vm = vm,
                onCamera = { showPlus = false; runCatching { camera.launch(null) } },
                onPhotos = { showPlus = false; photoPicker.launch("image/*") },
                onFiles = { showPlus = false; filePicker.launch("*/*") },
                onPersona = { showPlus = false; showPersona = true },
                onVoice = onVoice,
                onDone = { showPlus = false }
            )
        }
    }
    if (showPersona) {
        ModalBottomSheet(onDismissRequest = { showPersona = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Mx.Surface) {
            PersonaSheet(selected = persona.id, heat = vm.heat, onHeat = { vm.setHeatPref(it) }) { id ->
                vm.setPersona(id)
                showPersona = false
            }
        }
    }
}

private fun greetingFor(personaId: String, name: String): String {
    val n = name.trim().substringBefore(' ')
    val hey = if (n.isNotBlank()) "Hey $n" else "Hey"
    val options = when (personaId) {
        "psychoroast" -> listOf("Tell me what happened. I'll analyse it, then destroy it. 💀", "$hey. Who's behaving suspiciously today?", "Give me the situation. Psychology first, violence second. 💀")
        "learning" -> listOf("What do you want to learn today? 🎓", "$hey! Pick a topic, I'll make it click.")
        "coder" -> listOf("What are we building? 💻", "$hey. Paste the bug, let's squash it.")
        "story" -> listOf("Once upon a time… you tell me. 📖", "What world are we creating today?")
        else -> listOf(
            "$hey 👋 what are we getting into today?",
            "$hey! What's on your mind?",
            "What's good${if (n.isNotBlank()) ", $n" else ""}? ✨",
            "$hey, tell me everything. 😄",
            "Ready when you are${if (n.isNotBlank()) ", $n" else ""}. 🚀"
        )
    }
    return options.random()
}

@Composable
private fun EmptyState(persona: Persona, name: String, chatKey: String?) {
    // The concept art (8 Dec): a breathing blue orb, "Hey {name}," with the name lit blue,
    // "What can I help with?" under it, then the composer. Element positions unchanged -
    // the visuals caught up to the BLACK+BLUE brand.
    // Two slow, overlapping loops = the "alive glow" from the concept art: the blob breathes while the
    // blue bloom behind it pulses out of phase. No abrupt keyframes - Reverse tweens only.
    val breathe by rememberInfiniteTransition(label = "orb").animateFloat(
        0.97f, 1.03f, infiniteRepeatable(tween(4200), RepeatMode.Reverse), label = "breathe"
    )
    val glow by rememberInfiniteTransition(label = "orbGlow").animateFloat(
        0.14f, 0.30f, infiniteRepeatable(tween(5200), RepeatMode.Reverse), label = "glow"
    )
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painterResource(R.drawable.mx_orb),
            null,
            Modifier
                .align(Alignment.CenterHorizontally)
                .fillMaxSize(0.44f)
                .graphicsLayer { scaleX = breathe; scaleY = breathe }
                .drawBehind {
                    drawCircle(
                        Brush.radialGradient(listOf(Mx.Brand.copy(alpha = glow), Color.Transparent)),
                        radius = size.maxDimension / 2f
                    )
                }
        )
        Spacer(Modifier.height(30.dp))
        Text(buildAnnotatedString {
            val n = name.trim().substringBefore(' ')
            if (n.isBlank()) append("Hey") else append("Hey ")
            if (n.isNotBlank()) withStyle(SpanStyle(color = Mx.Brand, fontWeight = FontWeight.Bold)) { append(n) }
            append(",")
        }, color = Mx.Text, fontSize = 26.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text("What can I help with?", color = Mx.Sub, fontSize = 21.sp)
        if (persona.id != "default") {
            Spacer(Modifier.height(10.dp))
            Text("${persona.emoji}  ${persona.name} · ${persona.tagline}", color = Mx.Sub, fontSize = 13.sp)
        }
        if (persona.id == "psychoroast") {
            Spacer(Modifier.height(10.dp))
            Text(
                "Analysis and humour, not therapy or a diagnosis. In a crisis, call your local emergency number.",
                color = Mx.Faint, fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = Mx.Sub, modifier = Modifier.size(13.dp))
            Spacer(Modifier.size(6.dp))
            Text("\$ <command> runs Termux  ·  tap MAGIN X for chats · ADB Live for status", color = Mx.Faint, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

// The terminal is waiting: a blinking green block, exactly like the owner's mockup.
@Composable
private fun BlinkCursor() {
    val on by rememberInfiniteTransition(label = "cursor").animateFloat(
        1f, 0.06f, infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "blink"
    )
    Box(Modifier.size(width = 13.dp, height = 24.dp).background(Mx.Brand.copy(alpha = on)))
}

// A faint circuit-board texture behind the empty home: right-angle traces with joint dots, deterministic.
@Composable
private fun CircuitBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val trace = Color(0xFF2A3A4A).copy(alpha = 0.35f)
        val rnd = kotlin.random.Random(20261207)
        repeat(30) {
            var x = rnd.nextFloat() * w
            var y = rnd.nextFloat() * h
            val path = Path()
            path.moveTo(x, y)
            var horizontal = rnd.nextBoolean()
            repeat(3) {
                val len = (0.05f + rnd.nextFloat() * 0.15f) * (if (horizontal) w else h)
                val dir = if (rnd.nextBoolean()) 1f else -1f
                if (horizontal) x = (x + len * dir).coerceIn(0f, w) else y = (y + len * dir).coerceIn(0f, h)
                path.lineTo(x, y)
                horizontal = !horizontal
            }
            drawPath(path, trace, style = Stroke(width = 1.1f))
            drawCircle(trace, radius = 2.6f, center = Offset(x, y))
        }
    }
}

@Composable
private fun MessageList(vm: MxViewModel, messages: List<ChatMsg>, onImage: (String) -> Unit) {
    val state = rememberLazyListState()
    val lastLen = messages.lastOrNull()?.text?.length ?: 0
    // A new message glides into view. While a reply types out, the list follows it with instant (not animated)
    // steps, and only if you're already at the bottom: restarting an animation every few words made it stutter.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) state.animateScrollToItem(messages.size - 1, scrollOffset = 100_000)
    }
    val following by androidx.compose.runtime.remember {
        androidx.compose.runtime.derivedStateOf {
            val info = state.layoutInfo
            val lastSeen = info.visibleItemsInfo.lastOrNull()
            lastSeen == null || lastSeen.index >= info.totalItemsCount - 1
        }
    }
    LaunchedEffect(lastLen / 48) {
        if (messages.isNotEmpty() && following && !state.isScrollInProgress) state.scrollToItem(messages.size - 1, scrollOffset = 100_000)
    }
    val lastAssistantId = messages.lastOrNull { it.role == "assistant" }?.id
    // Vibe Studio: the app at every version, rebuilt from the chat (not on every streamed word).
    val thread = vm.current
    val persona = thread?.persona.orEmpty()
    val studioOn = remember(messages.size, persona) { com.absolute.maginx.ai.Studio.start(messages, persona) >= 0 }
    val project = remember(messages.size, vm.streaming, persona, studioOn) {
        if (studioOn) com.absolute.maginx.ai.Studio.project(messages, persona) else null
    }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
            if (m.role == "user") UserBubble(vm, m, onImage, showRule = i > 0 && messages.getOrNull(i - 1)?.role != "user")
            else {
                // Earlier versions of the same files (for the artifact Diff tab).
                val previous = remember(m.id, messages.size) {
                    val idx = messages.indexOfFirst { it.id == m.id }
                    com.absolute.maginx.ai.Artifacts.previousVersions(messages.take(maxOf(idx, 0)).filter { it.role == "assistant" && it.text.contains("```") }.map { it.text })
                }
                val studio = if (studioOn && thread != null) StudioInfo(thread.id, thread.title, project) else null
                AssistantMessage(vm, m, isLast = m.id == lastAssistantId, onImage = onImage, previous = previous, studio = studio)
            }
        }
    }
}

/** User turn: a terminal line, not a bubble. Long-press: Copy / Select text / Edit message / Share prompt. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserBubble(vm: MxViewModel, m: ChatMsg, onImage: (String) -> Unit, showRule: Boolean = false) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (showRule) { Box(Modifier.fillMaxWidth().height(1.dp).background(Mx.Line.copy(alpha = 0.45f))); Spacer(Modifier.height(12.dp)) }
        if (m.images.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                m.images.forEach { p ->
                    AsyncImage(
                        model = File(p), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(120.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Mx.Line, RoundedCornerShape(10.dp)).clickable { onImage(p) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (m.fileName != null) {
            FileChip(m.fileName)
            Spacer(Modifier.height(8.dp))
        }
        if (m.text.isNotBlank()) {
            Box {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        "you >", color = Mx.Faint, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 3.dp, end = 8.dp)
                    )
                    Text(
                        m.text,
                        color = Mx.Text,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.weight(1f)
                            .combinedClickable(onClick = {}, onLongClick = { menu = true })
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(Mx.Surface2)) {
                    DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, onClick = { menu = false; clip.setText(AnnotatedString(m.text)) })
                    DropdownMenuItem(text = { Text("Select text") }, leadingIcon = { Icon(Icons.Outlined.SelectAll, null) }, onClick = { menu = false; selecting = true })
                    DropdownMenuItem(
                        text = { Text("Edit message") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                        enabled = !vm.streaming, onClick = { menu = false; editing = true }
                    )
                    DropdownMenuItem(text = { Text("Share prompt") }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, onClick = { menu = false; Media.shareText(ctx, m.text) })
                }
            }
        }
    }
    if (selecting) {
        AlertDialog(
            onDismissRequest = { selecting = false },
            containerColor = Mx.Surface2,
            title = { Text("Select text", color = Mx.Text) },
            text = { SelectionContainer { Text(m.text, color = Mx.Text, fontSize = 16.sp, modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) } },
            confirmButton = { TextButton(onClick = { selecting = false }) { Text("Done") } }
        )
    }
    if (editing) {
        var draft by remember(m.id) { mutableStateOf(m.text) }
        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = Mx.Surface2,
            title = { Text("Edit message", color = Mx.Text) },
            text = {
                Column {
                    MxField(draft, { draft = it }, "Message", minLines = 3)
                    Spacer(Modifier.height(6.dp))
                    Text("Messages after this one will be replaced by the new answer.", color = Mx.Sub, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { editing = false; vm.editAndResend(m.id, draft) }, enabled = draft.isNotBlank()) { Text("Send") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FileChip(name: String, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background(Mx.Surface2).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE5484D)), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.size(10.dp))
        Text(name, color = Mx.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
        if (onRemove != null) {
            Spacer(Modifier.size(6.dp))
            Icon(Icons.Outlined.Close, "Remove", tint = Mx.Sub, modifier = Modifier.size(18.dp).clickable(onClick = onRemove))
        }
    }
}

/** This chat is a Vibe Studio build. */
private class StudioInfo(val threadId: String, val title: String, val project: com.absolute.maginx.ai.Studio.Project?)

@Composable
private fun AssistantMessage(
    vm: MxViewModel, m: ChatMsg, isLast: Boolean, onImage: (String) -> Unit, previous: Map<String, String> = emptyMap(),
    studio: StudioInfo? = null
) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    val live = isLast && vm.streaming
    var showThink by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf(false) }
    // Research mode: the plan card / progress above the answer, citations as tappable chips, results below.
    val research = remember(m.research) { com.absolute.maginx.ai.Research.parseState(m.research) }
    // Studio: files live in the project card, not the chat. Sources: [1] → a small 🌐 site chip right after the claim.
    val shown = remember(m.text, research, studio != null, m.sources) {
        when {
            research != null -> com.absolute.maginx.ai.Research.linkRefs(m.text, research)
            studio != null -> com.absolute.maginx.ai.Studio.display(m.text)
            m.sources.isNotEmpty() -> com.absolute.maginx.ai.Cite.link(m.text, m.sources)
            else -> m.text
        }
    }
    val studioVersion = studio?.project?.version(m.id)
    val writingFile = if (studio != null && live) com.absolute.maginx.ai.Studio.writing(m.text) else null
    val openLink = LocalOpenLink.current

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
            Text("maginx > ", color = Mx.Brand.copy(alpha = 0.9f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            if (live && m.text.isEmpty()) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Mx.Brand))
                Spacer(Modifier.size(6.dp))
                Text("working", color = Mx.Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        if (research != null) {
            ResearchCard(vm, m, research, live, isLast)
            Spacer(Modifier.height(10.dp))
        }
        if (m.reasoning.isBlank() && !live && !m.error && m.thinkMs > 0) {
            Text(com.absolute.maginx.ai.Pace.label(m.thinkMs), color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (m.reasoning.isNotBlank()) {
            Row(
                Modifier.clip(RoundedCornerShape(10.dp)).clickable { showThink = !showThink }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Lightbulb, null, tint = Mx.Sub, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (live && m.text.isEmpty()) "Thinking…" else if (m.thinkMs > 0) com.absolute.maginx.ai.Pace.label(m.thinkMs) else "Reasoned", color = Mx.Sub, fontSize = 14.sp)
                Icon(if (showThink) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Mx.Sub, modifier = Modifier.size(18.dp))
            }
            if (showThink) {
                Text(
                    m.reasoning, color = Mx.Sub, fontSize = 14.sp, lineHeight = 20.sp,
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp)
                )
            }
        }
        if (m.memoryNote != null) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                Icon(Icons.Outlined.Check, null, tint = Mx.Sub, modifier = Modifier.size(14.dp))
                Spacer(Modifier.size(4.dp))
                Text(m.memoryNote, color = Mx.Sub, fontSize = 13.sp)
            }
        }
        if (m.text.isEmpty() && live && research != null && research.stage in setOf("planning", "plan", "running")) {
            // The research card shows what's happening; nothing else to draw yet.
        } else if (m.text.isEmpty() && live) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PulseDot()
                if (vm.status.isNotBlank()) {
                    Spacer(Modifier.size(10.dp))
                    Text(vm.status, color = Mx.Sub, fontSize = 14.sp)
                }
            }
        } else {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalPicsBusy provides (live || m.id in vm.picsBusy),
                LocalOpenImage provides onImage
            ) {
                if (research?.plan?.layout == "deck" && !live) ResearchDeck(shown, previous)
                else if (shown.isNotBlank()) Markdown(shown, previous = previous)
            }
        }
        if (writingFile != null) {
            Spacer(Modifier.height(8.dp))
            StudioWriting(writingFile)
        }
        if (studio != null && studioVersion != null && !live) {
            Spacer(Modifier.height(10.dp))
            StudioCard(vm, studio.threadId, studio.title, studio.project ?: com.absolute.maginx.ai.Studio.Project(emptyList()), studioVersion)
        }
        if (studio != null && isLast && !live && !m.error) {
            val ideas = remember(m.text) { com.absolute.maginx.ai.Studio.ideas(m.text) }
            if (ideas.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ideas.forEach { idea -> GlassChip("✨ $idea", Color(0xFF58A6FF)) { vm.send(idea) } }
                }
            }
        }
        if (research != null && research.stage == "done" && !live) {
            Spacer(Modifier.height(12.dp))
            ResearchResults(research)
        }
        if (m.crisis && !live) {
            Spacer(Modifier.height(12.dp))
            CrisisCard()
        }
        m.images.forEach { p ->
            Spacer(Modifier.height(10.dp))
            // Never fail silently: a missing or unreadable picture gets a visible note instead of empty space.
            var broken by remember(p) { mutableStateOf(!File(p).let { it.isFile && it.length() > 0 }) }
            if (broken) {
                Text(
                    "⚠ This image couldn't be loaded. Tap Retry to make it again.", color = Mx.Sub, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Mx.Surface2).padding(12.dp)
                )
            } else {
                AsyncImage(
                    model = File(p), contentDescription = null, contentScale = ContentScale.Crop,
                    onError = { broken = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 420.dp).clip(RoundedCornerShape(18.dp)).clickable { onImage(p) }
                )
            }
        }
        if (m.sources.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                m.sources.forEachIndexed { i, s ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2).clickable { if (openLink != null && !Links.external(s.url)) openLink(s.url) else runCatching { uri.openUri(s.url) } }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${i + 1}", color = Mx.Sub, fontSize = 12.sp)
                        Spacer(Modifier.size(6.dp))
                        Text(s.title, color = Mx.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
                    }
                }
            }
        }
        if (m.tools.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            AgentDrawer(m.tools)
        }
        if (m.error && isLast && !vm.streaming) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { vm.regenerate() }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Refresh, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Retry", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (!live && m.text.isNotBlank() && !m.error) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val plain = when {
                    research != null -> com.absolute.maginx.ai.Research.stripRefs(m.text)
                    studio != null -> com.absolute.maginx.ai.Studio.display(m.text)
                    else -> com.absolute.maginx.ai.Cite.strip(m.text, m.sources)
                }
                SmallAction(Icons.Outlined.ContentCopy, "Copy") { clip.setText(AnnotatedString(plain)) }
                SmallAction(Icons.AutoMirrored.Outlined.VolumeUp, "Read aloud") { if (vm.speaker.isSpeaking()) vm.speaker.stop() else vm.speaker.speak(plain) }
                SmallAction(if (m.rating == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Good") { vm.rate(m.id, 1) }
                SmallAction(if (m.rating == -1) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Bad") { vm.rate(m.id, -1) }
                if (isLast) SmallAction(Icons.Outlined.Refresh, "Regenerate") { vm.regenerate() }
                SmallAction(Icons.Outlined.Share, "Share") {
                    val img = m.images.firstOrNull()
                    if (img != null) Media.share(ctx, File(img), "image/jpeg") else Media.shareText(ctx, m.text)
                }
                // Quick tasks on this answer: one tap sends the follow-up for you.
                Box {
                    SmallAction(Icons.Outlined.AutoAwesome, "Quick actions") { quick = true }
                    DropdownMenu(expanded = quick, onDismissRequest = { quick = false }, modifier = Modifier.background(Mx.Surface2)) {
                        QUICK_ACTIONS.forEach { (label, prompt) ->
                            DropdownMenuItem(
                                text = { Text(label) }, enabled = !vm.streaming,
                                onClick = { quick = false; vm.send(prompt) }
                            )
                        }
                    }
                }
                Box {
                    SmallAction(Icons.Outlined.MoreHoriz, "More") { more = true }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }, modifier = Modifier.background(Mx.Surface2)) {
                        DropdownMenuItem(
                            text = { Text("Branch in new chat") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.CallSplit, null) },
                            onClick = { more = false; vm.branchFrom(m.id) }
                        )
                        DropdownMenuItem(
                            text = { Text("Retry") }, leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                            enabled = !vm.streaming, onClick = { more = false; vm.regenerateAt(m.id) }
                        )
                        DropdownMenuItem(
                            text = { Text("Search the web") }, leadingIcon = { Icon(Icons.Outlined.Language, null) },
                            enabled = !vm.streaming, onClick = { more = false; vm.regenerateAt(m.id, web = true) }
                        )
                        DropdownMenuItem(
                            text = { Text("Report", color = Mx.Danger) }, leadingIcon = { Icon(Icons.Outlined.Flag, null, tint = Mx.Danger) },
                            onClick = { more = false; reporting = true }
                        )
                    }
                    if (reporting) ReportDialog(onDismiss = { reporting = false }, onSend = { reason -> vm.reportMessage(m.id, reason) })
                }
            }
            if (m.via.isNotBlank()) {
                // Engine and model names stay internal (they go to reports); users see the mode only.
                Text(
                    com.absolute.maginx.data.publicVia(m.via).ifBlank { "MAGIN X" } + if (m.ms > 0) " · ${"%.1f".format(m.ms / 1000.0)}s" else "",
                    color = Mx.Faint, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

/** Shown under a reply when the user's message looked like a crisis. Tapping a number opens the dialer. */
@Composable
private fun CrisisCard() {
    val ctx = LocalContext.current
    fun dial(number: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF14233A)).padding(16.dp)
    ) {
        Text("You don't have to go through this alone 💙", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Talk to a real person now. It's free and they're there for you.", color = Color(0xFFB9C7E0), fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val lines = if (java.util.Locale.getDefault().country == "JP") {
                listOf("Ambulance 119" to "119", "Yorisoi 0120-279-338" to "0120279338", "TELL Lifeline" to "0357740992")
            } else {
                listOf("Emergency 112" to "112", "Emergency 911" to "911")
            }
            lines.forEach { (label, num) ->
                Text(
                    "📞 $label", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable { dial(num) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Use your local emergency number. Free crisis lines for every country: findahelpline.com", color = Color(0xFF8FA0BF), fontSize = 12.sp,
            modifier = Modifier.clickable {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://findahelpline.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
    }
}

@Composable
private fun SmallAction(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Mx.Sub, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun PulseDot() {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(14.dp).alpha(a).clip(CircleShape).background(Mx.Text))
}

@Composable
private fun Composer(
    vm: MxViewModel,
    text: String,
    onText: (String) -> Unit,
    persona: Persona,
    onPlus: () -> Unit,
    onPersona: () -> Unit,
    onMic: () -> Unit,
    onSend: () -> Unit
) {
    val hasContent = text.isNotBlank() || vm.pendingPhotos.isNotEmpty() || vm.pendingFile != null
    if (vm.attachRepoDialog) AttachRepoDialog(com.absolute.maginx.plugins.Catalog.parseRepo(text)?.let { "https://github.com/${it.first}/${it.second}" } ?: "", onClose = { vm.attachRepoDialog = false }) { vm.attachRepo(it) }
    val pastedRepo = remember(text) { com.absolute.maginx.plugins.Catalog.parseRepo(text) }
    val roastOn = persona.id == "psychoroast" || (persona.id == "auto" && vm.lastAutoPersona == "psychoroast")
    val slashOn = text.isEmpty() && (persona.id == "coder" || (persona.id == "auto" && vm.lastAutoPersona == "coder"))
    // Cheat codes: "/" opens the menu; a typed code shows as a chip.
    val cheats = remember(text) { com.absolute.maginx.ai.Commands.suggest(text) }
    val activeCode = remember(text) { com.absolute.maginx.ai.Commands.parse(text) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
        // GitHub magic bar: attached repo badge, or a one-tap suggestion when a repo link is in the message
        val repo = vm.attachedRepo
        if (repo != null) {
            Row(Modifier.padding(start = 10.dp, bottom = 8.dp)) {
                RepoBadge(repo.first, repo.second, vm.repoBranch, vm.repoState) { vm.detachRepo() }
            }
        } else if (pastedRepo != null) {
            Row(Modifier.padding(start = 10.dp, bottom = 8.dp)) {
                GlassChip("🐙 Attach ${pastedRepo.first}/${pastedRepo.second} via GitMCP", Pro.Green) { vm.attachRepo(text) }
            }
        }
        // GitHub's free limit was hit (or a repo is attached while signed out): one tap to sign in.
        if (vm.githubLogin.isBlank() && (vm.githubNudge || vm.attachedRepo != null)) {
            Row(Modifier.padding(start = 10.dp, bottom = 8.dp)) {
                GlassChip(if (vm.githubNudge) "🔑 GitHub limit reached · Sign in for 5,000/hour" else "🔑 Sign in to GitHub · 5,000 requests/hour", Pro.Green) { vm.githubDialog = true }
            }
        }
        if (roastOn) {
            HeatBar(vm.heat, { vm.setHeatPref(it) }, Modifier.padding(start = 10.dp, bottom = 8.dp).horizontalScroll(rememberScrollState()))
        }
        if (cheats.isNotEmpty()) {
            CheatMenu(cheats, onPick = { c -> onText("/" + c.id + " ") }, modifier = Modifier.padding(start = 10.dp, bottom = 8.dp))
        }
        if (slashOn) {
            SlashChips(
                onPick = { insert -> onText(insert + if (text.startsWith("/")) text.substringAfter(' ', "") else text) },
                onAttachRepo = { vm.attachRepoDialog = true },
                modifier = Modifier.padding(start = 10.dp, bottom = 8.dp)
            )
        }
        // attachments
        if (vm.pendingPhotos.isNotEmpty() || vm.pendingFile != null) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(start = 10.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                vm.pendingPhotos.forEach { p ->
                    Box {
                        AsyncImage(File(p), null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(3.dp).size(20.dp).clip(CircleShape).background(Color.Black).clickable { vm.pendingPhotos.remove(p) },
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Outlined.Close, "Remove", tint = Color.White, modifier = Modifier.size(14.dp)) }
                    }
                }
                vm.pendingFile?.let { f -> FileChip(f.name) { vm.pendingFile = null } }
            }
        }
        // mode chips (personality chip always visible)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(start = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Chat / Agent switch: Agent plans, uses and installs tools and keeps going until the job is done.
            ModeChip(if (vm.agentMode) "🤖 Agent" else "💬 Chat", vm.agentMode) {
                vm.setAgentModePref(!vm.agentMode)
                vm.toast = if (vm.agentMode) "Agent mode: give MAGIN X a job and it works step by step until it's done." else "Chat mode"
            }
            ModeChip("${persona.emoji} ${persona.name}", true, onPersona)
            activeCode?.let { c -> ModeChip("${c.cmd.emoji} ${c.cmd.title} ✕", true) { onText(c.rest) } }
            val vibe = vm.current?.vibe.orEmpty()
            if (vibe.isNotBlank()) ModeChip("🎭 ${vibe.take(22)} ✕", true) { vm.clearVibe() }
            if (vm.webToggle) ModeChip("🌐 Search", true) { vm.webToggle = false }
            if (vm.researchMode) ModeChip("🔬 Research", true) { vm.researchMode = false }
            if (vm.imageMode) ModeChip("🎨 Image", true) { vm.imageMode = false }
            if (vm.deep) ModeChip("💡 Think longer", true) { vm.setDeepPref(false) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF0B1E3C), Color(0xFF070F1E))))
                    .drawBehind {
                        // the horizon glow: a soft blue halo hugging the pill, like the concept art
                        drawRoundRect(
                            Mx.Brand.copy(alpha = 0.14f),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                            style = Stroke(width = 14f)
                        )
                    }
                    .border(1.dp, Mx.Brand.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(start = 6.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onPlus), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, "Add", tint = Mx.Faint, modifier = Modifier.size(20.dp))
                }
                Icon(Icons.Outlined.AutoAwesome, null, tint = Mx.Brand, modifier = Modifier.size(20.dp).padding(3.dp))
                Spacer(Modifier.size(6.dp))
                Box(Modifier.weight(1f).padding(vertical = 13.dp)) {
                    if (text.isEmpty()) Text(
                        when {
                            vm.imageMode -> "Describe an image"
                            vm.agentMode -> "Give MAGIN X a job"
                            else -> "Ask MAGIN X or type /…"
                        },
                        color = Mx.Sub, fontSize = 15.sp
                    )
                    BasicTextField(
                        value = text,
                        onValueChange = onText,
                        textStyle = TextStyle(color = Mx.Text, fontSize = 15.sp, lineHeight = 21.sp),
                        cursorBrush = SolidColor(Mx.Brand),
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                when {
                    vm.streaming -> RoundIcon(Icons.Outlined.Stop, "Stop", { vm.stop() }, size = 34.dp, bg = Color.Transparent, tint = Mx.Danger)
                    hasContent -> RoundIcon(Icons.Outlined.ArrowUpward, "Send", onSend, size = 36.dp, bg = Mx.Brand, tint = Color.White)
                    else -> Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onMic), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Mic, "Dictate", tint = Mx.Faint, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (on) Color(0xFFD8E9FF) else Mx.Sub,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (on) Mx.Brand.copy(alpha = 0.16f) else Color(0xFF080F1C))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun PlusSheet(
    vm: MxViewModel,
    onCamera: () -> Unit,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onPersona: () -> Unit,
    onVoice: () -> Unit,
    onDone: () -> Unit
) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlusTile(Icons.Outlined.CameraAlt, "Camera", Modifier.weight(1f), onCamera)
            PlusTile(Icons.Outlined.Photo, "Photos", Modifier.weight(1f), onPhotos)
            PlusTile(Icons.AutoMirrored.Outlined.InsertDriveFile, "Files", Modifier.weight(1f), onFiles)
        }
        Spacer(Modifier.height(10.dp))
        PlusRow(Icons.Outlined.GraphicEq, "Voice mode", "Talk instead of typing", false, onVoice)
        PlusRow(Icons.Outlined.SmartToy, "Agent mode", if (vm.agentMode) "On · works step by step until the job is done" else "Plans, uses and installs tools, finishes the job", vm.agentMode) { vm.setAgentModePref(!vm.agentMode); onDone() }
        PlusRow(Icons.Outlined.Image, "Create image", "Turn words into pictures", vm.imageMode) { vm.imageMode = !vm.imageMode; onDone() }
        PlusRow(Icons.Outlined.Language, "Web search", "Look it up and cite sources", vm.webToggle) { vm.webToggle = !vm.webToggle; onDone() }
        PlusRow(Icons.Outlined.Science, "Research", "YouTube Shorts, the web and real people, cross-checked", vm.researchMode) { vm.researchMode = !vm.researchMode; onDone() }
        PlusRow(Icons.Outlined.Lightbulb, "Think longer", "Deeper reasoning, slower", vm.deep) { vm.setDeepPref(!vm.deep); onDone() }
        PlusRow(Icons.Outlined.Psychology, "Personality", Personas.byId(vm.currentPersonaId).name, false, onPersona)
        PlusRow(Icons.Outlined.Code, "Attach GitHub repo", vm.attachedRepo?.let { "${it.first}/${it.second} · ${vm.repoState.ifBlank { "ready" }}" } ?: "Paste a link · MAGIN X reads the real code via GitMCP", vm.attachedRepo != null) { onDone(); vm.attachRepoDialog = true }
    }
}

@Composable
private fun PlusTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Mx.Surface2).clickable(onClick = onClick).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Mx.Text, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, color = Mx.Text, fontSize = 14.sp)
    }
}

@Composable
private fun PlusRow(icon: ImageVector, title: String, sub: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (on) Mx.Blue else Mx.Text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (on) Mx.Blue else Mx.Text, fontSize = 16.sp)
            Text(sub, color = Mx.Sub, fontSize = 13.sp)
        }
        if (on) Icon(Icons.Outlined.Check, null, tint = Mx.Blue, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun PersonaSheet(selected: String, heat: String = "", onHeat: (String) -> Unit = {}, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, tint = Mx.Text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text("Personality", color = Mx.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text("Auto picks the best mode for every message. Choose any other mode to lock MAGIN X into it.", color = Mx.Sub, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        Spacer(Modifier.height(6.dp))
        Personas.all.forEach { p ->
            val on = p.id == selected
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(16.dp))
                    .background(if (on) Mx.Surface2 else Color.Transparent).clickable { onPick(p.id) }.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Mx.Pill), contentAlignment = Alignment.Center) { Text(p.emoji, fontSize = 20.sp) }
                Spacer(Modifier.size(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(p.tagline, color = Mx.Sub, fontSize = 13.sp)
                    if (p.id == "psychoroast") Text("Psychology + dark psychology + roasts · intensity 1-5", color = Mx.Faint, fontSize = 12.sp)
                    if (p.id == "auto") Text("Recommended · PSYCHOROAST, Creative, Code, Study and more, on their own", color = Mx.Faint, fontSize = 12.sp)
                }
                if (on) Icon(Icons.Outlined.Check, null, tint = Mx.Blue, modifier = Modifier.size(22.dp))
            }
            if (p.id == "psychoroast" && on && heat.isNotBlank()) {
                HeatBar(heat, onHeat, Modifier.padding(start = 78.dp, top = 2.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()))
            }
        }
    }
}

/** Quick tasks under every answer (label to the follow-up prompt it sends). */
val QUICK_ACTIONS: List<Pair<String, String>> = listOf(
    "📝 Summarize" to "Summarize your last answer in 5 short bullet points.",
    "✍️ Rewrite" to "Rewrite your last answer so it is clearer, tighter and better written. Keep every fact.",
    "🧒 Explain simply" to "Explain your last answer simply, like I'm 12, with one everyday example.",
    "🗾 Translate to Japanese" to "Translate your last answer into natural Japanese, then add romaji under each line.",
    "🌍 Translate to English" to "Translate your last answer into clear, natural English.",
    "💡 Brainstorm more" to "Brainstorm 10 more fresh ideas building on your last answer. Number them, one line each.",
    "📋 Make it a checklist" to "Turn your last answer into a step-by-step checklist I can follow.",
    "🧐 Second opinion" to "Act as a sharp, independent reviewer of your last answer. List any mistakes, weak points, missing risks " +
        "or better options, then give the corrected final verdict. Be honest even if the answer was mostly right.",
    "🎫 Split into tasks" to "Split your last answer into small, clear tasks (like tickets): title, what done looks like, and priority. Use a table."
)

