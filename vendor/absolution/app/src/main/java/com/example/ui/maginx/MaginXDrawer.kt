package com.example.ui.maginx

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.magin.MaginThread
import com.example.ai.magin.MaginThreadLogic
import com.example.engine.studio.absEditable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * v-2:5 MAGIN-X threads drawer: New chat · Search · Pinned · Today / Yesterday / Previous 7 days / Older.
 * Long-press a thread → Rename · Pin · Share · Delete. Swipe left → Delete (Undo pill in the host).
 */
@Composable
fun MaginXDrawer(
    visible: Boolean,
    threads: List<MaginThread>,
    currentId: String?,
    busy: Boolean,
    onClose: () -> Unit,
    onNewChat: () -> Unit,
    onOpen: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onTogglePin: (String) -> Unit,
    onDelete: (String) -> Boolean,
    transcript: suspend (String) -> String,
    search: suspend (String) -> List<MaginThread>
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { -it },
            exit = slideOutHorizontally(spring(stiffness = Spring.StiffnessMedium)) { -it },
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            DrawerPanel(threads, currentId, busy, onClose, onNewChat, onOpen, onRename, onTogglePin, onDelete, transcript, search)
        }
    }
}

@Composable
private fun DrawerPanel(
    threads: List<MaginThread>,
    currentId: String?,
    busy: Boolean,
    onClose: () -> Unit,
    onNewChat: () -> Unit,
    onOpen: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onTogglePin: (String) -> Unit,
    onDelete: (String) -> Boolean,
    transcript: suspend (String) -> String,
    search: suspend (String) -> List<MaginThread>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MaginThread>?>(null) }
    var renaming by remember { mutableStateOf<MaginThread?>(null) }

    LaunchedEffect(query, threads) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(220) // debounce typing
        results = search(query)
    }
    val groups = remember(threads) { MaginThreadLogic.group(threads) }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.86f)
            .widthIn(max = 380.dp)
            .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
            .background(Color(0xFF232529))
            .border(1.dp, MaginXInk.Hairline, RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .absEditable("maginx.drawer", "MAGIN-X threads drawer")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
        ) {
            MaginXOrb(size = 26.dp, busy = false)
            Text("  Chats", color = MaginXInk.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClose)
            ) { Icon(Icons.Rounded.Close, contentDescription = "Close chats", tint = MaginXInk.TextLow) }
        }

        // New chat
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaginXInk.SendBlue.copy(alpha = if (busy) 0.08f else 0.18f))
                .clickable(enabled = !busy) { onNewChat() }
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            Text("✎", color = MaginXInk.Blue, fontSize = 17.sp)
            Text("  New chat", color = MaginXInk.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }

        // Search
        TextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search chats", color = MaginXInk.TextLow) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MaginXInk.TextLow) },
            trailingIcon = if (query.isNotEmpty()) {
                { Box(Modifier.size(36.dp).clip(CircleShape).clickable { query = "" }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = MaginXInk.TextLow) } }
            } else null,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF2C2E33),
                unfocusedContainerColor = Color(0xFF2C2E33),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = MaginXInk.Blue,
                focusedTextColor = MaginXInk.Text,
                unfocusedTextColor = MaginXInk.Text
            ),
            shape = RoundedCornerShape(50),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth()
        )

        val shown = results
        LazyColumn(
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (shown != null) {
                item(key = "h_results") { GroupLabel(if (shown.isEmpty()) "No chats match \"$query\"" else "Results") }
                items(shown, key = { "r_" + it.id }) { t ->
                    ThreadRow(t, t.id == currentId, busy, onOpen, { renaming = t }, onTogglePin, onDelete, share = {
                        scope.launch { shareText(context, t.title, transcript(t.id)) }
                    })
                }
            } else if (groups.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "No chats yet. Ask MAGIN-X something and it will show up here.",
                        color = MaginXInk.TextLow,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                groups.forEach { g ->
                    item(key = "h_" + g.label) { GroupLabel(g.label) }
                    items(g.threads, key = { it.id }) { t ->
                        ThreadRow(t, t.id == currentId, busy, onOpen, { renaming = t }, onTogglePin, onDelete, share = {
                            scope.launch { shareText(context, t.title, transcript(t.id)) }
                        })
                    }
                }
            }
        }
    }

    renaming?.let { t ->
        var text by remember(t.id) { mutableStateOf(t.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename chat") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it.take(60) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRename(t.id, text); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }
}

private fun shareText(context: android.content.Context, title: String, body: String) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "MAGIN-X · $title")
            .putExtra(Intent.EXTRA_TEXT, body)
        context.startActivity(Intent.createChooser(send, "Share chat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        color = MaginXInk.TextLow,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadRow(
    t: MaginThread,
    selected: Boolean,
    busy: Boolean,
    onOpen: (String) -> Unit,
    onRename: () -> Unit,
    onTogglePin: (String) -> Unit,
    onDelete: (String) -> Boolean,
    share: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var dx by remember(t.id) { mutableFloatStateOf(0f) }
    val shownDx by animateFloatAsState(dx, label = "row_swipe")
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
        // Red "Delete" layer revealed by the swipe.
        if (shownDx < -1f) {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier.matchParentSize().background(MaginXInk.Danger.copy(alpha = 0.85f)).padding(end = 18.dp)
            ) { Text("Delete", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shownDx.roundToInt(), 0) }
                .pointerInput(t.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dx < -size.width * 0.35f) {
                                if (!onDelete(t.id)) dx = 0f
                            } else dx = 0f
                        },
                        onDragCancel = { dx = 0f }
                    ) { change, amount ->
                        change.consume()
                        dx = (dx + amount).coerceIn(-size.width.toFloat(), 0f)
                    }
                }
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected) MaginXInk.SendBlue.copy(alpha = 0.20f) else Color(0xFF232529))
                .combinedClickable(
                    enabled = !busy || selected,
                    onClick = { onOpen(t.id) },
                    onLongClick = { menu = true }
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.pinned) Text("📌 ", fontSize = 12.sp)
                Text(
                    t.title,
                    color = MaginXInk.Text,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (t.preview.isNotBlank()) {
                Text(t.preview, color = MaginXInk.TextLow, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
            DropdownMenuItem(text = { Text(if (t.pinned) "Unpin" else "Pin") }, onClick = { menu = false; onTogglePin(t.id) })
            DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; share() })
            DropdownMenuItem(text = { Text("Delete", color = MaginXInk.Danger) }, onClick = { menu = false; onDelete(t.id) })
        }
    }
}
