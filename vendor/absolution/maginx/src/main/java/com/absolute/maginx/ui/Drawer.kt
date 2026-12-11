package com.absolute.maginx.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.data.ChatThread

@Composable
fun DrawerContent(vm: MxViewModel, go: (Page) -> Unit, close: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<ChatThread?>(null) }
    var moving by remember { mutableStateOf<ChatThread?>(null) }
    var deleting by remember { mutableStateOf<ChatThread?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    val q = query.trim().lowercase()
    val chats = vm.threads
        .filter { it.archived == showArchived }
        // Locked chats are found by title only; their messages stay private.
        .filter { q.isEmpty() || it.title.lowercase().contains(q) || (!it.locked && it.messages.any { m -> m.text.lowercase().contains(q) }) }
        .sortedWith(compareByDescending<ChatThread> { it.pinned }.thenByDescending { it.updated })
    val archivedCount = vm.threads.count { it.archived }

    // Lock chat: the phone's own screen lock (PIN, pattern, fingerprint or face) guards locked chats.
    val keyguard = remember { ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager }
    var pendingAuth by remember { mutableStateOf<Pair<String, String>?>(null) }
    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val p = pendingAuth
        pendingAuth = null
        if (r.resultCode == Activity.RESULT_OK && p != null) {
            when (p.second) {
                "open" -> { vm.open(p.first); close() }
                "unlock" -> vm.setLocked(p.first, false)
            }
        }
    }
    val withAuth: (String, String) -> Unit = { id, action ->
        val km = keyguard
        if (km == null || !km.isDeviceSecure) {
            Toast.makeText(ctx, "Set a screen lock (PIN, pattern or fingerprint) in your phone settings to use locked chats.", Toast.LENGTH_LONG).show()
        } else {
            @Suppress("DEPRECATION")
            val intent = km.createConfirmDeviceCredentialIntent("Locked chat", "Confirm it's you to continue")
            if (intent == null) {
                if (action == "open") { vm.open(id); close() } else vm.setLocked(id, false)
            } else {
                pendingAuth = id to action
                authLauncher.launch(intent)
            }
        }
    }

    Box(Modifier.fillMaxHeight().width(320.dp).background(Mx.Surface)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // search
            Row(
                Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(50)).background(Mx.Surface2).padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Search, null, tint = Mx.Sub, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("search chats", color = Mx.Sub, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = TextStyle(color = Mx.Text, fontSize = 16.sp), cursorBrush = SolidColor(Mx.Blue),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                if (q.isEmpty()) {
                    item { Header("workspace") }
                    item { DrawerItem(Icons.Outlined.EditNote, "New chat") { vm.newChat(); close() } }
                    item { DrawerItem(Icons.Outlined.Image, "Images") { go(Page.Images) } }
                    item { DrawerItem(Icons.Outlined.Apps, "Library") { go(Page.Library) } }
                    item { DrawerItem(Icons.Outlined.Tune, "Customize") { go(Page.Customize) } }
                    item { DrawerItem(Icons.Outlined.Folder, "Projects") { go(Page.Projects) } }
                    item { DrawerItem(Icons.Outlined.Extension, "Plugins") { go(Page.Plugins) } }
                    item { Header("system") }
                    item { DrawerItem(Icons.Outlined.Lock, "Owner console") { go(Page.Owner) } }
                }
                item { Header(if (showArchived) "archived" else if (q.isEmpty()) "chats" else "results") }
                if (chats.isEmpty()) {
                    item {
                        Text(
                            if (showArchived) "No archived chats." else if (q.isEmpty()) "Your chats will show up here." else "No chats found.",
                            color = Mx.Faint, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }
                }
                items(chats, key = { it.id }) { t ->
                    ChatRow(
                        t = t,
                        selected = t.id == vm.currentId,
                        onOpen = { if (t.locked && t.id != vm.currentId) withAuth(t.id, "open") else { vm.open(t.id); close() } },
                        onRename = { renaming = t },
                        onPin = { vm.togglePin(t.id) },
                        onMove = { moving = t },
                        onArchive = {
                            vm.toggleArchive(t.id)
                            Toast.makeText(ctx, if (t.archived) "Chat restored" else "Chat archived", Toast.LENGTH_SHORT).show()
                        },
                        onLock = {
                            if (t.locked) withAuth(t.id, "unlock")
                            else {
                                val km = keyguard
                                if (km == null || !km.isDeviceSecure) {
                                    Toast.makeText(ctx, "Set a screen lock (PIN, pattern or fingerprint) in your phone settings first.", Toast.LENGTH_LONG).show()
                                } else {
                                    vm.setLocked(t.id, true)
                                    if (vm.currentId == t.id) vm.newChat()
                                    Toast.makeText(ctx, "Chat locked. Your screen lock opens it.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onDelete = { deleting = t }
                    )
                }
                if (q.isEmpty() && (archivedCount > 0 || showArchived)) {
                    item {
                        DrawerItem(
                            if (showArchived) Icons.Outlined.ChatBubbleOutline else Icons.Outlined.Archive,
                            if (showArchived) "Back to chats" else "Archived ($archivedCount)"
                        ) { showArchived = !showArchived }
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
            // avatar row
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(50)).combinedClickableCompat { go(Page.Settings) }.padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val name = vm.aboutName.ifBlank { "You" }
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Mx.Brand.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
                        Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(name, color = Mx.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Mx.Blue).combinedClickableCompat { vm.newChat(); close() }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.ChatBubbleOutline, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Chat", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    renaming?.let { t ->
        var name by remember(t.id) { mutableStateOf(t.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = Mx.Surface2,
            title = { Text("Rename chat", color = Mx.Text) },
            text = { MxField(name, { name = it }, "Title") },
            confirmButton = { TextButton(onClick = { vm.renameThread(t.id, name); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Mx.Surface2,
            title = { Text("Delete chat?", color = Mx.Text) },
            text = { Text("This will delete \u201C${t.title}\u201D for good.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.deleteThread(t.id); deleting = null }) { Text("Delete", color = Mx.Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
    moving?.let { t ->
        AlertDialog(
            onDismissRequest = { moving = null },
            containerColor = Mx.Surface2,
            title = { Text("Move to project", color = Mx.Text) },
            text = {
                Column {
                    if (vm.projects.isEmpty()) Text("Create a project first in Projects.", color = Mx.Sub)
                    vm.projects.forEach { p ->
                        Text(
                            "${p.emoji}  ${p.name}", color = Mx.Text, fontSize = 16.sp,
                            modifier = Modifier.fillMaxWidth().combinedClickableCompat { vm.moveToProject(t.id, p.id); moving = null }.padding(vertical = 12.dp)
                        )
                    }
                    if (t.projectId != null) {
                        Text(
                            "Remove from project", color = Mx.Danger, fontSize = 16.sp,
                            modifier = Modifier.fillMaxWidth().combinedClickableCompat { vm.moveToProject(t.id, null); moving = null }.padding(vertical = 12.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moving = null }) { Text("Close") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier = this.combinedClickable(onClick = onClick)

@Composable
private fun Header(text: String) {
    Text(
        text, color = Mx.Sub, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
        letterSpacing = 2.sp, modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 4.dp)
    )
}

@Composable
private fun DrawerItem(icon: ImageVector?, label: String, badge: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)).combinedClickableCompat(onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Mx.Sub, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(14.dp))
        }
        Text(label, color = Mx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (badge != null) {
            Text(badge, color = Mx.Sub, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Pill).padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(
    t: ChatThread,
    selected: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onPin: () -> Unit,
    onMove: () -> Unit,
    onArchive: () -> Unit,
    onLock: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp))
                .background(if (selected) Mx.Surface2 else Color.Transparent)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (t.pinned) Icon(Icons.Outlined.PushPin, null, tint = Mx.Sub, modifier = Modifier.size(14.dp))
            if (t.locked) Icon(Icons.Outlined.Lock, null, tint = Mx.Sub, modifier = Modifier.size(14.dp))
            Text(t.title, color = Mx.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(Mx.Surface2)) {
            if (!t.archived) DropdownMenuItem(text = { Text(if (t.pinned) "Unpin" else "Pin") }, leadingIcon = { Icon(Icons.Outlined.PushPin, null) }, onClick = { menu = false; onPin() })
            DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { menu = false; onRename() })
            DropdownMenuItem(text = { Text("Add to project") }, leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) }, onClick = { menu = false; onMove() })
            DropdownMenuItem(
                text = { Text(if (t.archived) "Unarchive" else "Archive") },
                leadingIcon = { Icon(if (t.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, null) },
                onClick = { menu = false; onArchive() }
            )
            DropdownMenuItem(
                text = { Text(if (t.locked) "Unlock chat" else "Lock chat") },
                leadingIcon = { Icon(if (t.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock, null) },
                onClick = { menu = false; onLock() }
            )
            DropdownMenuItem(
                text = { Text("Delete", color = Mx.Danger) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = Mx.Danger) },
                onClick = { menu = false; onDelete() }
            )
        }
    }
}
