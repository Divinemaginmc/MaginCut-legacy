package com.example.engine.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.engine.anim.AnimationEngine
import com.example.engine.anim.AnimTier
import com.example.engine.anim.RefreshPref
import com.example.engine.cinema.FilmStore
import com.example.engine.identity.AccountDeletion
import com.example.engine.ops.RemoteConfig
import com.example.engine.ops.Reports
import kotlinx.coroutines.launch

/**
 * ⚑ LANDMARK Settings engine · "Help, privacy & data" page (v-2:2): Report a problem (→ Owner Console),
 * Media & Data (Data Saver, strip location), Smoothness (refresh rate + quality), Reminders (exact alarms),
 * Film download, Updates, and Delete account. Plain page names; everything in one place.
 */
@Composable
fun EssentialsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val dataSaver by MediaPrefs.dataSaverFlow.collectAsState()
    val strip by MediaPrefs.stripLocationFlow.collectAsState()
    val refresh by AnimationEngine.refreshPref.collectAsState()
    val tierPref by AnimationEngine.tierPref.collectAsState()
    val film by FilmStore.state.collectAsState()
    val filmProgress by FilmStore.progress.collectAsState()
    val cfg by RemoteConfig.values.collectAsState()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ── Report a problem
        Section("Report a problem") {
            var text by remember { mutableStateOf("") }
            var status by remember { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(2000) },
                placeholder = { Text("What went wrong? (your phone model and app version are added)") },
                modifier = Modifier.fillMaxWidth().testTag("report_problem_text"), minLines = 3
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = !busy && text.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        val err = Reports.submit(Reports.Kind.PROBLEM, "settings", text)
                        busy = false
                        status = err ?: "Sent. Thank you!"
                        if (err == null) text = ""
                    }
                }, modifier = Modifier.testTag("report_problem_send")) { Text(if (busy) "Sending…" else "Send report") }
                status?.let { Text(it, color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp)) }
            }
        }

        // ── Media & Data
        Section("Media & Data") {
            ToggleRow("Data Saver", "Small GIFs, still tiles until tapped, nothing pre-loaded. Off = everything normal.", dataSaver, "toggle_data_saver") {
                MediaPrefs.setDataSaver(context, it)
            }
            ToggleRow("Remove location from photos I share", "GPS and XMP are stripped before upload. Recommended.", strip, "toggle_strip_location") {
                MediaPrefs.setStripLocation(context, it)
            }
            Text("Videos never play by themselves: tap ▶ to play.", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }

        // ── Smoothness
        Section("Smoothness") {
            Text("Screen refresh rate", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Chips(RefreshPref.entries.map { it.label + if (it == RefreshPref.AUTO) "" else " Hz" }, RefreshPref.entries.indexOf(refresh)) {
                AnimationEngine.setRefreshPref(RefreshPref.entries[it])
            }
            Text("Quality (Auto lowers effects when the phone is warm or lagging)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val tiers = listOf<AnimTier?>(null) + AnimTier.entries
            Chips(tiers.map { it?.label ?: "Auto" }, tiers.indexOf(tierPref)) { AnimationEngine.setTierPref(tiers[it]) }
            Text("Now: ${AnimationEngine.tier.collectAsState().value.label}", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }

        // ── Reminders
        Section("Reminders") {
            val exact = remember { com.example.engine.planner.ReminderScheduler.canExact(context) }
            Text(
                if (exact) "Reminders ring on time, even with the app closed. ✓"
                else "Reminders may be a few minutes late. Allow \"Alarms & reminders\" so they ring on time.",
                fontSize = 13.sp
            )
            if (!exact && Build.VERSION.SDK_INT >= 31) OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text("Allow exact alarms") }
        }

        // ── Film
        Section("The ABSOLUTION film") {
            Text(
                when (film) {
                    FilmStore.State.READY -> "Downloaded ✓ (plays from Help → Watch trailer)"
                    FilmStore.State.DOWNLOADING -> "Downloading… ${(filmProgress * 100).toInt()}%"
                    FilmStore.State.FAILED -> "Download paused. It retries on Wi-Fi; the real-time trailer plays meanwhile."
                    FilmStore.State.MISSING -> "Not downloaded yet (76 MB, Wi-Fi only). The real-time trailer plays meanwhile."
                }, fontSize = 13.sp
            )
            if (film == FilmStore.State.MISSING || film == FilmStore.State.FAILED) OutlinedButton(onClick = { FilmStore.ensure(context, anyNetwork = true) }) {
                Text("Download now (uses mobile data if not on Wi-Fi)")
            }
        }

        // ── Updates
        Section("Updates") {
            val latest = cfg.optJSONObject("app.latest")
            val code = latest?.optInt("code", 0) ?: 0
            Text("This app: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", fontSize = 13.sp)
            if (code > BuildConfig.VERSION_CODE) {
                Text("New version: ${latest?.optString("name").orEmpty()}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                latest?.optString("notes")?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 12.sp, color = cs.onSurfaceVariant) }
                Button(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(latest?.optString("url"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, modifier = Modifier.testTag("update_open")) { Text("Get the update") }
            } else Text("You're up to date ✓", color = cs.onSurfaceVariant, fontSize = 12.sp)
            TextButton(onClick = { scope.launch { RemoteConfig.refreshNow(context) } }) { Text("Check now") }
        }

        // ── Delete account
        Section("Delete account") {
            Text("Deletes your account, server data (stats, progress, MAGIN-X memory backup) and everything on this phone. This can't be undone.", fontSize = 12.sp, color = cs.onSurfaceVariant)
            DeleteAccountButton()
        }
    }
}

/** Reusable (also shown under Settings → Account): type DELETE to confirm. */
@Composable
fun DeleteAccountButton() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    OutlinedButton(
        onClick = { open = true; typed = ""; msg = null },
        border = BorderStroke(1.dp, Color(0xFFFF4D6D).copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().testTag("delete_account_button")
    ) { Text("Delete account…", color = Color(0xFFFF4D6D), fontWeight = FontWeight.Bold) }
    if (open) AlertDialog(
        onDismissRequest = { if (!busy) open = false },
        title = { Text("Delete your account?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Everything goes: account, server data and this phone's data. Type DELETE to confirm.")
                OutlinedTextField(value = typed, onValueChange = { typed = it.take(10) }, singleLine = true, modifier = Modifier.testTag("delete_account_confirm"))
                msg?.let { Text(it, color = Color(0xFFFF4D6D), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && typed.trim() == "DELETE",
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF4D6D)),
                onClick = {
                    busy = true
                    scope.launch {
                        when (val r = AccountDeletion.deleteEverything(context)) {
                            AccountDeletion.Result.Done -> Unit // app data cleared; Android closes the app
                            is AccountDeletion.Result.NeedsRecentLogin -> msg = r.message
                            is AccountDeletion.Result.Failed -> msg = r.message
                        }
                        busy = false
                    }
                }
            ) { Text(if (busy) "Deleting…" else "Delete forever") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { open = false }) { Text("Cancel") } }
    )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        content()
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun Chips(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, l ->
            val on = i == selected
            OutlinedButton(
                onClick = { onPick(i) },
                colors = if (on) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)) else ButtonDefaults.outlinedButtonColors(),
                modifier = Modifier.weight(1f)
            ) { Text(l, fontSize = 11.sp, maxLines = 1) }
        }
    }
}
