package com.absolute.maginx.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.linux.Linux
import com.absolute.maginx.linux.LinuxRules
import com.absolute.maginx.linux.Termux

/** "New token" page with Codespaces allowed (when the app has no GitHub OAuth client id). */
const val GITHUB_CODESPACE_TOKEN_URL = "https://github.com/settings/tokens/new?description=MAGIN%20X%20Linux&scopes=repo,read:user,codespace"

/** Settings → Linux: where the AI's Linux runs, the setup checklist, plugins inside it, a test button. */
@Composable
fun LinuxScreen(vm: MxViewModel, onBack: () -> Unit) {
    val lx = vm.linux
    val ctx = LocalContext.current
    val cfg = LinuxRules.config
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        lx.refresh()
        if (!ok) Toast.makeText(ctx, "Allow it in Android settings → Apps → MAGIN X → Permissions → Additional permissions.", Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(Unit) { vm.attachLinux(); lx.refresh() }
    // Notices Termux being uninstalled / installed while the user is away, and (paste mode) the bridge coming up.
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3_000); lx.poll() } }

    Column(Modifier.fillMaxSize().background(Mx.Bg).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        PageBar("Linux", onBack)
        Text(
            "A real Linux the AI can use: terminal, npm/npx, Python, files, app previews and npm MCP plugins. " +
                "Safe commands run by themselves; installs ask you first; dangerous ones never run.",
            color = Mx.Sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp)
        )
        if (cfg.notice.isNotBlank()) Note(cfg.notice, Pro.Amber)
        if (!cfg.anyTier()) Note("The Linux is switched off by MAGIN X right now. Check back later.", Pro.Amber)
        else LinuxBody(vm) { permission.launch(Termux.PERMISSION) }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun LinuxBody(vm: MxViewModel, askPermission: () -> Unit) {
    val lx = vm.linux
    val cfg = LinuxRules.config
    Column {
        StatusCard(vm)

        SectionLabel("Where should it run?")
        Group {
            if (cfg.termux) TierRow("📱", "This phone (Termux)", "Free, private, works offline. Uses your phone's battery and storage.", lx.tier == Linux.TERMUX) { lx.choose(Linux.TERMUX) }
            if (cfg.termux && (cfg.codespaces || cfg.cloud)) RowDivider()
            if (cfg.codespaces) TierRow("☁️", "My GitHub Codespace", "Your own cloud Linux: 2 cores, 8 GB. Free 60 hours a month on your GitHub account.", lx.tier == Linux.CODESPACE) { lx.choose(Linux.CODESPACE) }
            if (cfg.codespaces && cfg.cloud) RowDivider()
            if (cfg.cloud) TierRow("⚡", "MAGIN X cloud", "No setup. ${cfg.cloudMinutes} minutes a month, sessions of ${cfg.cloudSession} minutes.", lx.tier == Linux.CLOUD) { lx.choose(Linux.CLOUD) }
        }

        when (lx.tier) {
            Linux.TERMUX -> if (lx.pasteMode) PlayTermuxSetup(vm) else TermuxSetup(vm, askPermission)
            Linux.CODESPACE -> CodespaceSetup(vm)
            Linux.CLOUD -> CloudSetup(vm)
            else -> Note("Pick one above. You can switch any time.", Mx.Sub)
        }

        if (lx.connected) {
            SectionLabel("Plugins that run in your Linux")
            Group {
                val installed = lx.servers
                installed.forEach { p ->
                    ListRow(null, "${p.icon} ${p.name}", "${p.tools.size} tools · ${p.description.take(80)}", chevron = false) { }
                    Row(Modifier.padding(start = 16.dp, bottom = 10.dp)) { SmallButton("Remove", danger = true) { lx.removeServer(p) } }
                    RowDivider()
                }
                val offered = cfg.plugins.filter { k -> installed.none { it.id == "linux-${k.id}" } }
                offered.forEach { k ->
                    ListRow(null, "${k.icon} ${k.name}", k.description, chevron = false) { lx.addServer(k.id, k.command) }
                    Row(Modifier.padding(start = 16.dp, bottom = 10.dp)) { SmallButton("Add", enabled = lx.busy.isEmpty()) { lx.addServer(k.id, k.command) } }
                    RowDivider()
                }
                Text(
                    "Any npm or Python MCP server works too: ask the AI \"add the MCP server @scope/name\", or tap \"Run in Linux\" on a plugin that needs a program.",
                    color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(16.dp)
                )
            }
        }

        SectionLabel("Safety")
        Group {
            Text(
                "• Reading, building and running your project: runs by itself.\n" +
                    "• Installing software, deleting files, network tools, anything outside the project: asks you first " +
                    "(\"Ask before risky actions\" in Settings must stay on).\n" +
                    "• Wiping the phone or Linux, reading the bridge key, SMS / contacts / location: never runs.\n" +
                    "The rules are kept up to date by MAGIN X.",
                color = Mx.Sub, fontSize = 13.sp, modifier = Modifier.padding(16.dp)
            )
        }
    }
}

@Composable
private fun StatusCard(vm: MxViewModel) {
    val lx = vm.linux
    Column(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Mx.Surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(10.dp).clip(CircleShape).background(if (lx.connected) Pro.Green else if (lx.tier.isBlank()) Mx.Faint else Pro.Amber))
            Spacer(Modifier.width(10.dp))
            Text(
                when {
                    lx.connected -> "Connected · " + when (lx.tier) { Linux.TERMUX -> "this phone"; Linux.CODESPACE -> "your Codespace"; else -> "MAGIN X cloud" }
                    lx.tier.isBlank() -> "Not set up"
                    else -> "Not connected"
                },
                color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
            )
            SmallButton("Check") { lx.refresh() }
        }
        if (lx.info.isNotBlank()) Text(lx.info, color = Mx.Sub, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        if (lx.busy.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Mx.Blue, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(lx.busy, color = Mx.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                SmallButton("Cancel") { lx.cancel() }
            }
            if (lx.download in 0f..1f) LinearProgressIndicator(progress = { lx.download }, modifier = Modifier.fillMaxWidth(), color = Mx.Blue)
        }
        if (lx.message.isNotBlank()) Text(lx.message, color = if (lx.message.contains("✓")) Pro.Green else Pro.Amber, fontSize = 13.sp)
        if (lx.connected) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SmallButton("Run a test", enabled = lx.busy.isEmpty()) { lx.test() } }
            if (lx.testOutput.isNotBlank()) Text(
                lx.testOutput, color = Mx.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Black).padding(10.dp)
            )
        }
    }
}

@Composable
private fun TermuxSetup(vm: MxViewModel, askPermission: () -> Unit) {
    val lx = vm.linux
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val clip = LocalClipboardManager.current
    val idle = lx.busy.isEmpty()
    SectionLabel("Set up Termux (one time, about 3 minutes)")
    Group {
        Step(1, "Install Termux", lx.txInstalled,
            if (lx.txInstalled) "Termux ${lx.txVersion} · from ${lx.txSource}" else "The free Linux app for Android. Get it from GitHub (MAGIN X installs it) or F-Droid. The Play Store version works too, but needs one pasted line instead of automatic setup.") {
            if (!lx.txInstalled) {
                SmallButton("Install from GitHub", enabled = idle) { lx.installTermux() }
                SmallButton("F-Droid") { runCatching { uri.openUri(Termux.FDROID_URL) } }
            }
        }
        RowDivider()
        Step(2, "Let MAGIN X send commands to Termux", lx.txPermission, "Android asks once: \"Run commands in Termux environment\".") {
            if (lx.txInstalled && !lx.txPermission) SmallButton("Allow") { askPermission() }
        }
        RowDivider()
        Step(3, "Turn on \"accept commands from apps\" in Termux", lx.txAllowed,
            "Open Termux, paste this line and press Enter (once):") {
            if (lx.txInstalled) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        Termux.ALLOW_LINE, color = Mx.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black)
                            .clickable { clip.setText(AnnotatedString(Termux.ALLOW_LINE)); vm.toast = "Copied" }.padding(8.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallButton("Copy & open Termux") {
                            clip.setText(AnnotatedString(Termux.ALLOW_LINE))
                            if (!Termux.openTermux(ctx)) vm.toast = "Couldn't open Termux"
                        }
                    }
                }
            }
        }
        RowDivider()
        Step(4, "Install Node.js and the MAGIN X bridge", lx.txSetup && lx.txAllowed, "Runs in Termux in the background (1–3 minutes the first time).") {
            if (lx.txInstalled && lx.txPermission) SmallButton(if (lx.txSetup) "Set up again" else "Set up", enabled = idle) { lx.setupTermux() }
        }
        RowDivider()
        Step(5, "Start the bridge", lx.connected, "Termux shows a small notification while it runs. MAGIN X restarts it when the AI needs it.") {
            if (lx.txSetup && !lx.connected) SmallButton("Start", enabled = idle) { lx.startTermux() }
        }
        RowDivider()
        Step(6, "Keep it alive (recommended)", null, KEEP_ALIVE) {
            if (lx.txInstalled) KeepAliveButtons(vm)
        }
        if (lx.log.isNotBlank()) Text(
            lx.log, color = Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Black).padding(10.dp)
        )
    }
    Note(
        "Phones are ARM computers: most npm and Python packages work, but ones with native parts (sharp, Puppeteer/Chrome, canvas) " +
            "may not. For those, use your GitHub Codespace.", Mx.Faint
    )
}

/**
 * The Google Play build of Termux has no "Run commands in Termux environment" permission, so MAGIN X can't send it
 * commands. Two ways forward: switch to the GitHub build (fully automatic), or paste one setup line (paste mode).
 */
@Composable
private fun PlayTermuxSetup(vm: MxViewModel) {
    val lx = vm.linux
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val line = remember(lx.secret) { Termux.pasteLine(lx.secret) }
    SectionLabel("Your Termux is the Google Play version")
    Note(
        "Termux ${lx.txVersion} from Google Play works, but it doesn't let other apps send it commands, so there's " +
            "no permission to allow and MAGIN X can't set it up or start it by itself. Pick one:", Mx.Sub
    )
    Group {
        Step(null, "A · Switch to the GitHub version (recommended)", null,
            "Fully automatic: MAGIN X sets it up and starts it whenever the AI needs it.\n" +
                "1. Uninstall the Play version (anything you saved inside Termux is deleted).\n" +
                "2. Come back here and tap \"Install from GitHub\".") {
            SmallButton("Uninstall Play Termux", enabled = lx.busy.isEmpty()) { Termux.uninstall(ctx) }
        }
        RowDivider()
        Step(null, "B · Keep the Play version (paste once)", lx.connected,
            "Open Termux, paste this line and press Enter (2–4 minutes the first time). After that the Linux starts " +
                "every time you open Termux. If Android stops it in the background, just open Termux again.") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    line, color = Mx.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black)
                        .clickable { clip.setText(AnnotatedString(line)); vm.toast = "Copied" }.padding(8.dp)
                )
                Text("The line contains this phone's private Linux key. Don't share it.", color = Mx.Faint, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("Copy & open Termux") {
                        clip.setText(AnnotatedString(line))
                        if (!Termux.openTermux(ctx)) vm.toast = "Couldn't open Termux"
                    }
                    if (!lx.connected) SmallButton("Check") { lx.refresh() }
                }
                if (!lx.connected) Text("This page turns green by itself when the Linux answers.", color = Mx.Faint, fontSize = 11.sp)
            }
        }
        RowDivider()
        Step(null, "Keep it alive (recommended)", null, KEEP_ALIVE + "\nLeave Termux open in the background (don't type exit).") {
            KeepAliveButtons(vm)
        }
    }
}

@Composable
private fun CodespaceSetup(vm: MxViewModel) {
    val lx = vm.linux
    val uri = LocalUriHandler.current
    var token by remember { mutableStateOf("") }
    val idle = lx.busy.isEmpty()
    SectionLabel("Your GitHub Codespace")
    Group {
        Step(1, "Sign in with GitHub, with Codespaces allowed", vm.githubLogin.isNotBlank() && lx.csScopeOk != false,
            if (vm.githubLogin.isNotBlank()) "Signed in as @${vm.githubLogin}" + if (lx.csScopeOk == false) " · Codespaces not allowed yet" else "" else "MAGIN X needs your GitHub account to make and start your Codespace.") {
            if (vm.githubLogin.isBlank() || lx.csScopeOk == false) {
                if (vm.githubClientId.isNotBlank()) {
                    SmallButton(if (vm.githubLogin.isBlank()) "Sign in with GitHub" else "Allow Codespaces", enabled = !vm.githubBusy) {
                        vm.startGithubDevice(CODESPACE_SCOPE) { u -> runCatching { uri.openUri(u) } }
                        vm.githubDialog = true
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallButton("Create a token on GitHub") { runCatching { uri.openUri(GITHUB_CODESPACE_TOKEN_URL) } }
                        MxField(token, { token = it }, "Paste the token (ghp_…)", password = true)
                        SmallButton("Save", enabled = token.isNotBlank() && !vm.githubBusy) { vm.saveGithubToken(token); token = "" }
                        if (vm.githubMsg.isNotBlank()) Text(vm.githubMsg, color = Pro.Amber, fontSize = 12.sp)
                    }
                }
            }
        }
        RowDivider()
        Step(2, "Start my Codespace", lx.connected,
            "First time: MAGIN X makes a private repo \"maginx-linux\" and your Codespace (2–4 minutes). Later it starts in about a minute." +
                if (lx.csState.isNotBlank()) "\nNow: ${lx.csState}" else "") {
            if (vm.githubLogin.isNotBlank()) {
                SmallButton(if (lx.csName.isBlank()) "Create & start" else "Start", enabled = idle) { lx.startCodespace() }
                if (lx.csName.isNotBlank()) SmallButton("Stop", enabled = idle) { lx.stopCodespace() }
                if (lx.csWeb.isNotBlank()) SmallButton("Open on GitHub") { runCatching { uri.openUri(lx.csWeb) } }
            }
        }
    }
    Note(
        "Free: GitHub gives every account 120 core hours a month (about 60 hours of this Codespace). It only counts while it's on, " +
            "GitHub stops it after 30 idle minutes, and without a payment method you're never charged.", Mx.Faint
    )
}

@Composable
private fun CloudSetup(vm: MxViewModel) {
    val lx = vm.linux
    val idle = lx.busy.isEmpty()
    SectionLabel("MAGIN X cloud")
    Group {
        Step(null, if (lx.connected) "Cloud Linux is on" else "Start a session", lx.connected,
            (if (lx.cloudLeft >= 0) "${lx.cloudLeft} minutes left this month. " else "") +
                "Sessions end by themselves after ${LinuxRules.config.cloudSession} minutes; files are not kept.") {
            if (!lx.connected) SmallButton("Start", enabled = idle) { lx.startCloud() } else SmallButton("Stop", enabled = idle) { lx.stopCloud() }
        }
    }
}

const val CODESPACE_SCOPE = "repo read:user codespace"

/** Why the Linux in Termux stops, and the two switches that keep it running. */
private val KEEP_ALIVE: String get() =
    "Android stops Termux's background programs when they work hard (big installs). MAGIN X restarts the Linux by itself, but these stop it happening:\n" +
        "1. Termux battery: set to \"Unrestricted\".\n" +
        if (android.os.Build.VERSION.SDK_INT >= 34) "2. Developer options → turn on \"Disable child process restrictions\". (No Developer options? Settings → About phone → Software information → tap Build number 7 times.)"
        else "2. On this Android version there's no switch for it: keep Termux on screen during big installs."

@Composable
private fun KeepAliveButtons(vm: MxViewModel) {
    val ctx = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallButton("Termux battery") { Termux.openSettings(ctx) }
        if (android.os.Build.VERSION.SDK_INT >= 34) SmallButton("Developer options") {
            if (!Termux.openDeveloperOptions(ctx)) vm.toast = "Developer options are off: tap Build number 7 times (Software information), then come back."
        }
    }
}

@Composable
private fun TierRow(icon: String, title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Mx.Text, fontSize = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            Text(sub, color = Mx.Sub, fontSize = 13.sp)
        }
        Spacer(
            Modifier.size(20.dp).clip(CircleShape)
                .border(2.dp, if (selected) Mx.Blue else Mx.Line, CircleShape)
                .padding(4.dp).clip(CircleShape).background(if (selected) Mx.Blue else Color.Transparent)
        )
    }
}

/** One checklist step: ✓ when [done], a number otherwise (null = optional tip). */
@Composable
private fun Step(n: Int?, title: String, done: Boolean?, sub: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            when { done == true -> "✓"; n == null -> "•"; else -> "$n" },
            color = if (done == true) Color.Black else Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.size(24.dp).clip(CircleShape).background(if (done == true) Pro.Green else Mx.Pill).padding(top = 3.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(sub, color = Mx.Sub, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
        }
    }
}

@Composable
private fun SmallButton(text: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        text, color = if (!enabled) Mx.Faint else if (danger) Mx.Danger else Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (!enabled) Mx.Pill else if (danger) Mx.Surface2 else Color.White)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

@Composable
private fun Note(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
}
