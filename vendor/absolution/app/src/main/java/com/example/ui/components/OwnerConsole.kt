package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.core.telemetry.OwnerAccess
import com.example.core.telemetry.Telemetry
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val OcPink = Color(0xFFFF2E9A)
private val OcPinkSoft = Color(0xFFFF7AC1)
private val OcPlum = Color(0xFF5A0F33)
private val OcNight = Color(0xFF14040D)
private val OcGlass = Color(0x22FFFFFF)
private val OcText = Color(0xFFFCEAF3)
private val OcTextLow = Color(0xFFC79AB2)
private val OcGreen = Color(0xFF3DFFA8)
private val OcCyan = Color(0xFF2BE4FF)
private val OcRed = Color(0xFFFF4D6D)

/**
 * Settings footer: privacy disclosure + toggle, app version, and the hidden owner entry
 * (tap the version 7 times → passphrase → Owner Console).
 */
@Composable
fun MonitoringFooter(modifier: Modifier = Modifier) {
    val enabled by Telemetry.enabled.collectAsState()
    val unlocked by OwnerAccess.unlocked.collectAsState()
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var showUnlock by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = OcGlass,
            border = BorderStroke(0.6.dp, OcPink.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Privacy & diagnostics", color = OcText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Share usage stats & crash reports", color = OcTextLow, fontSize = 12.sp)
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { Telemetry.setEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = OcPink)
                    )
                }
                Text(
                    "Absolution collects usage stats (screens opened, AI usage, app version, device model) and crash reports, " +
                        "linked to your account name/email, so we can fix bugs and keep the app fast. Messages and memories are never collected. " +
                        "Turn this off anytime.",
                    color = OcTextLow,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }

        if (unlocked) {
            OutlinedButton(
                onClick = { showConsole = true },
                border = BorderStroke(1.dp, OcPink),
                modifier = Modifier.fillMaxWidth()
            ) { Text("👑  OWNER CONSOLE", color = OcPinkSoft, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp) }
        }

        Text(
            text = "Absolution v${Telemetry.versionLabel()} • Powered by MAGIN-X",
            color = OcTextLow.copy(alpha = 0.7f),
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    val now = System.currentTimeMillis()
                    taps = if (now - lastTap < 1500) taps + 1 else 1
                    lastTap = now
                    if (taps >= 7) {
                        taps = 0
                        if (OwnerAccess.unlocked.value) showConsole = true else showUnlock = true
                    }
                }
                .padding(8.dp)
        )
    }

    if (showUnlock) {
        OwnerUnlockDialog(
            onUnlocked = { showUnlock = false; showConsole = true },
            onDismiss = { showUnlock = false }
        )
    }
    if (showConsole) OwnerConsoleDialog(onDismiss = { showConsole = false })
}

@Composable
internal fun OwnerUnlockDialog(onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = OcNight,
        titleContentColor = OcText,
        textContentColor = OcTextLow,
        title = { Text("Owner access", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter the owner passphrase. It unlocks the Owner Console and the Absolution Director on this phone.", fontSize = 13.sp)
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; error = null },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    placeholder = { Text("passphrase", color = OcTextLow) },
                    colors = ocFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = OcRed, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && pass.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = OcPink),
                onClick = {
                    busy = true
                    scope.launch {
                        val err = OwnerAccess.login(pass)
                        busy = false
                        if (err == null) onUnlocked() else error = err
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(strokeWidth = 2.dp, color = Color.White, modifier = Modifier.size(16.dp))
                else Text("Unlock")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel", color = OcTextLow) } }
    )
}

private enum class OcTab(val label: String) { LIVE("Live"), USERS("Users"), CRASHES("Crashes"), REPORTS("Reports"), HANDLES("Handles"), CONTROL("Control"), BROADCAST("Broadcast") }

@Composable
fun OwnerConsoleDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<OwnerAccess.Overview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var tab by remember { mutableStateOf(OcTab.LIVE) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    val unlocked by OwnerAccess.unlocked.collectAsState()

    LaunchedEffect(refreshNonce) {
        while (isActive) {
            val r = OwnerAccess.overview()
            r.onSuccess { data = it; error = null }.onFailure { error = it.message }
            loading = false
            delay(10_000)
        }
    }
    LaunchedEffect(unlocked) { if (!unlocked) onDismiss() }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(OcNight, Color(0xFF240818), OcNight)))
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("OWNER CONSOLE", color = OcPink, fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 18.sp)
                        val d = data
                        Text(
                            if (d != null) "Live • updated ${OwnerAccess.relative(d.generatedAt)}" else if (loading) "Connecting…" else "Offline",
                            color = OcTextLow, fontSize = 11.sp
                        )
                    }
                    TextButton(onClick = { loading = true; refreshNonce++ }) { Text("↻", color = OcPinkSoft, fontSize = 20.sp) }
                    TextButton(onClick = onDismiss) { Text("✕", color = OcText, fontSize = 18.sp) }
                }
                // Tabs
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    OcTab.entries.forEach { t ->
                        val sel = t == tab
                        val badge = when (t) {
                            OcTab.LIVE -> data?.onlineNow?.takeIf { it > 0 }?.let { " $it" }
                            OcTab.CRASHES -> data?.crashes24h?.takeIf { it > 0 }?.let { " $it" }
                            else -> null
                        }
                        Surface(
                            onClick = { tab = t },
                            shape = RoundedCornerShape(50),
                            color = if (sel) OcPink else OcGlass,
                            border = BorderStroke(0.6.dp, OcPink.copy(alpha = if (sel) 1f else 0.4f))
                        ) {
                            Text(
                                t.label + (badge ?: ""),
                                color = if (sel) Color.White else OcText,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
                error?.let {
                    Text("⚠ $it", color = OcRed, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                val d = data
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        d == null && loading -> CircularProgressIndicator(color = OcPink, modifier = Modifier.align(Alignment.Center))
                        d == null -> Text("No data yet.", color = OcTextLow, modifier = Modifier.align(Alignment.Center))
                        else -> when (tab) {
                            OcTab.LIVE -> LiveTab(d)
                            OcTab.USERS -> UsersTab(d)
                            OcTab.CRASHES -> CrashesTab(d) {
                                scope.launch {
                                    OwnerAccess.clearCrashes().onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                                    refreshNonce++
                                }
                            }
                            OcTab.REPORTS -> ReportsTab()
                            OcTab.HANDLES -> HandlesTab()
                            OcTab.CONTROL -> ControlTab()
                            OcTab.BROADCAST -> BroadcastTab(d) { refreshNonce++ }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OwnerAccess.DASHBOARD_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        border = BorderStroke(1.dp, OcPink.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) { Text("Web dashboard", color = OcPinkSoft, fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = { OwnerAccess.lock(); onDismiss() },
                        border = BorderStroke(1.dp, OcTextLow.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f)
                    ) { Text("Lock console", color = OcTextLow, fontSize = 13.sp) }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(OcGlass)
            .border(0.6.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(value, color = accent, fontWeight = FontWeight.Black, fontSize = 22.sp)
        Text(label, color = OcTextLow, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = OcTextLow, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun LiveTab(d: OwnerAccess.Overview) {
    val online = remember(d) { d.users.filter { it.online } }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Online now", d.onlineNow.toString(), OcGreen, Modifier.weight(1f))
                    StatTile("Active today", d.activeToday.toString(), OcCyan, Modifier.weight(1f))
                    StatTile("Total users", d.totalUsers.toString(), OcPinkSoft, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("New today", d.newToday.toString(), OcPinkSoft, Modifier.weight(1f))
                    StatTile("NVIDIA calls today", d.nvidiaToday.toString(), OcGreen, Modifier.weight(1f))
                    StatTile("Ultra today", d.ultraToday.toString(), Color(0xFFFFB84D), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Signed-in accounts", d.signedInUsers.toString(), OcCyan, Modifier.weight(1f))
                    StatTile("Crashes (24 h)", d.crashes24h.toString(), if (d.crashes24h > 0) OcRed else OcGreen, Modifier.weight(1f))
                }
            }
        }
        item { SectionLabel("LAST 14 DAYS — ACTIVE (pink) / NEW (cyan)") }
        item { DailyChart(d.daily) }
        item { SectionLabel("ONLINE NOW (${online.size})") }
        if (online.isEmpty()) item { Text("Nobody online right now.", color = OcTextLow, fontSize = 13.sp) }
        items(online, key = { "on_" + it.uid }) { UserRow(it, expanded = false, onClick = {}) }
        if (d.topEvents.isNotEmpty()) {
            item { SectionLabel("TOP ACTIONS (7 DAYS)") }
            items(d.topEvents, key = { "ev_" + it.event }) { e ->
                val max = d.topEvents.maxOf { it.count }.coerceAtLeast(1)
                Column {
                    Row {
                        Text(e.event, color = OcText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(e.count.toString(), color = OcPinkSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        Modifier.fillMaxWidth(e.count.toFloat() / max).height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(listOf(OcPink, OcPinkSoft)))
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun DailyChart(days: List<OwnerAccess.DayStat>) {
    if (days.isEmpty()) return
    val max = (days.maxOfOrNull { maxOf(it.active, it.new) } ?: 0).coerceAtLeast(1)
    Column {
        Canvas(
            Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(12.dp)).background(OcGlass).padding(8.dp)
        ) {
            val slot = size.width / days.size
            val barW = slot * 0.34f
            days.forEachIndexed { i, day ->
                val x = i * slot + slot * 0.14f
                val ha = size.height * day.active / max
                val hn = size.height * day.new / max
                drawRoundRect(OcPink, Offset(x, size.height - ha), Size(barW, ha.coerceAtLeast(2f)), CornerRadius(4f, 4f))
                drawRoundRect(OcCyan, Offset(x + barW + slot * 0.04f, size.height - hn), Size(barW, hn.coerceAtLeast(2f)), CornerRadius(4f, 4f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            Text(days.first().day.drop(5), color = OcTextLow, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("today: ${days.last().active} active · ${days.last().new} new", color = OcTextLow, fontSize = 10.sp)
        }
    }
}

@Composable
private fun UserRow(u: OwnerAccess.AdminUser, expanded: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(OcGlass)
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                if (!u.avatar.isNullOrBlank()) {
                    AsyncImage(
                        model = u.avatar,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(OcPlum)
                    )
                } else {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(OcPlum), contentAlignment = Alignment.Center) {
                        Text((u.name.ifBlank { if (u.guest) "G" else "?" }).take(1).uppercase(), color = OcPinkSoft, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomEnd).size(11.dp).clip(CircleShape)
                        .background(if (u.online) OcGreen else Color(0xFF6B5560)).border(1.5.dp, OcNight, CircleShape)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    u.name.ifBlank { if (u.guest) "Guest" else "Unnamed" } + if (u.guest) "  · guest" else "",
                    color = OcText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(u.email.ifBlank { null }, u.device.ifBlank { null }).filterNotNull().joinToString(" · ").ifBlank { u.uid },
                    color = OcTextLow, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (u.online) "online" else OwnerAccess.relative(u.lastSeen), color = if (u.online) OcGreen else OcTextLow, fontSize = 11.sp)
                if (u.nvidiaToday > 0) Text("⚡ ${u.nvidiaToday}" + if (u.ultraToday > 0) " · U${u.ultraToday}" else "", color = OcPinkSoft, fontSize = 11.sp)
            }
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                InfoLine("App", u.version)
                InfoLine("Android", u.android)
                InfoLine("Sessions", u.sessions.toString())
                InfoLine("First seen", OwnerAccess.relative(u.firstSeen))
                InfoLine("Last screen", u.lastScreen.ifBlank { "—" })
                InfoLine("NVIDIA today", "${u.nvidiaToday} calls (${u.ultraToday} Ultra)")
                InfoLine("ID", u.uid)
            }
        }
    }
}

@Composable
private fun InfoLine(k: String, v: String) {
    Row {
        Text(k, color = OcTextLow, fontSize = 11.sp, modifier = Modifier.width(96.dp))
        Text(v, color = OcText, fontSize = 11.sp)
    }
}

@Composable
private fun UsersTab(d: OwnerAccess.Overview) {
    var query by remember { mutableStateOf("") }
    var expandedUid by remember { mutableStateOf<String?>(null) }
    var events by remember { mutableStateOf<List<OwnerAccess.UserEvent>>(emptyList()) }
    LaunchedEffect(expandedUid) {
        events = emptyList()
        val uid = expandedUid ?: return@LaunchedEffect
        OwnerAccess.userEvents(uid).onSuccess { events = it }
    }
    val list = remember(d, query) {
        val q = query.trim()
        if (q.isEmpty()) d.users else d.users.filter {
            it.name.contains(q, true) || it.email.contains(q, true) || it.device.contains(q, true) || it.uid.contains(q, true)
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search name, email, device…", color = OcTextLow) },
                colors = ocFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        item { SectionLabel("${list.size} USERS · newest activity first") }
        items(list, key = { it.uid }) { u ->
            Column {
                UserRow(u, expanded = expandedUid == u.uid) { expandedUid = if (expandedUid == u.uid) null else u.uid }
                if (expandedUid == u.uid && events.isNotEmpty()) {
                    Column(Modifier.padding(start = 12.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        events.take(25).forEach { e ->
                            Text(
                                "${OwnerAccess.relative(e.at)} · ${e.event}" + if (e.props.length > 2) "  ${e.props.take(80)}" else "",
                                color = OcTextLow, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun CrashesTab(d: OwnerAccess.Overview, onClear: () -> Unit) {
    var open by remember { mutableStateOf<Long?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("${d.crashes.size} RECENT CRASHES")
                Spacer(Modifier.weight(1f))
                if (d.crashes.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Clear all", color = OcRed, fontSize = 12.sp) }
            }
        }
        if (d.crashes.isEmpty()) item { Text("No crashes reported. 🎉", color = OcGreen, fontSize = 13.sp) }
        items(d.crashes, key = { it.id }) { c ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(OcGlass)
                    .border(0.6.dp, (if (c.fatal) OcRed else Color(0xFFFFB84D)).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .clickable { open = if (open == c.id) null else c.id }
                    .padding(10.dp)
            ) {
                Text(c.message.ifBlank { "Unknown crash" }, color = OcText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(
                    "${if (c.fatal) "FATAL" else "caught"} · ${OwnerAccess.relative(c.at)} · ${c.name.ifBlank { c.uid.take(10) }} · ${c.device} · Android ${c.android} · v${c.version}",
                    color = OcTextLow, fontSize = 10.sp
                )
                AnimatedVisibility(open == c.id) {
                    Text(
                        c.stack.take(4000),
                        color = OcPinkSoft, fontSize = 9.sp, fontFamily = FontFamily.Monospace, lineHeight = 11.sp,
                        modifier = Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState())
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = OcNight,
            title = { Text("Clear all crash reports?", color = OcText) },
            confirmButton = { TextButton(onClick = { confirm = false; onClear() }) { Text("Clear", color = OcRed) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = OcTextLow) } }
        )
    }
}

@Composable
private fun BroadcastTab(d: OwnerAccess.Overview, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var hours by remember { mutableIntStateOf(24) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { SectionLabel("SEND AN ANNOUNCEMENT TO EVERYONE") }
        item {
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(80) }, singleLine = true,
                placeholder = { Text("Title (e.g. New update!)", color = OcTextLow) },
                colors = ocFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            OutlinedTextField(
                value = body, onValueChange = { body = it.take(600) }, minLines = 3,
                placeholder = { Text("Message everyone will see as a banner", color = OcTextLow) },
                colors = ocFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show for", color = OcTextLow, fontSize = 12.sp)
                listOf(6 to "6 h", 24 to "1 day", 72 to "3 days", 0 to "Until ended").forEach { (h, label) ->
                    Surface(
                        onClick = { hours = h },
                        shape = RoundedCornerShape(50),
                        color = if (hours == h) OcPink else OcGlass
                    ) { Text(label, color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) }
                }
            }
        }
        item {
            Button(
                enabled = !busy && title.isNotBlank() && body.isNotBlank(),
                onClick = { confirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = OcPink),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Sending…" else "📣  Broadcast to everyone", fontWeight = FontWeight.Bold) }
        }
        item { Text("Posting a new one replaces the current banner. Each phone shows it once.", color = OcTextLow, fontSize = 11.sp) }
        item { SectionLabel("HISTORY") }
        if (d.announcements.isEmpty()) item { Text("Nothing sent yet.", color = OcTextLow, fontSize = 13.sp) }
        items(d.announcements, key = { "a_" + it.id }) { a ->
            val live = a.active && (a.expiresAt == 0L || a.expiresAt > System.currentTimeMillis())
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(OcGlass).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a.title, color = OcText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(a.body, color = OcTextLow, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text((if (live) "LIVE · " else "ended · ") + OwnerAccess.relative(a.createdAt), color = if (live) OcGreen else OcTextLow, fontSize = 10.sp)
                }
                if (live) TextButton(onClick = {
                    scope.launch {
                        OwnerAccess.endAnnouncement(a.id).onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                        onChanged()
                    }
                }) { Text("End", color = OcRed) }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = OcNight,
            title = { Text("Send to everyone?", color = OcText) },
            text = { Text("\"$title\" will appear as a banner on every phone running Absolution.", color = OcTextLow) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    busy = true
                    scope.launch {
                        OwnerAccess.announce(title.trim(), body.trim(), hours)
                            .onSuccess {
                                Toast.makeText(context, "Broadcast sent", Toast.LENGTH_SHORT).show()
                                title = ""; body = ""
                            }
                            .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                        busy = false
                        onChanged()
                    }
                }) { Text("Send", color = OcPink, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = OcTextLow) } }
        )
    }
}

@Composable
private fun ocFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = OcText,
    unfocusedTextColor = OcText,
    focusedBorderColor = OcPink,
    unfocusedBorderColor = OcPink.copy(alpha = 0.35f),
    cursorColor = OcPink,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent
)
