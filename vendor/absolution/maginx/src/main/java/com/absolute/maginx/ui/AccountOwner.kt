package com.absolute.maginx.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.absolute.maginx.MxViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

// =========================================================================== Settings: account

/** Top of Settings: avatar + name, and "Continue with Google" when signed out. */
@Composable
fun AccountHeader(vm: MxViewModel) {
    val ctx = LocalContext.current
    val acc = vm.account
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val name = acc?.name?.ifBlank { null } ?: vm.aboutName.ifBlank { "You" }
        Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF6E56CF)), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            if (acc != null && acc.picture.startsWith("https://")) {
                AsyncImage(acc.picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(name, color = Mx.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (acc != null) {
            Text(acc.email, color = Mx.Sub, fontSize = 13.sp)
            Text(
                vm.syncLabel.ifBlank { "Chats saved to your account" } + if (vm.cloudChatCount >= 0) " · ${vm.cloudChatCount} in cloud" else "",
                color = Mx.Faint, fontSize = 12.sp
            )
        } else {
            Text("Free · chats on this phone only", color = Mx.Sub, fontSize = 13.sp)
            if (vm.cloudReady) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White)
                        .clickable(enabled = !vm.signingIn) { ctx.findActivity()?.let { vm.signInWithGoogle(it) } }
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (vm.signingIn) CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.AccountCircle, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (vm.signingIn) "Signing in…" else "Continue with Google", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
                var emailOpen by remember { mutableStateOf(false) }
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Mx.Pill)
                        .clickable(enabled = !vm.signingIn) { emailOpen = true }
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Lock, null, tint = Mx.Text, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Use a MAGIN X account", color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                if (emailOpen) EmailSignInDialog(vm) { emailOpen = false }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Save your chats to your account, and get them back on any phone.",
                    color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
    }
}

/** "Account" group in Settings (only when signed in). */
@Composable
fun AccountGroup(vm: MxViewModel) {
    if (vm.account == null) return
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmOut by remember { mutableStateOf(false) }
    SectionLabel("Account")
    Group {
        ListRow(Icons.Outlined.CloudSync, if (vm.syncing) "Syncing…" else "Sync chats now", vm.syncLabel.ifBlank { "Chats sync automatically" }, chevron = false) { vm.syncNow() }
        RowDivider()
        if (vm.emailAccount) {
            var pwOpen by remember { mutableStateOf(false) }
            ListRow(Icons.Outlined.Lock, "Change password", "For your MAGIN X account", chevron = false) { pwOpen = true }
            RowDivider()
            if (pwOpen) PasswordDialog(vm) { pwOpen = false }
        }
        ListRow(Icons.AutoMirrored.Outlined.Logout, "Sign out", "Chats stay on this phone and in your account", chevron = false) { confirmOut = true }
        RowDivider()
        ListRow(Icons.Outlined.Delete, "Delete account", "Removes your account and every chat saved in the cloud", titleColor = Mx.Danger, chevron = false) { confirmDelete = true }
    }
    if (confirmOut) {
        AlertDialog(
            onDismissRequest = { confirmOut = false }, containerColor = Mx.Surface2,
            title = { Text("Sign out?", color = Mx.Text) },
            text = { Text("Your chats stay on this phone. Sign in again any time to sync.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.signOut(); confirmOut = false }) { Text("Sign out") } },
            dismissButton = { TextButton(onClick = { confirmOut = false }) { Text("Cancel") } }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false }, containerColor = Mx.Surface2,
            title = { Text("Delete your MAGIN X account?", color = Mx.Text) },
            text = { Text("Every chat saved in your account is deleted from the cloud. Chats on this phone are not touched. This can't be undone.", color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.deleteAccount(); confirmDelete = false }) { Text("Delete", color = Mx.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

/** MAGIN X account: sign in or create one with email + password (managed in the Owner Console). */
@Composable
fun EmailSignInDialog(vm: MxViewModel, onClose: () -> Unit) {
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!vm.signingIn) onClose() }, containerColor = Mx.Surface2,
        title = { Text(if (register) "Create a MAGIN X account" else "Sign in to MAGIN X", color = Mx.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (register) MxField(name, { name = it }, "Your name")
                MxField(email, { email = it.trim() }, "Email")
                MxField(pw, { pw = it }, "Password (8+ characters)", password = true)
                err?.let { Text(it, color = Mx.Danger, fontSize = 13.sp) }
                Text(
                    if (register) "Already have an account? Sign in" else "New here? Create an account",
                    color = Mx.Blue, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { register = !register; err = null }.padding(vertical = 6.dp)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !vm.signingIn, onClick = {
                err = null
                vm.signInWithEmail(email, pw, register, name) { e -> if (e == null) onClose() else err = e }
            }) { Text(if (vm.signingIn) "Please wait…" else if (register) "Create account" else "Sign in") }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !vm.signingIn) { Text("Cancel") } }
    )
}

@Composable
private fun PasswordDialog(vm: MxViewModel, onClose: () -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Mx.Surface2,
        title = { Text("Change password", color = Mx.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MxField(old, { old = it }, "Current password", password = true)
                MxField(new, { new = it }, "New password (8+ characters)", password = true)
                err?.let { Text(it, color = Mx.Danger, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true; err = null
                vm.changePassword(old, new) { e -> busy = false; if (e == null) { vm.toast = "Password changed."; onClose() } else err = e }
            }) { Text(if (busy) "Saving…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

// =========================================================================== Announcement + report

@Composable
fun AnnouncementDialog(vm: MxViewModel) {
    val a = vm.announcement ?: return
    val u = vm.availableUpdate?.takeIf { a.update != null }
    if (u == null) {
        AlertDialog(
            onDismissRequest = { vm.dismissAnnouncement() }, containerColor = Mx.Surface2,
            icon = { Icon(Icons.Outlined.Campaign, null, tint = Mx.Text) },
            title = { Text(a.title, color = Mx.Text) },
            text = { Text(a.body, color = Mx.Sub) },
            confirmButton = { TextButton(onClick = { vm.dismissAnnouncement() }) { Text("Got it") } }
        )
        return
    }
    UpdateDialog(vm, a.title, a.body, onClose = { vm.dismissAnnouncement() })
}

/** "New version" announcement: Install downloads the APK, checks it and opens Android's installer. */
@Composable
fun UpdateDialog(vm: MxViewModel, title: String, body: String, onClose: () -> Unit) {
    val u = vm.availableUpdate ?: return
    val p = vm.updateProgress
    AlertDialog(
        onDismissRequest = { if (p == null) onClose() }, containerColor = Mx.Surface2,
        icon = { Icon(Icons.Outlined.SystemUpdate, null, tint = Mx.Text) },
        title = { Text(title.ifBlank { "MAGIN X ${u.version} is here" }, color = Mx.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (body.isNotBlank()) Text(body, color = Mx.Sub)
                Text(
                    "${u.version} · build ${u.build} · ${"%.1f".format(u.size / 1e6)} MB · your chats and settings stay",
                    color = Mx.Faint, fontSize = 12.sp
                )
                if (p != null) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = Mx.Blue, trackColor = Mx.Pill)
                    Text("Downloading ${(p * 100).toInt()}%", color = Mx.Sub, fontSize = 13.sp)
                }
                vm.updateError?.let { Text(it, color = Mx.Danger, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = p == null, onClick = { vm.installUpdate() }) {
                Text(if (p != null) "Downloading…" else if (vm.updateError != null) "Try again" else "Install update")
            }
        },
        dismissButton = {
            TextButton(onClick = { if (p != null) vm.cancelUpdate() else onClose() }) { Text(if (p != null) "Cancel" else "Later") }
        }
    )
}

/** Settings row while a newer build is announced (also after "Later"). */
@Composable
fun UpdateRow(vm: MxViewModel) {
    val u = vm.availableUpdate ?: return
    var open by remember { mutableStateOf(false) }
    SectionLabel("Update")
    Group {
        ListRow(
            Icons.Outlined.SystemUpdate, "Install MAGIN X ${u.version}",
            vm.updateProgress?.let { "Downloading ${(it * 100).toInt()}%" } ?: "A new version is ready · tap to install",
            chevron = false
        ) { open = true }
    }
    if (open) UpdateDialog(vm, "MAGIN X ${u.version}", "", onClose = { open = false })
}

private val reportReasons = listOf("Harmful or unsafe", "Hateful or harassing", "Sexual content", "Wrong or misleading", "Something else")

@Composable
fun ReportDialog(onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var picked by remember { mutableStateOf(reportReasons[0]) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Mx.Surface2,
        title = { Text("Report this reply", color = Mx.Text) },
        text = {
            Column {
                Text("The reply and your question are sent to the MAGIN X team for review.", color = Mx.Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                reportReasons.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { picked = r }
                            .background(if (picked == r) Mx.Pill else Color.Transparent).padding(horizontal = 12.dp, vertical = 10.dp)
                    ) { Text(r, color = Mx.Text, fontSize = 15.sp) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSend(picked); onDismiss() }) { Text("Report", color = Mx.Danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// =========================================================================== Owner console

@Composable
fun OwnerUnlockDialog(vm: MxViewModel, onDismiss: () -> Unit, onOk: () -> Unit) {
    var pass by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Mx.Surface2,
        icon = { Icon(Icons.Outlined.Lock, null, tint = Mx.Text) },
        title = { Text("Owner console", color = Mx.Text) },
        text = {
            Column {
                Text("Enter the owner passphrase (same as the Absolution owner dashboard).", color = Mx.Sub, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                MxField(pass, { pass = it }, "Passphrase")
                vm.ownerError?.let { Text(it, color = Mx.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.ownerUnlock(pass) { onOk() } }, enabled = !vm.ownerBusy) {
                Text(if (vm.ownerBusy) "Checking…" else "Unlock")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private val isoIn = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }

/** "2026-12-04T10:00:00.123+00:00" -> "5 min ago". */
internal fun ago(iso: String?): String {
    if (iso.isNullOrBlank() || iso.length < 19) return "—"
    val t = runCatching { isoIn.parse(iso.take(19))?.time }.getOrNull() ?: return "—"
    val s = ((System.currentTimeMillis() - t) / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        else -> "${s / 86400} d ago"
    }
}

private fun JSONObject.arr(name: String): List<JSONObject> {
    val a = optJSONArray(name) ?: JSONArray()
    return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
}

@Composable
fun OwnerScreen(vm: MxViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.ownerRefresh() }
    val d = vm.ownerData
    Column(Modifier.fillMaxSize().background(Mx.Bg)) {
        PageBar("Owner console", onBack) {
            if (vm.ownerBusy) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), color = Mx.Text, strokeWidth = 2.dp)
            RoundIcon(Icons.Outlined.Refresh, "Refresh", { vm.ownerRefresh() })
            Spacer(Modifier.width(6.dp))
            RoundIcon(Icons.Outlined.Lock, "Lock", { vm.ownerLock(); onBack() })
        }
        if (vm.ownerToken == null) {
            Text(vm.ownerError ?: "Locked.", color = Mx.Sub, modifier = Modifier.padding(24.dp))
            return@Column
        }
        if (d == null) {
            Text(vm.ownerError ?: "Loading…", color = Mx.Sub, modifier = Modifier.padding(24.dp))
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            // ---- numbers
            val stats = listOf(
                "Online now" to d.optString("online_now"), "Active today" to d.optString("active_today"),
                "New today" to d.optString("new_today"), "Installs" to d.optString("installs"),
                "Google accounts" to d.optString("accounts"), "Messages today" to d.optString("msgs_today"),
                "Messages total" to d.optString("msgs_total"), "Synced chats" to d.optString("synced_chats"),
                "Cloud size" to d.optString("synced_mb") + " MB", "Open reports" to d.optString("open_reports")
            )
            stats.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (k, v) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Mx.Surface).padding(12.dp)) {
                            Text(v, color = Mx.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Text(k, color = Mx.Sub, fontSize = 12.sp)
                        }
                    }
                }
            }

            // ---- models & priority: every engine MAGIN X can answer with, in the order Auto tries them
            SectionLabel("Models · how MAGIN X picks")
            Column(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Mx.Surface).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.absolute.maginx.ai.Gateways.every().forEachIndexed { idx, g ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${idx + 1}", color = Mx.Brand, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, modifier = Modifier.width(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.label, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (g.keyName == null) "no key needed" else "key: ${g.keyName}" + if (g.models.isNotEmpty()) " · ${g.models.first()}" else "",
                                color = Mx.Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    "How they are chosen: the first two lanes start at the same instant and the fastest full answer wins - a sleeping engine no longer burns the hedge. Hedges: quick 1.1 s · normal 2.2 s · deep 6 s. A lane silent for 6.5 s is cut and the next engine goes. 9Router answers first once you set it up; MAGIN X cloud whenever it is switched on.",
                    color = Mx.Sub, fontSize = 12.sp, lineHeight = 17.sp
                )
            }

            // ---- 14 days
            SectionLabel("Daily active users · 14 days")
            val days = d.arr("daily")
            val max = (days.maxOfOrNull { it.optInt("active") } ?: 0).coerceAtLeast(1)
            Row(
                Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp)).background(Mx.Surface).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom
            ) {
                days.forEach { day ->
                    val n = day.optInt("active")
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$n", color = Mx.Faint, fontSize = 9.sp)
                        Box(Modifier.fillMaxWidth().fillMaxHeight((n.toFloat() / max).coerceIn(0.03f, 0.8f)).clip(RoundedCornerShape(4.dp)).background(Mx.Blue))
                    }
                }
            }

            // ---- announcement
            SectionLabel("Announcement to every MAGIN X user")
            OwnerAnnounceCard(vm, d)

            // ---- reports
            val reports = d.arr("reports")
            SectionLabel("Reports (${reports.count { !it.optBoolean("done") }} open)")
            Group {
                if (reports.isEmpty()) Text("No reports yet.", color = Mx.Sub, modifier = Modifier.padding(16.dp))
                reports.forEachIndexed { i, r ->
                    if (i > 0) RowDivider()
                    OwnerReportRow(r) { vm.ownerReportDone(r.optLong("id")) }
                }
            }

            // ---- personas
            val personas = d.arr("personas")
            if (personas.isNotEmpty()) {
                SectionLabel("Favourite personalities (30 days)")
                Group {
                    personas.forEachIndexed { i, p ->
                        if (i > 0) RowDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(p.optString("persona"), color = Mx.Text, modifier = Modifier.weight(1f))
                            Text(p.optString("n"), color = Mx.Sub)
                        }
                    }
                }
            }

            // ---- accounts
            val accounts = d.arr("accounts_list")
            SectionLabel("Google accounts (${accounts.size})")
            Group {
                if (accounts.isEmpty()) Text("Nobody has signed in yet.", color = Mx.Sub, modifier = Modifier.padding(16.dp))
                accounts.forEachIndexed { i, a ->
                    if (i > 0) RowDivider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF6E56CF)), contentAlignment = Alignment.Center) {
                            Text(a.optString("name").ifBlank { a.optString("email") }.take(1).uppercase(), color = Color.White)
                            val pic = a.optString("picture")
                            if (pic.startsWith("https://")) AsyncImage(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.optString("name").ifBlank { "—" }, color = Mx.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.optString("email"), color = Mx.Sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${a.optInt("chats")} chats", color = Mx.Text, fontSize = 13.sp)
                            Text(ago(a.optString("last_seen")), color = Mx.Faint, fontSize = 11.sp)
                        }
                    }
                }
            }

            // ---- devices
            val installs = d.arr("installs_list")
            SectionLabel("Devices (${installs.size})")
            Group {
                installs.forEachIndexed { i, x ->
                    if (i > 0) RowDivider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(if (x.optBoolean("online")) Color(0xFF3DDC84) else Mx.Line))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(x.optString("device").ifBlank { "Unknown phone" }, color = Mx.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf("Android " + x.optString("android"), x.optString("version"), x.optString("locale"), x.optString("persona"),
                                    x.optString("email").takeIf { it.isNotBlank() && it != "null" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                                color = Mx.Sub, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${x.optInt("msgs_total")} msgs", color = Mx.Text, fontSize = 13.sp)
                            Text(ago(x.optString("last_seen")), color = Mx.Faint, fontSize = 11.sp)
                        }
                    }
                }
            }
            Text(
                "Privacy: the console shows counts, devices and accounts only. Nobody's chat content is visible here.",
                color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(20.dp)
            )
        }
    }
}

@Composable
private fun OwnerAnnounceCard(vm: MxViewModel, d: JSONObject) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var hours by remember { mutableIntStateOf(72) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(12.dp)) {
        val live = d.arr("announcements").firstOrNull { it.optBoolean("active") }
        if (live != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Insights, null, tint = Color(0xFF3DDC84), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Live: " + live.optString("title"), color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(live.optString("body"), color = Mx.Sub, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = { vm.ownerEndAnnouncement(live.optLong("id")) }) { Text("End", color = Mx.Danger) }
            }
            Spacer(Modifier.height(8.dp))
        }
        MxField(title, { title = it }, "Title")
        Spacer(Modifier.height(6.dp))
        MxField(body, { body = it }, "Message", minLines = 3)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(24 to "1 day", 72 to "3 days", 168 to "1 week", 0 to "Until I end it").forEach { (h, label) ->
                Chip(label, selected = hours == h) { hours = h }
            }
        }
        var isUpdate by remember { mutableStateOf(false) }
        ToggleRow(Icons.Outlined.SystemUpdate, "New version announcement", "Adds an Install button with the latest published build", isUpdate) { isUpdate = it }
        Spacer(Modifier.height(8.dp))
        Text(
            "Send to everyone", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (title.isNotBlank() && body.isNotBlank()) Color.White else Mx.Pill)
                .clickable(enabled = title.isNotBlank() && body.isNotBlank()) { vm.ownerAnnounce(title, body, hours, isUpdate); title = ""; body = ""; isUpdate = false }
                .padding(vertical = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun OwnerReportRow(r: JSONObject, onDone: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val done = r.optBoolean("done")
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (done) "✓ " else "● ") + r.optString("body").lineSequence().firstOrNull().orEmpty().removePrefix("Reason: "),
                color = if (done) Mx.Faint else Mx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f)
            )
            Text(ago(r.optString("at")), color = Mx.Faint, fontSize = 11.sp)
        }
        val who = r.optString("email").takeIf { it.isNotBlank() && it != "null" } ?: "anonymous"
        Text("$who · ${r.optString("version")}", color = Mx.Sub, fontSize = 12.sp)
        if (open) {
            Spacer(Modifier.height(6.dp))
            Text(r.optString("body"), color = Mx.Sub, fontSize = 13.sp)
            if (!done) TextButton(onClick = onDone) { Text("Mark as done") }
        }
    }
}
