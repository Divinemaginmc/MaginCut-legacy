package com.absolute.maginx.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.ai.SlashCommands
import com.absolute.maginx.data.SavedPrompt
import com.absolute.maginx.util.Media

@Composable
fun SavedRepliesScreen(vm: MxViewModel, onBack: () -> Unit, onOpenChat: () -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val all = vm.bookmarkedMessages()
    val q = query.trim().lowercase()
    val shown = if (q.isEmpty()) all else all.filter { (t, m) ->
        t.title.lowercase().contains(q) || m.text.lowercase().contains(q) || m.via.lowercase().contains(q)
    }

    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Saved replies", onBack)
        if (all.isNotEmpty()) {
            SearchPill(query, { query = it }, "Search saved replies", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        if (shown.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.BookmarkBorder, null, tint = Mx.Faint, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (all.isEmpty()) "No saved replies yet." else "No saved replies match \"$query\".",
                    color = Mx.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Tap the bookmark icon under any answer in a chat to pin code snippets, summaries, or advice here.",
                    color = Mx.Sub, fontSize = 14.sp, textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).navigationBarsPadding(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(shown, key = { it.second.id }) { (thread, msg) ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                thread.title, color = Mx.Sub, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            if (msg.via.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Text(msg.via.substringBefore(" · "), color = Mx.Faint, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            msg.text.trim(), color = Mx.Text, fontSize = 14.sp, lineHeight = 20.sp,
                            maxLines = 8, overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SavedPillButton(Icons.Outlined.ChatBubbleOutline, "Open chat") {
                                vm.open(thread.id)
                                onOpenChat()
                            }
                            SavedPillButton(Icons.Outlined.ContentCopy, "Copy") {
                                clip.setText(AnnotatedString(msg.text))
                                Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                            }
                            SavedPillButton(Icons.Outlined.Share, "Share") {
                                Media.shareText(ctx, msg.text)
                            }
                            SavedPillButton(Icons.Outlined.Delete, "Remove", tint = Mx.Danger) {
                                vm.removeBookmark(thread.id, msg.id)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PromptsScreen(vm: MxViewModel, onBack: () -> Unit, onUsePrompt: (String) -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("All") }
    var creating by remember { mutableStateOf(false) }

    val custom = vm.savedPrompts.toList()
    val all = custom + SlashCommands.builtInPrompts
    val categories = listOf("All", "Custom", "Study", "Code", "Work", "Fun")
    val q = query.trim().lowercase()
    val shown = all.filter { p ->
        val catOk = when (category) {
            "All" -> true
            "Custom" -> custom.any { it.id == p.id }
            else -> p.category.equals(category, ignoreCase = true)
        }
        val queryOk = q.isEmpty() || p.title.lowercase().contains(q) || p.body.lowercase().contains(q)
        catOk && queryOk
    }

    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Prompt studio", onBack) {
            RoundIcon(Icons.Outlined.Add, "New prompt", { creating = true }, bg = Color.Transparent)
        }
        SearchPill(query, { query = it }, "Search prompts & templates", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { c ->
                Chip(c, category == c) { category = c }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface2)
                        .clickable { creating = true }.padding(14.dp).testTag("create_prompt_card"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.AutoFixHigh, null, tint = Mx.Blue, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Create custom prompt", color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Save reusable templates · type / in chat to trigger them fast", color = Mx.Sub, fontSize = 12.sp)
                    }
                    Icon(Icons.Outlined.Add, null, tint = Mx.Sub)
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        "No prompts match \"$query\".",
                        color = Mx.Sub, fontSize = 14.sp, modifier = Modifier.padding(8.dp)
                    )
                }
            }
            items(shown, key = { it.id }) { p ->
                val isCustom = custom.any { it.id == p.id }
                PromptCard(
                    prompt = p,
                    isCustom = isCustom,
                    onUse = { onUsePrompt(p.body) },
                    onCopy = {
                        clip.setText(AnnotatedString(p.body))
                        Toast.makeText(ctx, "Prompt copied", Toast.LENGTH_SHORT).show()
                    },
                    onDelete = if (isCustom) ({ vm.deleteSavedPrompt(p.id) }) else null
                )
            }
        }
    }

    if (creating) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var cat by remember { mutableStateOf("Custom") }
        AlertDialog(
            onDismissRequest = { creating = false },
            containerColor = Mx.Surface2,
            title = { Text("New saved prompt", color = Mx.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MxField(title, { title = it }, "Title (e.g. Weekly plan)")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Custom", "Study", "Code", "Work", "Fun").forEach { c ->
                            Chip(c, cat == c) { cat = c }
                        }
                    }
                    MxField(body, { body = it }, "Prompt template text", minLines = 4)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.addSavedPrompt(title, body, cat); creating = false },
                    enabled = title.isNotBlank() && body.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PromptCard(
    prompt: SavedPrompt,
    isCustom: Boolean,
    onUse: () -> Unit,
    onCopy: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(prompt.title, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                if (isCustom) "${prompt.category} ★" else prompt.category,
                color = if (isCustom) Mx.Blue else Mx.Sub,
                fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Surface2).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(prompt.body.trim(), color = Mx.Sub, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(50)).background(Mx.Blue)
                    .clickable(onClick = onUse).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Use in chat", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            SavedPillButton(Icons.Outlined.ContentCopy, "Copy", onClick = onCopy)
            if (onDelete != null) SavedPillButton(Icons.Outlined.Delete, "Delete", tint = Mx.Danger, onClick = onDelete)
        }
    }
}

@Composable
private fun SavedPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Mx.Text,
    onClick: () -> Unit
) {
    Row(
        Modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(50)).background(Mx.Surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = tint, fontSize = 13.sp)
    }
}

@Composable
private fun SearchPill(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Mx.Surface2).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, null, tint = Mx.Sub, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = Mx.Sub, fontSize = 15.sp)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = TextStyle(color = Mx.Text, fontSize = 15.sp),
                cursorBrush = SolidColor(Mx.Blue),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
