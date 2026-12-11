package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.core.telemetry.OwnerAccess
import com.example.engine.ops.RemoteConfig
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val V22Pink = Color(0xFFFF2E9A)
private val V22Text = Color(0xFFF4E9F0)
private val V22Low = Color(0xFFB59AAA)
private val V22Glass = Color(0x1AFFFFFF)

/**
 * ⚑ LANDMARK Ops engine · Owner Console v-2:2 tabs: **Reports** (Report a problem + Lounge reports,
 * with Lounge time-out 1 h / 24 h / ban / remove note) and **Control** (remote switches, no update needed).
 */
@Composable
internal fun ReportsTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<OwnerAccess.AdminReport>>(emptyList()) }
    var nonce by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(nonce) { OwnerAccess.reports().onSuccess { items = it; err = null }.onFailure { err = it.message } }
    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()
    fun moderate(uid: String, hours: Long) = scope.launch {
        RemoteConfig.refreshNow(context)
        val cur = RemoteConfig.obj("lounge.timeouts")?.let { JSONObject(it.toString()) } ?: JSONObject()
        val now = System.currentTimeMillis()
        // drop expired entries, then add this one
        cur.keys().asSequence().toList().forEach { k -> if (cur.optLong(k) < now) cur.remove(k) }
        cur.put(uid, if (hours <= 0) now + 3650L * 24 * 3_600_000 else now + hours * 3_600_000)
        OwnerAccess.setSwitch("lounge.timeouts", cur).onSuccess { toast("Done"); RemoteConfig.refreshNow(context) }.onFailure { toast(it.message ?: "Failed") }
    }
    fun removeNote(id: String) = scope.launch {
        RemoteConfig.refreshNow(context)
        val arr = RemoteConfig.values.value.optJSONArray("lounge.removed")?.let { JSONArray(it.toString()) } ?: JSONArray()
        arr.put(id)
        val trimmed = JSONArray().apply { for (i in maxOf(0, arr.length() - 200) until arr.length()) put(arr.get(i)) }
        OwnerAccess.setSwitch("lounge.removed", trimmed).onSuccess { toast("Removed for everyone") }.onFailure { toast(it.message ?: "Failed") }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        err?.let { Text("⚠ $it", color = Color(0xFFFF5470), fontSize = 12.sp) }
        if (items.isEmpty()) Text("No reports yet.", color = V22Low, fontSize = 13.sp)
        items.forEach { r ->
            Column(
                Modifier.fillMaxWidth().background(V22Glass, RoundedCornerShape(14.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (r.kind == "problem") "🛠 Problem" else "⚑ ${r.kind.replaceFirstChar { it.uppercase() }}") + if (r.open) "" else " · done",
                        color = if (r.open) V22Pink else V22Low, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f)
                    )
                    Text(OwnerAccess.relative(r.at), color = V22Low, fontSize = 11.sp)
                }
                if (r.body.isNotBlank()) Text(r.body, color = V22Text, fontSize = 13.sp)
                if (r.target.isNotBlank()) Text(r.target, color = V22Low, fontSize = 11.sp)
                Text("${r.version} · ${r.device}".trim(' ', '·'), color = V22Low, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val uid = Regex("uid:(\\S+)").find(r.target)?.groupValues?.get(1)
                    val note = Regex("vn:(\\S+)").find(r.target)?.groupValues?.get(1)
                    if (r.kind == "lounge" && uid != null) {
                        SmallBtn("1 h") { moderate(uid, 1) }
                        SmallBtn("24 h") { moderate(uid, 24) }
                        SmallBtn("Ban") { moderate(uid, 0) }
                        if (note != null) SmallBtn("Remove") { removeNote(note) }
                    }
                    if (r.open) SmallBtn("✓ Done") { scope.launch { OwnerAccess.reportDone(r.id); nonce++ } }
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}

/** v-2:4 · Every claimed @handle (newest first), search, and Release for squatting / impersonation. */
@Composable
internal fun HandlesTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<OwnerAccess.AdminHandle>>(emptyList()) }
    var total by remember { mutableIntStateOf(0) }
    var nonce by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(nonce, query) {
        kotlinx.coroutines.delay(300)
        OwnerAccess.handles(query.trim()).onSuccess { items = it.first; total = it.second; err = null }.onFailure { err = it.message }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.OutlinedTextField(
            value = query, onValueChange = { query = it.take(20) }, singleLine = true,
            label = { Text("Search @handles", fontSize = 12.sp) },
            modifier = Modifier.fillMaxWidth().testTag("oc_handles_search")
        )
        Text("$total handles claimed · names unused for 180 days free up on their own", color = V22Low, fontSize = 11.sp)
        err?.let { Text("⚠ $it", color = Color(0xFFFF5470), fontSize = 12.sp) }
        if (items.isEmpty() && err == null) Text("No handles yet.", color = V22Low, fontSize = 13.sp)
        items.forEach { h ->
            Row(
                Modifier.fillMaxWidth().background(V22Glass, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("@${h.handle}", color = V22Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "claimed ${OwnerAccess.relative(h.claimed)} · seen ${OwnerAccess.relative(h.seen)}" + if (h.chat.isNotBlank()) " · ${h.chat.take(18)}" else "",
                        color = V22Low, fontSize = 10.sp
                    )
                }
                SmallBtn("Release") {
                    scope.launch {
                        OwnerAccess.releaseHandle(h.handle)
                            .onSuccess { Toast.makeText(context, if (it) "@${h.handle} released" else "Already free", Toast.LENGTH_SHORT).show(); nonce++ }
                            .onFailure { Toast.makeText(context, it.message ?: "Failed", Toast.LENGTH_SHORT).show() }
                    }
                }
            }
        }
        Spacer(Modifier.padding(8.dp))
    }
}

@Composable
private fun SmallBtn(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, border = BorderStroke(1.dp, V22Pink.copy(alpha = 0.5f))) { Text(label, color = V22Text, fontSize = 11.sp) }
}

/** Remote switches: flip a provider / feature for every phone without an update. */
@Composable
internal fun ControlTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by RemoteConfig.values.collectAsState()
    LaunchedEffect(Unit) { RemoteConfig.refreshNow(context) }
    val switches = listOf(
        "gif.klipy" to "GIFs: KLIPY",
        "gif.giphy" to "GIFs: GIPHY",
        "gif.imgflip" to "Memes: Imgflip",
        "ai.groq" to "Groq (voices + AI)",
        "feature.lounge" to "Hangout Lounge",
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Changes reach every phone within 10 minutes (or at next start).", color = V22Low, fontSize = 12.sp)
        switches.forEach { (k, label) ->
            val on = if (cfg.has(k) && !cfg.isNull(k)) cfg.optBoolean(k, true) else true
            Row(
                Modifier.fillMaxWidth().background(V22Glass, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, color = V22Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = { v ->
                    scope.launch {
                        OwnerAccess.setSwitch(k, if (v) null else false)
                            .onSuccess { RemoteConfig.refreshNow(context) }
                            .onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
                    }
                }, modifier = Modifier.testTag("oc_switch_$k"))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    val slow = RemoteConfig.long("lounge.slow_ms", 4000L)
                    val next = if (slow >= 15_000L) null else (slow * 2).coerceAtLeast(8_000L)
                    OwnerAccess.setSwitch("lounge.slow_ms", next).onSuccess { RemoteConfig.refreshNow(context) }
                }
            }, border = BorderStroke(1.dp, V22Pink.copy(alpha = 0.5f)), modifier = Modifier.weight(1f)) {
                Text("Lounge slow mode: ${RemoteConfig.long("lounge.slow_ms", 4000L) / 1000}s", color = V22Text, fontSize = 12.sp)
            }
            OutlinedButton(onClick = {
                scope.launch { OwnerAccess.setSwitch("lounge.timeouts", null).onSuccess { RemoteConfig.refreshNow(context); Toast.makeText(context, "All time-outs lifted", Toast.LENGTH_SHORT).show() } }
            }, border = BorderStroke(1.dp, V22Pink.copy(alpha = 0.5f)), modifier = Modifier.weight(1f)) {
                Text("Lift all time-outs", color = V22Text, fontSize = 12.sp)
            }
        }
        // In-app updater: tell every older phone that this build is the latest (Settings → Help → Updates).
        var updUrl by remember { mutableStateOf(cfg.optJSONObject("app.latest")?.optString("url").orEmpty()) }
        androidx.compose.material3.OutlinedTextField(
            value = updUrl, onValueChange = { updUrl = it.trim() }, singleLine = true,
            label = { Text("Download link for this build (APK)") }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(onClick = {
            scope.launch {
                val v = com.example.engine.AbsoluteMagin.version
                val o = JSONObject().put("code", com.example.BuildConfig.VERSION_CODE).put("name", v.full()).put("url", updUrl)
                    .put("notes", com.example.engine.ops.WhatsNew.NOTES[v.tag]?.take(3)?.joinToString("\n").orEmpty())
                OwnerAccess.setSwitch("app.latest", o).onSuccess {
                    RemoteConfig.refreshNow(context); Toast.makeText(context, "Older phones will see the update", Toast.LENGTH_SHORT).show()
                }.onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() }
            }
        }, enabled = updUrl.startsWith("https://"), border = BorderStroke(1.dp, V22Pink.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
            Text("Announce this build as the latest", color = V22Text, fontSize = 12.sp)
        }
        OutlinedButton(onClick = {
            scope.launch { OwnerAccess.endAllSessions().onFailure { Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show() } }
        }, border = BorderStroke(1.dp, Color(0xFFFF5470).copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth()) {
            Text("End owner sessions on every device", color = Color(0xFFFF8FA3), fontSize = 12.sp)
        }
        Spacer(Modifier.width(1.dp).padding(8.dp))
    }
}
