package com.example.ui.abs

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chat.ChatEngine
import com.example.chat.abs.AbsEvent
import com.example.chat.abs.AbsMember
import com.example.chat.abs.AbsRole
import com.example.chat.abs.Absolution
import com.example.chat.abs.AbsolutionHub
import com.example.ui.chat.NeonAvatar
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

// ============================================================================ events

@Composable
internal fun EventsPage(server: Absolution, onBack: () -> Unit) {
    val context = LocalContext.current
    val me = remember { ChatEngine.get(context).me }
    val rsvps by AbsolutionHub.rsvps.collectAsState()
    var editing by remember { mutableStateOf<AbsEvent?>(null) }
    var creating by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val upcoming = server.events.filter { it.at > now - 3 * 3600_000L }.sortedBy { it.at }
    val past = server.events.filter { it.at <= now - 3 * 3600_000L }.sortedByDescending { it.at }.take(10)
    Column(Modifier.fillMaxSize().testTag("abs_events")) {
        PageHeader("Events", "${server.icon} ${server.name}", onBack) {
            if (server.canManage(me)) IconButton(onClick = { creating = true }, modifier = Modifier.testTag("abs_event_add")) {
                Icon(Icons.Rounded.Add, contentDescription = "New event", tint = AbsSky.Violet)
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (upcoming.isEmpty()) item { EmptyCard("📅", if (server.builtIn) "No HQ events yet. Watch this space." else "No events yet", if (server.canManage(me)) "Tap ＋ to plan a watch party, tournament or meetup." else "Owners and mods can schedule events here.") }
            items(upcoming, key = { it.id }) { e ->
                val going = rsvps[server.id]?.get(e.id).orEmpty()
                EventCard(e, going.size, me in going, canEdit = server.canManage(me), onRsvp = { AbsolutionHub.toggleRsvp(server.id, e.id) }, onEdit = { editing = e })
            }
            if (past.isNotEmpty()) {
                item { Text("PAST", color = AbsSky.TextLow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 8.dp)) }
                items(past, key = { "p_${it.id}" }) { e -> EventCard(e, rsvps[server.id]?.get(e.id).orEmpty().size, false, canEdit = server.canManage(me), past = true, onRsvp = {}, onEdit = { editing = e }) }
            }
        }
    }
    if (creating || editing != null) EventSheet(server, editing, onDismiss = { creating = false; editing = null })
}

private val whenFmt = SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault())

@Composable
private fun EventCard(e: AbsEvent, goingCount: Int, going: Boolean, canEdit: Boolean, past: Boolean = false, onRsvp: () -> Unit, onEdit: () -> Unit) {
    val soon = e.at - System.currentTimeMillis()
    Column(Modifier.fillMaxWidth().absGlass().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.emoji, fontSize = 28.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, color = AbsSky.Ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    whenFmt.format(Date(e.at)) + when {
                        past -> ""
                        soon in 0..3600_000L -> " · starts in ${soon / 60_000L} min"
                        soon < 0 -> " · LIVE NOW"
                        else -> ""
                    },
                    color = if (soon < 0 && !past) AbsSky.Pink else AbsSky.TextLow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
            }
            if (canEdit) IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit event", tint = AbsSky.TextLow) }
        }
        if (e.details.isNotBlank()) Text(e.details, color = AbsSky.TextMid, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            Text("👥 $goingCount going" + if (e.byName.isNotBlank()) " · by ${e.byName}" else "", color = AbsSky.TextLow, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (!past) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (going) Brush.linearGradient(listOf(AbsSky.Green, AbsSky.Cyan)) else Brush.linearGradient(listOf(AbsSky.Pink, AbsSky.Violet)))
                        .clickable(onClick = onRsvp)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("abs_rsvp_${e.id}")
                ) { Text(if (going) "✓ Going" else "I'm in", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp) }
            }
        }
    }
}

@Composable
private fun EventSheet(server: Absolution, existing: AbsEvent?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var details by remember { mutableStateOf(existing?.details ?: "") }
    var emoji by remember { mutableStateOf(existing?.emoji ?: "🎉") }
    var at by remember { mutableLongStateOf(existing?.at ?: (System.currentTimeMillis() + 24 * 3600_000L).let { it - it % 3600_000L }) }
    val me = ChatEngine.get(context)
    AbsDialog(
        title = if (existing == null) "New event" else "Edit event",
        onDismiss = onDismiss,
        confirm = if (existing == null) "Schedule" else "Save",
        confirmEnabled = title.isNotBlank(),
        onConfirm = {
            val ev = AbsEvent(existing?.id ?: UUID.randomUUID().toString().take(8), title.trim().take(60), at, details.trim().take(300), me.meName, emoji)
            AbsolutionHub.edit(server.id) { s -> s.copy(events = (s.events.filter { it.id != ev.id } + ev).sortedBy { it.at }.takeLast(40)) }
            onDismiss()
        },
        onDelete = if (existing != null) ({ AbsolutionHub.edit(server.id) { s -> s.copy(events = s.events.filter { it.id != existing.id }) }; onDismiss() }) else null
    ) {
        EmojiStrip(listOf("🎉", "🍿", "🎮", "🏆", "🎵", "📚", "🌸", "⚔️", "🎂", "📣"), emoji) { emoji = it }
        AbsField(title, { title = it.take(60) }, "Event name", "abs_event_title")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("📅 " + SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(at))) {
                val c = Calendar.getInstance().apply { timeInMillis = at }
                DatePickerDialog(context, { _, y, m, d -> c.set(y, m, d); at = c.timeInMillis }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }
            Chip("⏰ " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))) {
                val c = Calendar.getInstance().apply { timeInMillis = at }
                TimePickerDialog(context, { _, h, min -> c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, min); at = c.timeInMillis }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
            }
        }
        AbsField(details, { details = it.take(300) }, "Details (optional)", "abs_event_details", singleLine = false)
    }
}

// ============================================================================ rules

@Composable
internal fun RulesPage(server: Absolution, onBack: () -> Unit) {
    val context = LocalContext.current
    val me = remember { ChatEngine.get(context).me }
    var accepted by remember(server.id, server.rules) { mutableStateOf(AbsolutionHub.rulesAccepted(context, server)) }
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().testTag("abs_rules")) {
        PageHeader("Rules", "${server.icon} ${server.name}", onBack) {
            if (server.canManage(me)) IconButton(onClick = { editing = true }, modifier = Modifier.testTag("abs_rules_edit")) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit rules", tint = AbsSky.Violet)
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (server.rules.isEmpty()) item { EmptyCard("📖", "No rules yet", if (server.canManage(me)) "Tap ✏️ to write them, one rule per line." else "Be cool. That's the rule.") }
            items(server.rules.size) { i ->
                Row(Modifier.fillMaxWidth().absGlass(RoundedCornerShape(14.dp)).padding(14.dp)) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(26.dp).clip(CircleShape).background(Brush.linearGradient(listOf(AbsSky.Pink, AbsSky.Violet)))) {
                        Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(server.rules[i], color = AbsSky.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                }
            }
            if (server.rules.isNotEmpty()) item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (accepted) Brush.linearGradient(listOf(AbsSky.Green, AbsSky.Cyan)) else Brush.linearGradient(listOf(AbsSky.Pink, AbsSky.Violet)))
                        .clickable { AbsolutionHub.acceptRules(context, server); accepted = true }
                        .padding(14.dp)
                        .testTag("abs_rules_accept")
                ) { Text(if (accepted) "✓ You've read the rules" else "I've read the rules", color = Color.White, fontWeight = FontWeight.ExtraBold) }
            }
        }
    }
    if (editing) {
        var text by remember { mutableStateOf(server.rules.joinToString("\n")) }
        AbsDialog(
            title = "Edit rules", onDismiss = { editing = false }, confirm = "Save",
            onConfirm = {
                AbsolutionHub.edit(server.id) { it.copy(rules = text.lines().map { l -> l.trim().removePrefix("-").trim() }.filter { l -> l.isNotBlank() }.take(30)) }
                editing = false
            }
        ) {
            Text("One rule per line", color = AbsSky.TextLow, fontSize = 12.sp)
            AbsField(text, { text = it.take(3000) }, "Rules", "abs_rules_field", singleLine = false, minHeight = 180)
        }
    }
}

// ============================================================================ members

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MembersPage(server: Absolution, onBack: () -> Unit, onStartDm: (String) -> Unit) {
    val context = LocalContext.current
    val me = remember { ChatEngine.get(context).me }
    val members by AbsolutionHub.members.collectAsState()
    val list = members[server.id].orEmpty()
    var menuFor by remember { mutableStateOf<AbsMember?>(null) }
    val grouped = AbsRole.entries.associateWith { r -> list.filter { server.roleOf(it.id) == r } }
    Column(Modifier.fillMaxSize().testTag("abs_members")) {
        PageHeader("Members", "${list.size} in ${server.name}", onBack)
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (list.isEmpty()) item { EmptyCard("👥", "Syncing members…", "Invite friends with code ${server.id}") }
            AbsRole.entries.forEach { role ->
                val people = grouped[role].orEmpty()
                if (people.isNotEmpty()) {
                    item(key = "h_${role.name}") {
                        Text("${role.label.uppercase()}S · ${people.size}", color = AbsSky.TextLow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 10.dp, start = 4.dp))
                    }
                    items(people, key = { "m_${it.id}" }) { m ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = { if (m.id != me) onStartDm(m.id) },
                                    onLongClick = { if (server.canManage(me) && m.id != me) menuFor = m }
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("abs_member_${m.id}")
                        ) {
                            NeonAvatar(name = m.name, size = 40.dp, online = false)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(m.name + if (m.id == me) " (you)" else "", color = AbsSky.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text("@${m.id}" + (m.badge?.let { " · $it" } ?: ""), color = AbsSky.TextLow, fontSize = 12.sp)
                            }
                            RoleChip(role)
                        }
                    }
                }
            }
            if (server.banned.isNotEmpty() && server.canManage(me)) {
                item { Text("REMOVED · ${server.banned.size}", color = AbsSky.TextLow, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
                items(server.banned.toList(), key = { "b_$it" }) { uid ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text("@$uid", color = AbsSky.TextMid, modifier = Modifier.weight(1f))
                        TextButton(onClick = { AbsolutionHub.unban(server.id, uid) }) { Text("Allow back", color = AbsSky.Violet) }
                    }
                }
            }
        }
    }
    menuFor?.let { m ->
        val isMod = m.id in server.mods
        val iAmOwner = server.ownerId == me
        AlertDialog(
            onDismissRequest = { menuFor = null },
            containerColor = AbsSky.Sheet,
            title = { Text(m.name, color = AbsSky.Ink, fontWeight = FontWeight.Black) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (iAmOwner) MenuLine(if (isMod) "⬇️ Remove Mod role" else "🛡️ Make Mod") { AbsolutionHub.setMod(server.id, m.id, !isMod); menuFor = null }
                    MenuLine("💬 Message") { onStartDm(m.id); menuFor = null }
                    if (m.id != server.ownerId && (iAmOwner || !isMod)) MenuLine("🚫 Remove from ${server.name}", danger = true) { AbsolutionHub.kick(server.id, m.id); menuFor = null }
                }
            },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text("Close", color = AbsSky.TextMid) } }
        )
    }
}

@Composable
private fun RoleChip(role: AbsRole) {
    val (bg, label) = when (role) {
        AbsRole.OWNER -> AbsSky.Gold to "👑 Owner"
        AbsRole.MOD -> AbsSky.Violet to "🛡️ Mod"
        AbsRole.MEMBER -> AbsSky.TextLow to "Member"
    }
    Box(Modifier.clip(CircleShape).background(bg.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 4.dp)) {
        Text(label, color = bg, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
    }
}

// ============================================================================ small shared bits

@Composable
internal fun MenuLine(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        text, color = if (danger) AbsSky.Danger else AbsSky.Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 12.dp)
    )
}

@Composable
internal fun EmptyCard(emoji: String, title: String, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().absGlass().padding(22.dp)) {
        Text(emoji, fontSize = 34.sp)
        Spacer(Modifier.height(6.dp))
        Text(title, color = AbsSky.Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        Text(body, color = AbsSky.TextLow, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
internal fun Chip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) Brush.linearGradient(listOf(AbsSky.Pink, AbsSky.Violet)) else Brush.linearGradient(listOf(AbsSky.GlassStrong, AbsSky.Glass)))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) { Text(text, color = if (selected) Color.White else AbsSky.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

@Composable
internal fun AbsField(value: String, onChange: (String) -> Unit, label: String, tag: String, singleLine: Boolean = true, minHeight: Int = 0) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight.dp).testTag(tag)
    )
}

@Composable
internal fun AbsDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    onDelete: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AbsSky.Sheet,
        title = { Text(title, color = AbsSky.Ink, fontWeight = FontWeight.Black) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 520.dp)) {
                item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() } }
            }
        },
        confirmButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.testTag("abs_dialog_delete")) { Text("Delete", color = AbsSky.Danger, fontWeight = FontWeight.Bold) }
                }
                TextButton(enabled = confirmEnabled, onClick = onConfirm, modifier = Modifier.testTag("abs_dialog_confirm")) {
                    Text(confirm, color = if (confirmEnabled) AbsSky.Pink else AbsSky.TextLow, fontWeight = FontWeight.ExtraBold)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = AbsSky.TextMid) } }
    )
}
