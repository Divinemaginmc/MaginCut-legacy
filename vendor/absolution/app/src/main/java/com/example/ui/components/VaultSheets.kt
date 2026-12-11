package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.social.ShareCard
import com.example.social.VaultItem
import com.example.social.VaultStore
import com.example.ui.chat.ChatNeon
import com.example.ui.chat.ChatImpact
import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.ChatSounds
import com.example.ui.chat.Sfx
import com.example.ui.theme.ChakraPetchFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val FILTERS = listOf("all" to "All", "meme" to "🖼️ Memes", "roast" to "🔥 Roasts", "link" to "🔗 Links", "text" to "📝 Notes")

/**
 * 🗄️ Vault drawer: memes, MAGIN-X roast cards and text/link stashes. [onSendHere] (chat context)
 * drops the item into the open chat; without it the drawer is a pure library.
 */
@Composable
fun VaultSheet(
    onDismiss: () -> Unit,
    onSendHere: ((VaultItem) -> Unit)? = null,
    onToast: (String) -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { VaultStore.init(context) }
    val items by VaultStore.items.collectAsState()
    var filter by remember { mutableStateOf("all") }
    var draft by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val shown = remember(items, filter) { if (filter == "all") items else items.filter { it.type == filter } }

    EdgeToEdgeDialog(onDismissRequest = onDismiss, dimBehind = true) {
        BackHandler { onDismiss() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xCC07020A))
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = onDismiss)
        ) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF5241034), Color(0xFA12061A), Color(0xFF0A0510))))
                    .border(BorderStroke(1.dp, Brush.horizontalGradient(listOf(Color(0xFFB04DFF), ChatNeon.Cyan))), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(4.dp).clip(CircleShape).background(Color(0x44FFFFFF)))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EnderChest(open = 1f, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ABSOLUTION VAULT", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("${items.size} stashed · memes, roast cards, links & notes", color = ChatNeon.TextMid, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                // quick stash
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(2_000) },
                        placeholder = { Text("Paste a link, meme URL or note…", color = ChatNeon.TextLow, fontSize = 13.sp) },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFFB04DFF), unfocusedBorderColor = Color(0x33FFFFFF), cursorColor = ChatNeon.Cyan
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        SmallPill("📋") {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) draft = clip.take(2_000) else onToast("Clipboard is empty")
                        }
                        Spacer(Modifier.height(6.dp))
                        SmallPill("＋") {
                            val t = draft.trim()
                            if (t.isNotEmpty()) {
                                val type = VaultItem.guessType(t)
                                if (VaultStore.save(context, type, if (type == "text") t.take(40) else "", t)) {
                                    ChatSounds.play(context, Sfx.AMETHYST_CHIME, 0.6f)
                                    onToast("Stashed in your Vault")
                                } else onToast("Already in your Vault")
                                draft = ""
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 8.dp)) {
                    items(FILTERS, key = { it.first }) { (id, label) ->
                        val on = filter == id
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (on) Color(0x33B04DFF) else Color(0x12FFFFFF))
                                .border(BorderStroke(1.dp, if (on) Color(0xFFB04DFF) else Color(0x22FFFFFF)), RoundedCornerShape(12.dp))
                                .clickable { filter = id }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) { Text(label, color = Color.White, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (shown.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            "Your Vault is empty.\nLong-press a meme or MAGIN-X roast in chat → “Save to Vault”, or paste something above.",
                            color = ChatNeon.TextMid, fontSize = 13.sp, textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(shown, key = { it.id }) { item ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0x14FFFFFF))
                                    .border(BorderStroke(1.dp, Color(0x22FFFFFF)), RoundedCornerShape(16.dp))
                                    .padding(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(VaultItem.typeEmoji(item.type) + " " + VaultItem.typeLabel(item.type).uppercase(), color = ChatNeon.TextLow, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                    Spacer(Modifier.weight(1f))
                                    if (item.title.isNotBlank() && item.type != "text") Text(item.title, color = ChatNeon.TextMid, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                }
                                Spacer(Modifier.height(6.dp))
                                VaultItemPreview(item, compact = true)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (onSendHere != null) SmallPill("📤 Send here", accent = ChatNeon.Pink) { onSendHere(item) }
                                    if (item.type == "roast") SmallPill("📸 Share card") {
                                        scope.launch {
                                            val ok = ShareCard.share(context, ShareCard.Spec("🔥 MAGIN-X ROAST", item.title.ifBlank { "Roasted." }, item.content))
                                            if (!ok) onToast("Couldn't create the share card")
                                        }
                                    }
                                    SmallPill("📋") {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(item.content))
                                        onToast("Copied")
                                    }
                                    Spacer(Modifier.weight(1f))
                                    SmallPill("🗑", accent = ChatNeon.Danger) { VaultStore.remove(context, item.id) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallPill(label: String, accent: Color = Color(0x55FFFFFF), onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.6f)), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

/**
 * 🎁 "Drop from Vault" (Discover → Share): pick an item → it lands in that person's DM. A pixel
 * Ender Chest swings open with a chime on delivery.
 */
@Composable
fun VaultDropDialog(
    targetName: String,
    canDeliver: Boolean,
    onDeliver: (VaultItem) -> Unit,
    onShareMemoryInstead: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { VaultStore.init(context) }
    val items by VaultStore.items.collectAsState()
    var delivered by remember { mutableStateOf<VaultItem?>(null) }
    val lid = remember { Animatable(0f) }
    LaunchedEffect(delivered) {
        if (delivered == null) return@LaunchedEffect
        lid.snapTo(0f)
        lid.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow))
        ChatSounds.play(context, Sfx.AMETHYST_CHIME, 1f)
        if (ChatFxPrefs.haptics(context)) ChatImpact.haptic(ChatImpact.Haptic.TICK)
        delay(1_700)
        onDismiss()
    }
    EdgeToEdgeDialog(onDismissRequest = onDismiss, dimBehind = true) {
        BackHandler { onDismiss() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xD907020A))
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(18.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.78f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF5241034), Color(0xFA0E0616))))
                    .border(BorderStroke(1.2.dp, Brush.linearGradient(listOf(Color(0xFFB04DFF), ChatNeon.Cyan))), RoundedCornerShape(26.dp))
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                    .padding(16.dp)
            ) {
                AnimatedContent(targetState = delivered != null, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "drop") { done ->
                    if (done) {
                        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            EnderChest(open = lid.value, modifier = Modifier.size(150.dp))
                            Spacer(Modifier.height(14.dp))
                            Text("DELIVERED", color = Color(0xFFD9A6FF), fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                            Text("${VaultItem.typeLabel(delivered?.type)} dropped into $targetName's DMs", color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EnderChest(open = 0f, modifier = Modifier.size(44.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("DROP FROM VAULT", color = Color.White, fontFamily = ChakraPetchFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text("to $targetName", color = ChatNeon.Cyan, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            if (!canDeliver) {
                                Text("$targetName hasn't opened Absolution chat yet, so there's no DM to drop into. Ask them to open Messages once.", color = ChatNeon.PinkSoft, fontSize = 12.sp)
                                Spacer(Modifier.height(8.dp))
                            }
                            if (items.isEmpty()) {
                                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                    Text("Your Vault is empty. Save memes or MAGIN-X roasts from chat first (long-press → Save to Vault).", color = ChatNeon.TextMid, fontSize = 13.sp, textAlign = TextAlign.Center)
                                }
                            } else {
                                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(items, key = { it.id }) { item ->
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Color(0x14FFFFFF))
                                                .border(BorderStroke(1.dp, Color(0x26B04DFF)), RoundedCornerShape(14.dp))
                                                .clickable(enabled = canDeliver) {
                                                    onDeliver(item)
                                                    delivered = item
                                                }
                                                .padding(10.dp)
                                        ) {
                                            Text(VaultItem.typeEmoji(item.type) + " " + VaultItem.typeLabel(item.type), color = ChatNeon.TextLow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Spacer(Modifier.height(4.dp))
                                            VaultItemPreview(item, compact = true)
                                        }
                                    }
                                }
                            }
                            if (onShareMemoryInstead != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Share a memory instead",
                                    color = ChatNeon.TextMid, fontSize = 12.sp,
                                    modifier = Modifier.align(Alignment.CenterHorizontally).clickable { onShareMemoryInstead(); onDismiss() }.padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
