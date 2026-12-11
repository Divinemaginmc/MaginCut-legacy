package com.example.ui.abs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chat.ChatEngine
import com.example.chat.abs.AbsCategory
import com.example.chat.abs.AbsLook
import com.example.chat.abs.AbsTemplates
import com.example.chat.abs.Absolution
import com.example.chat.abs.AbsolutionHub
import com.example.chat.abs.Chamber
import com.example.chat.abs.ChamberKind
import java.util.UUID

// ============================================================================ pickers

@Composable
internal fun EmojiStrip(options: List<String>, selected: String, onPick: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(options) { e ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (e == selected) AbsSky.Violet.copy(alpha = 0.18f) else AbsSky.GlassStrong)
                    .border(if (e == selected) 2.dp else 0.dp, if (e == selected) AbsSky.Violet else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { onPick(e) }
            ) { Text(e, fontSize = 20.sp) }
        }
    }
}

@Composable
private fun ColorStrip(selected: Long, onPick: (Long) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AbsLook.COLORS) { c ->
            Box(
                Modifier
                    .size(32.dp)
                    .clip(HexShape)
                    .background(Color(c))
                    .border(if (c == selected) 3.dp else 0.dp, if (c == selected) AbsSky.Ink else Color.Transparent, HexShape)
                    .clickable { onPick(c) }
            )
        }
    }
}

@Composable
private fun BannerStrip(selected: String, onPick: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AbsLook.BANNERS) { b ->
            Box(
                contentAlignment = Alignment.BottomStart,
                modifier = Modifier
                    .size(width = 76.dp, height = 42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bannerBrush(b))
                    .border(if (b == selected) 3.dp else 0.dp, if (b == selected) AbsSky.Ink else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable { onPick(b) }
                    .padding(4.dp)
            ) { Text(b, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text.uppercase(), color = AbsSky.TextLow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)

@Composable
private fun PublicSwitch(isPublic: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().absGlass(RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (isPublic) "🌐 Public" else "🔒 Invite only", color = AbsSky.Ink, fontWeight = FontWeight.ExtraBold)
            Text(if (isPublic) "Anyone can find it in Discover" else "Only people with the invite code can join", color = AbsSky.TextLow, fontSize = 12.sp)
        }
        Switch(checked = isPublic, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = AbsSky.Violet), modifier = Modifier.testTag("abs_public_switch"))
    }
}

/** Live preview of the banner + crest while creating / editing. */
@Composable
private fun LivePreview(name: String, icon: String, color: Long, banner: String) {
    Box(Modifier.fillMaxWidth().height(86.dp).clip(ScallopShape).background(bannerBrush(banner))) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp)) {
            AbsIconRaw(icon, "", color, 52.dp)
            Spacer(Modifier.width(10.dp))
            Text(name.ifBlank { "My Absolution" }, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ============================================================================ create / join

@Composable
internal fun CreateJoinSheet(onDismiss: () -> Unit, onCreated: (Absolution) -> Unit, onJoin: (String) -> Unit) {
    var joinMode by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(AbsLook.ICONS.first()) }
    var color by remember { mutableLongStateOf(AbsLook.COLORS.first()) }
    var banner by remember { mutableStateOf(AbsLook.BANNERS.first()) }
    var isPublic by remember { mutableStateOf(true) }
    var desc by remember { mutableStateOf("") }
    var template by remember { mutableStateOf(AbsTemplates.ALL.first().id) }
    var code by remember { mutableStateOf("") }
    val codeOk = AbsolutionHub.parseCode(code) != null
    AbsDialog(
        title = if (joinMode) "Join an Absolution" else "Create your Absolution",
        onDismiss = onDismiss,
        confirm = if (joinMode) "Join" else "Create",
        confirmEnabled = if (joinMode) codeOk else name.isNotBlank(),
        onConfirm = {
            if (joinMode) onJoin(code)
            else onCreated(AbsolutionHub.create(name, icon, color, banner, isPublic, desc, template))
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("🏰 Create", selected = !joinMode) { joinMode = false }
            Chip("🔑 Join with code", selected = joinMode) { joinMode = true }
        }
        if (joinMode) {
            AbsField(code, { code = it.take(120) }, "Invite code or link", "abs_join_code")
            Text("Ask a friend for their 8-character code, e.g. K7Q2M9XD. Pasting the whole invite message works too.", color = AbsSky.TextLow, fontSize = 12.sp)
        } else {
            LivePreview(name, icon, color, banner)
            AbsField(name, { name = it.take(40) }, "Absolution name", "abs_create_name")
            Label("Crest"); EmojiStrip(AbsLook.ICONS, icon) { icon = it }
            Label("Colour"); ColorStrip(color) { color = it }
            Label("Banner"); BannerStrip(banner) { banner = it }
            Label("Starter layout")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AbsTemplates.ALL) { t -> Chip("${t.emoji} ${t.label}", selected = t.id == template) { template = t.id } }
            }
            PublicSwitch(isPublic) { isPublic = it }
            AbsField(desc, { desc = it.take(200) }, "Description (optional)", "abs_create_desc", singleLine = false)
        }
    }
}

// ============================================================================ discover

@Composable
internal fun DiscoverSheet(joinedIds: Set<String>, onDismiss: () -> Unit, onJoin: (String) -> Unit, onOpen: (String) -> Unit) {
    val cards by AbsolutionHub.directory.collectAsState()
    var q by remember { mutableStateOf("") }
    val shown = cards.filter { q.isBlank() || it.name.contains(q, true) || it.description.contains(q, true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AbsSky.Sheet,
        title = { Text("🧭 Discover Absolutions", color = AbsSky.Ink, fontWeight = FontWeight.Black) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AbsField(q, { q = it.take(40) }, "Search", "abs_discover_search")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp), modifier = Modifier.heightIn(max = 440.dp)) {
                    if (shown.isEmpty()) item { EmptyCard("🌌", if (cards.isEmpty()) "No public Absolutions yet" else "Nothing matches", "Be the first: tap ＋ and make yours public.") }
                    items(shown, key = { it.id }) { c ->
                        val joined = c.id in joinedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().absGlass(RoundedCornerShape(16.dp)).padding(10.dp).testTag("abs_dir_${c.id}")
                        ) {
                            AbsIconRaw(c.icon, c.iconUrl, c.color, 46.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, color = AbsSky.Ink, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("👥 ${c.members} · by ${c.ownerName}", color = AbsSky.TextLow, fontSize = 12.sp)
                                if (c.description.isNotBlank()) Text(c.description, color = AbsSky.TextMid, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Chip(if (joined) "Open" else "Join", selected = !joined) { if (joined) onOpen(c.id) else onJoin(c.id) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = AbsSky.TextMid) } }
    )
}

// ============================================================================ long-press server actions

private fun copyText(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Absolution invite", text))
}

@Composable
internal fun ServerActionsSheet(server: Absolution, onDismiss: () -> Unit, onDeleted: () -> Unit, onShowToast: (String) -> Unit) {
    val context = LocalContext.current
    val me = remember { ChatEngine.get(context).me }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addCategory by remember { mutableStateOf(false) }
    val owner = server.ownerId == me
    val manage = server.canManage(me)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AbsSky.Sheet,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AbsIcon(server, 44.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(server.name, color = AbsSky.Ink, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (server.builtIn) "Official · everyone's here" else "${if (server.public) "🌐 Public" else "🔒 Invite only"} · ${server.roleOf(me).label}",
                        color = AbsSky.TextLow, fontSize = 12.sp
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.testTag("abs_actions")) {
                if (!server.builtIn) {
                    MenuLine("📨 Invite friends") {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, AbsolutionHub.inviteText(server))
                        runCatching { context.startActivity(Intent.createChooser(send, "Invite").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    MenuLine("📋 Copy invite code (${server.id})") { copyText(context, server.id); onShowToast("Code ${server.id} copied") }
                }
                if (manage) {
                    MenuLine("✏️ Edit Absolution") { editing = true }
                    MenuLine("🗂️ Add category") { addCategory = true }
                }
                if (!server.builtIn) {
                    MenuLine("⬆️ Move up in the list") { AbsolutionHub.move(server.id, -1) }
                    MenuLine("⬇️ Move down in the list") { AbsolutionHub.move(server.id, 1) }
                }
                when {
                    server.builtIn -> Text("Absolution HQ is built in and can't be deleted. Make your own with ＋ and it's yours to edit or delete.", color = AbsSky.TextLow, fontSize = 12.sp, modifier = Modifier.padding(6.dp))
                    owner -> MenuLine("🗑️ Delete Absolution", danger = true) { confirmDelete = true }
                    else -> MenuLine("🚪 Leave Absolution", danger = true) { AbsolutionHub.leave(server.id); onDeleted(); onDismiss() }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = AbsSky.TextMid) } }
    )
    if (editing) EditServerDialog(server, onDismiss = { editing = false; onDismiss() })
    if (addCategory) CategorySheet(server, null, onDismiss = { addCategory = false; onDismiss() }, onAddChamber = {})
    if (confirmDelete) {
        var typed by remember { mutableStateOf("") }
        AbsDialog(
            title = "Delete “${server.name}”?",
            onDismiss = { confirmDelete = false },
            confirm = "Delete forever",
            confirmEnabled = typed.trim().equals(server.name.trim(), ignoreCase = true),
            onConfirm = { AbsolutionHub.delete(server.id); confirmDelete = false; onDeleted(); onDismiss() }
        ) {
            Text("It disappears for every member, with all its chambers. This can't be undone.", color = AbsSky.TextMid, fontSize = 14.sp)
            AbsField(typed, { typed = it.take(40) }, "Type the name to confirm", "abs_delete_confirm")
        }
    }
}

@Composable
private fun EditServerDialog(server: Absolution, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(server.name) }
    var icon by remember { mutableStateOf(server.icon) }
    var color by remember { mutableLongStateOf(server.color) }
    var banner by remember { mutableStateOf(server.banner) }
    var isPublic by remember { mutableStateOf(server.public) }
    var desc by remember { mutableStateOf(server.description) }
    var bannerUrl by remember { mutableStateOf(server.bannerUrl) }
    var iconUrl by remember { mutableStateOf(server.iconUrl) }
    AbsDialog(
        title = "Edit Absolution", onDismiss = onDismiss, confirm = "Save", confirmEnabled = name.isNotBlank(),
        onConfirm = {
            AbsolutionHub.edit(server.id) {
                it.copy(
                    name = name.trim().take(40), icon = icon, color = color, banner = banner, public = isPublic, description = desc.trim().take(200),
                    bannerUrl = bannerUrl.trim().takeIf { u -> u.startsWith("https://") }.orEmpty(),
                    iconUrl = iconUrl.trim().takeIf { u -> u.startsWith("https://") }.orEmpty()
                )
            }
            onDismiss()
        }
    ) {
        LivePreview(name, icon, color, banner)
        AbsField(name, { name = it.take(40) }, "Name", "abs_edit_name")
        Label("Crest"); EmojiStrip(AbsLook.ICONS, icon) { icon = it }
        Label("Colour"); ColorStrip(color) { color = it }
        Label("Banner"); BannerStrip(banner) { banner = it }
        PublicSwitch(isPublic) { isPublic = it }
        AbsField(desc, { desc = it.take(200) }, "Description", "abs_edit_desc", singleLine = false)
        Label("Custom images (optional https links)")
        AbsField(bannerUrl, { bannerUrl = it.take(400) }, "Banner image URL", "abs_edit_banner_url")
        AbsField(iconUrl, { iconUrl = it.take(400) }, "Icon image URL", "abs_edit_icon_url")
    }
}

// ============================================================================ categories + chambers

private fun <T> List<T>.moved(i: Int, d: Int): List<T> {
    val j = i + d
    if (i < 0 || j !in indices) return this
    return toMutableList().apply { add(j, removeAt(i)) }
}

@Composable
internal fun CategorySheet(server: Absolution, cat: AbsCategory?, onDismiss: () -> Unit, onAddChamber: () -> Unit) {
    var name by remember { mutableStateOf(cat?.name ?: "") }
    var emoji by remember { mutableStateOf(cat?.emoji ?: AbsLook.CATEGORY_EMOJI.first()) }
    var confirmDel by remember { mutableStateOf(false) }
    AbsDialog(
        title = if (cat == null) "New category" else "Edit category",
        onDismiss = onDismiss,
        confirm = if (cat == null) "Create" else "Save",
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            AbsolutionHub.edit(server.id) { s ->
                if (cat == null) s.copy(categories = s.categories + AbsCategory("c" + UUID.randomUUID().toString().take(6), name.trim().take(32), emoji, emptyList()))
                else s.copy(categories = s.categories.map { if (it.id == cat.id) it.copy(name = name.trim().take(32), emoji = emoji) else it })
            }
            onDismiss()
        },
        onDelete = if (cat != null) ({ confirmDel = true }) else null
    ) {
        EmojiStrip(AbsLook.CATEGORY_EMOJI, emoji) { emoji = it }
        AbsField(name, { name = it.take(32) }, "Category name", "abs_category_name")
        if (cat != null) {
            val idx = server.categories.indexOfFirst { it.id == cat.id }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("⬆️ Up") { AbsolutionHub.edit(server.id) { it.copy(categories = it.categories.moved(idx, -1)) }; onDismiss() }
                Chip("⬇️ Down") { AbsolutionHub.edit(server.id) { it.copy(categories = it.categories.moved(idx, 1)) }; onDismiss() }
                Chip("＋ Chamber") { onAddChamber() }
            }
        }
    }
    if (confirmDel && cat != null) {
        AbsDialog(
            title = "Delete “${cat.name}”?", onDismiss = { confirmDel = false }, confirm = "Delete",
            onConfirm = { AbsolutionHub.edit(server.id) { s -> s.copy(categories = s.categories.filter { it.id != cat.id }) }; confirmDel = false; onDismiss() }
        ) { Text("Its ${cat.chambers.size} chamber(s) and their messages go with it, for everyone.", color = AbsSky.TextMid) }
    }
}

@Composable
internal fun ChamberSheet(server: Absolution, cat: AbsCategory, chamber: Chamber?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(chamber?.name ?: "") }
    var emoji by remember { mutableStateOf(chamber?.emoji ?: AbsLook.CHAMBER_EMOJI.first()) }
    var topic by remember { mutableStateOf(chamber?.topic ?: "") }
    var announce by remember { mutableStateOf(chamber?.kind == ChamberKind.ANNOUNCE) }
    var moveTo by remember { mutableStateOf(cat.id) }
    var confirmDel by remember { mutableStateOf(false) }
    // Discord-style names: lowercase-with-dashes
    val clean = name.trim().lowercase().replace(Regex("\\s+"), "-").replace(Regex("[^\\p{L}\\p{N}_-]"), "").take(32)
    AbsDialog(
        title = if (chamber == null) "New chamber in ${cat.name}" else "Edit chamber",
        onDismiss = onDismiss,
        confirm = if (chamber == null) "Create" else "Save",
        confirmEnabled = clean.isNotBlank(),
        onConfirm = {
            val kind = if (announce) ChamberKind.ANNOUNCE else ChamberKind.TEXT
            AbsolutionHub.edit(server.id) { s ->
                if (chamber == null) {
                    val cid = "k" + UUID.randomUUID().toString().replace("-", "").take(7)
                    val ch = Chamber(cid, clean, emoji, topic.trim().take(120), kind, "abs.${s.id.lowercase()}.$cid")
                    s.copy(categories = s.categories.map { if (it.id == cat.id) it.copy(chambers = it.chambers + ch) else it })
                } else {
                    val updated = chamber.copy(name = clean, emoji = emoji, topic = topic.trim().take(120), kind = kind)
                    val without = s.categories.map { c -> c.copy(chambers = c.chambers.filter { it.id != chamber.id }) }
                    s.copy(categories = without.map { c ->
                        if (c.id == moveTo) {
                            val orig = s.categories.firstOrNull { it.id == c.id }?.chambers?.indexOfFirst { it.id == chamber.id } ?: -1
                            c.copy(chambers = c.chambers.toMutableList().apply { if (orig in 0..size) add(orig, updated) else add(updated) })
                        } else c
                    })
                }
            }
            onDismiss()
        },
        onDelete = if (chamber != null) ({ confirmDel = true }) else null
    ) {
        EmojiStrip(AbsLook.CHAMBER_EMOJI, emoji) { emoji = it }
        AbsField(name, { name = it.take(32) }, "Chamber name", "abs_chamber_name")
        if (clean.isNotBlank()) Text("Shows as  $emoji $clean", color = AbsSky.TextLow, fontSize = 12.sp)
        AbsField(topic, { topic = it.take(120) }, "Topic (optional)", "abs_chamber_topic")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().absGlass(RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("📣 Announcement chamber", color = AbsSky.Ink, fontWeight = FontWeight.ExtraBold)
                Text("Only the owner and mods can post", color = AbsSky.TextLow, fontSize = 12.sp)
            }
            Switch(checked = announce, onCheckedChange = { announce = it }, colors = SwitchDefaults.colors(checkedTrackColor = AbsSky.Violet))
        }
        if (chamber != null) {
            val idx = cat.chambers.indexOfFirst { it.id == chamber.id }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("⬆️ Up") {
                    AbsolutionHub.edit(server.id) { s -> s.copy(categories = s.categories.map { if (it.id == cat.id) it.copy(chambers = it.chambers.moved(idx, -1)) else it }) }; onDismiss()
                }
                Chip("⬇️ Down") {
                    AbsolutionHub.edit(server.id) { s -> s.copy(categories = s.categories.map { if (it.id == cat.id) it.copy(chambers = it.chambers.moved(idx, 1)) else it }) }; onDismiss()
                }
            }
            if (server.categories.size > 1) {
                Label("Category")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(server.categories) { c -> Chip("${c.emoji} ${c.name}", selected = c.id == moveTo) { moveTo = c.id } }
                }
            }
        }
    }
    if (confirmDel && chamber != null) {
        AbsDialog(
            title = "Delete ${chamber.emoji} ${chamber.name}?", onDismiss = { confirmDel = false }, confirm = "Delete",
            onConfirm = {
                AbsolutionHub.edit(server.id) { s -> s.copy(categories = s.categories.map { c -> c.copy(chambers = c.chambers.filter { it.id != chamber.id }) }) }
                confirmDel = false; onDismiss()
            }
        ) { Text("The chamber disappears for everyone.", color = AbsSky.TextMid) }
    }
}
