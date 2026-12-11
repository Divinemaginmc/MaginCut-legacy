package com.absolute.maginx.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel
import com.absolute.maginx.agent.AgentService
import com.absolute.maginx.termux.Guide
import com.absolute.maginx.termux.TermuxConsole
import kotlinx.coroutines.delay

/**
 * The right-edge panel: live status + full Termux suite (Console with keys & graphs, Plugins, Search,
 * Wireless Debugging & Accessibility Phone link, Linux bridge) without duplicating left-menu app connectors.
 */
@Composable
fun StatusPanel(
    vm: MxViewModel,
    onGo: (Page) -> Unit,
    onAsk: (String) -> Unit,
    onGuideChat: (Guide) -> Unit = {},
    onGuideTermux: (Guide) -> Unit = {},
    onClose: () -> Unit
) {
    LaunchedEffect(vm.pluginsTick) { vm.refreshLinkChip() }
    val fastLane = AgentService.live != null
    val engines = vm.installedPlugins()
    val active = engines.count { it.second }
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var laneInfo by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length >= 2) {
            delay(450)
            if (q == query.trim()) vm.searchTermux(q)
        } else if (q.isEmpty()) vm.clearTermuxSearch()
    }
    Column(
        Modifier.fillMaxHeight().width(308.dp).background(Mx.Surface)
            .border(1.dp, Mx.Line).statusBarsPadding().navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("STATUS", color = Mx.Sub, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.Close, "Close", tint = Mx.Faint, modifier = Modifier.size(20.dp).clip(CircleShape).clickable(onClick = onClose).padding(2.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            MxField(query, { query = it }, "search termux · tools · automation…")
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) {
            val q = query.trim()
            if (q.isNotEmpty()) {
                if (vm.termuxSearchNote.isNotBlank()) {
                    item {
                        Text(
                            vm.termuxSearchNote + if (vm.termuxSearching) "…" else "",
                            color = Mx.Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                        )
                    }
                }
                items(vm.termuxGuides, key = { it.url + it.title }) { g ->
                    GuideRows(g, onAsk = onAsk, onGuideChat = onGuideChat, onGuideTermux = onGuideTermux)
                }
            } else {
                item {
                    StatusRow(
                        "phone link",
                        if (vm.phoneLinkUp) "live" else "off",
                        if (vm.phoneLinkUp) Mx.Ok else Mx.Faint,
                        "wireless debugging + adb + accessibility"
                    ) {
                        vm.termux.tab = TermuxConsole.TAB_PHONE
                        vm.setTermuxModePref(true)
                        onGo(Page.Home)
                    }
                }
                item {
                    StatusRow(
                        "fast lane",
                        if (fastLane) "on · ms actions" else "off · adb only",
                        if (fastLane) Mx.Ok else Mx.Faint,
                        "android accessibility agent service"
                    ) { laneInfo = true }
                }
                item { StatusRow("engines", "$active active · ${engines.size} installed", if (active > 0) Mx.Text else Mx.Faint, "manage them from the left menu") {} }
                item { StatusRow("memory", if (vm.memoryOn) "on" else "off", if (vm.memoryOn) Mx.Ok else Mx.Faint, "what MAGIN X remembers") { vm.setMemoryPref(!vm.memoryOn) } }
                item { StatusRow("voice", vm.activeVoice.name, Mx.Text, "pick voices in the + menu") {} }
                item {
                    StatusRow("mode", if (vm.agentMode) "agent" else "chat", if (vm.agentMode) Mx.Brand else Mx.Text, "tap to switch") {
                        vm.setAgentModePref(!vm.agentMode)
                        vm.toast = if (vm.agentMode) "Agent mode: jobs run step by step until done." else "Chat mode"
                    }
                }
                item { StatusRow("deep think", if (vm.deep) "on" else "off", if (vm.deep) Mx.Ok else Mx.Faint, "longer, heavier answers") { vm.setDeepPref(!vm.deep) } }
                item {
                    StatusRow(
                        "terminal ($)",
                        if (vm.termuxMode) "on · full termux" else "off · ai mode",
                        if (vm.termuxMode) Mx.Brand else Mx.Faint,
                        "isolated graphical Termux ($ toggle)"
                    ) {
                        vm.termux.tab = TermuxConsole.TAB_CONSOLE
                        vm.setTermuxModePref(!vm.termuxMode)
                        onClose()
                    }
                }

                // Full Termux suite restored right in the right menu.
                item { SectionHdr("termux") }
                item {
                    NavRow("termux console", "isolated pure-black terminal · live cursor") {
                        vm.termux.tab = TermuxConsole.TAB_CONSOLE
                        vm.setTermuxModePref(true)
                        onGo(Page.Home)
                    }
                }
                item {
                    NavRow("plugins & ai clis", "claude · codex · freellmapi · htop · btm") {
                        vm.termux.tab = TermuxConsole.TAB_PLUGINS
                        vm.setTermuxModePref(true)
                        onGo(Page.Home)
                    }
                }
                item {
                    NavRow("search tools & guides", "install any tool & launch its ui") {
                        vm.termux.tab = TermuxConsole.TAB_SEARCH
                        vm.setTermuxModePref(true)
                        onGo(Page.Home)
                    }
                }
                item {
                    NavRow("phone wireless adb", "pair · adb · keyboard · speed lab") {
                        vm.termux.tab = TermuxConsole.TAB_PHONE
                        vm.setTermuxModePref(true)
                        onGo(Page.Home)
                    }
                }
                item { NavRow("linux bridge", "node + mcp servers") { onGo(Page.Linux) } }
                item {
                    NavRow("allow external apps", "copy one-time termux prop") {
                        clip.setText(AnnotatedString(com.absolute.maginx.linux.Termux.ALLOW_LINE))
                        Toast.makeText(ctx, "Copied — paste it in Termux once and MAGIN X can send it commands", Toast.LENGTH_LONG).show()
                    }
                }
                item {
                    NavRow("paste setup", "copy bridge installer") {
                        clip.setText(AnnotatedString(com.absolute.maginx.linux.Termux.pasteLine(vm.linux.secret)))
                        Toast.makeText(ctx, "Copied — paste it in Termux to install the bridge with this phone's key", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("MAGIN X", color = Mx.Sub, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.weight(1f))
            Text("MAGIN X", color = Mx.Brand, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
    if (laneInfo) {
        AlertDialog(
            onDismissRequest = { laneInfo = false },
            containerColor = Mx.Surface2,
            title = { Text("Phone Control (Wireless ADB)", color = Mx.Text) },
            text = {
                Text(
                    "Phone actions run cleanly over Termux Wireless Debugging (adb 127.0.0.1) with zero Accessibility permissions — keeping MAGIN X 100% free of Play Protect prompts.",
                    color = Mx.Sub
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    laneInfo = false
                    vm.termux.tab = TermuxConsole.TAB_PHONE
                    vm.setTermuxModePref(true)
                    onGo(Page.Home)
                }) { Text("Phone setup") }
            },
            dismissButton = {
                TextButton(onClick = { laneInfo = false }) { Text("Close") }
            }
        )
    }
}

/**
 * A found guide: installs ALL steps sequentially (`1..N`) and launches the tool in the graphical Termux UI,
 * or runs all steps sequentially in Chat.
 */
@Composable
private fun GuideRows(
    g: Guide,
    onAsk: (String) -> Unit,
    onGuideChat: (Guide) -> Unit,
    onGuideTermux: (Guide) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp)).background(Mx.Surface2.copy(alpha = 0.65f)).padding(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { onGuideTermux(g) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${g.emoji}  ${g.title}", color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            Text(
                "${g.steps.size} step${if (g.steps.size == 1) "" else "s"}",
                color = Mx.Faint, fontSize = 10.sp, fontFamily = FontFamily.Monospace
            )
        }
        if (g.description.isNotBlank()) {
            Text(g.description, color = Mx.Sub, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "▶ Install & Open UI",
                color = Color.White,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Brand)
                    .clickable { onGuideTermux(g) }.padding(horizontal = 10.dp, vertical = 5.dp)
            )
            Text(
                "$ Run all in Chat",
                color = Mx.Text,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Bg)
                    .clickable { onGuideChat(g) }.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        (g.steps + listOfNotNull(g.usage)).take(3).forEach { c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onAsk(c) }
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("$ ", color = Mx.Teal, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                Text(c, color = Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SectionHdr(text: String) {
    Text(
        text, color = Mx.Sub, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace, letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 2.dp)
    )
}

@Composable
private fun NavRow(label: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Mx.Text, fontSize = 13.5.sp)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = Mx.Faint, fontSize = 10.5.sp, modifier = Modifier.padding(top = 1.dp))
            }
        }
        Text("›", color = Mx.Faint, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun StatusRow(label: String, value: String, dot: Color, hint: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.size(10.dp))
            Text(label, color = Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.weight(1f))
            Text(value, color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        Text(hint, color = Mx.Faint, fontSize = 10.sp, modifier = Modifier.padding(start = 17.dp, top = 3.dp))
    }
}
