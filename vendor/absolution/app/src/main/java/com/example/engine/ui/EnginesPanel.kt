package com.example.engine.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.AbsoluteMagin
import com.example.engine.EngineSlot
import com.example.engine.EngineState
import com.example.engine.Experimental
import com.example.engine.anim.AnimationEngine
import com.example.engine.storage.StorageEngine
import com.example.engine.text.AbsFonts
import com.example.engine.theme.ThemeEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings → **AbsoluteMagin Engines**: one cut-corner panel per engine with version, live state and stats,
 * the "+ Install engine" upgrade slot, and the [ EXPERIMENTAL ] section. Styled after the magenta game-hero board.
 */
@Composable
fun EnginesPanel(modifier: Modifier = Modifier) {
    val p by ThemeEngine.palette.collectAsState()
    val slots by AbsoluteMagin.slots.collectAsState()
    val flags by Experimental.on.collectAsState()
    val v = AbsoluteMagin.version

    // Live numbers: refresh once a second while this page is open, and measure frames meanwhile.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    DisposableEffect(Unit) { val release = AnimationEngine.watch(); onDispose { release() } }
    LaunchedEffect(Unit) { if (StorageEngine.report.value.scannedAt == 0L) runCatching { StorageEngine.scan() } }

    val hud = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = p.inkDim, letterSpacing = 0.6.sp)

    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(p.bg, p.panel, p.accent2)), NotchCutShape(16.dp))
            .testTag("engines_panel"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AbsHeroText("ENGINES", 54.sp, p.ink)
            Row(verticalAlignment = Alignment.CenterVertically) {
                HudTag("ABSOLUTEMAGIN ${v.tag}", p.ink, filled = true, ink = p.bg)
                Spacer(Modifier.width(8.dp))
                HazardStripes(p.ink.copy(alpha = 0.85f), Modifier.width(56.dp).height(12.dp))
            }
            Text(
                v.full() + (if (AbsoluteMagin.buildNumber > 0) " · build ${AbsoluteMagin.buildNumber}" else ""),
                style = hud,
            )
            Text(
                "AbsoluteMagin runs the app. Each branch below is its own engine with its own version. Big updates add engines (major), improvements bump the minor number.",
                style = hud.copy(fontFamily = AbsFonts.Body, fontSize = 12.sp, letterSpacing = 0.sp),
            )

            slots.forEach { slot ->
                key(slot.engine.id) { EngineCard(slot, tick, Experimental.ENGINE_DEBUG.id in flags) }
            }
            InstallSlot(slots.size)
            ExperimentalBox(flags)
        }
    }
}

@Composable
private fun EngineCard(slot: EngineSlot, tick: Int, debug: Boolean) {
    val p by ThemeEngine.palette.collectAsState()
    val e = slot.engine
    val scope = rememberCoroutineScope()
    val stats = remember(tick, slot.state) { runCatching { e.stats() }.getOrDefault(emptyList()) }
    val dot = when (slot.state) {
        EngineState.RUNNING -> Color(0xFF39FF88)
        EngineState.STARTING, EngineState.INSTALLED -> Color(0xFFFFC23D)
        EngineState.FAILED -> Color(0xFFFF4D5E)
        EngineState.STOPPED -> Color(0xFF9AA0AA)
    }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    NotchPanel(fill = Color.Black.copy(alpha = 0.28f), line = p.line, notch = p.ink.copy(alpha = 0.9f), modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(Modifier.padding(start = 16.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    e.name.uppercase(),
                    style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = p.ink, letterSpacing = 0.5.sp),
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(9.dp).background(dot, CircleShape))
                Spacer(Modifier.weight(1f))
                if (e.plugin) { HudTag("PLUG-IN", p.accent); Spacer(Modifier.width(6.dp)) }
                HudTag(e.version.tag, p.ink)
            }
            Text(e.role.uppercase(), style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = p.inkDim, letterSpacing = 0.8.sp))
            if (stats.isNotEmpty()) {
                Text(
                    stats.joinToString("  /  ") { "${it.label.uppercase()} ${it.value}" },
                    style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = p.ink),
                )
            }
            if (slot.state == EngineState.FAILED) {
                Text("⚠ " + (slot.error ?: "failed to start"), style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, color = Color(0xFFFFB3BA)))
                ActionChip("RETRY", p.ink) { AbsoluteMagin.restart(e.id) }
            }
            if (debug && slot.state == EngineState.RUNNING) {
                Text("started in ${slot.startMs} ms · depends on ${e.dependsOn.ifEmpty { listOf("—") }.joinToString()}", style = TextStyle(fontFamily = AbsFonts.Hud, fontSize = 11.sp, color = p.accent))
            }
            if (e.id == AnimationEngine.id) AnimationControls()
            if (e.id == ThemeEngine.id) {
                Text("Palette: change it in Appearance → Visual Theme.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = p.inkDim))
            }
            if (e.id == StorageEngine.id && slot.state == EngineState.RUNNING) {
                val rep by StorageEngine.report.collectAsState()
                if (rep.buckets.isNotEmpty()) {
                    rep.buckets.forEach { b ->
                        Text("· ${b.label}: ${StorageEngine.human(b.bytes)}", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, color = p.inkDim))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    ActionChip(if (busy) "SCANNING…" else "SCAN", p.ink) {
                        if (!busy) scope.launch { busy = true; runCatching { StorageEngine.scan() }; busy = false }
                    }
                    ActionChip("CLEAR CACHE", p.ink) {
                        if (!busy) scope.launch {
                            busy = true
                            val freed = runCatching { StorageEngine.clearCache() }.getOrDefault(0L)
                            note = "Freed ${StorageEngine.human(freed)}. Voice & line caches kept (they save Groq quota)."
                            busy = false
                        }
                    }
                }
                note?.let { Text(it, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = p.accent)) }
            }
        }
    }
}

/** Refresh-rate request + quality tier, right on the Animation engine card. */
@Composable
private fun AnimationControls() {
    val p by ThemeEngine.palette.collectAsState()
    val refresh by AnimationEngine.refreshPref.collectAsState()
    val tierPref by AnimationEngine.tierPref.collectAsState()
    val label = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = p.inkDim, letterSpacing = 1.sp)
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("REFRESH RATE (HZ)", style = label)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            com.example.engine.anim.RefreshPref.entries.forEach { r ->
                SelectChip(r.label.uppercase(), r == refresh, p.primary, p.ink) { AnimationEngine.setRefreshPref(r) }
            }
        }
        Text("QUALITY", style = label)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SelectChip("AUTO", tierPref == null, p.primary, p.ink) { AnimationEngine.setTierPref(null) }
            com.example.engine.anim.AnimTier.entries.forEach { t ->
                SelectChip(t.label.uppercase(), tierPref == t, p.primary, p.ink) { AnimationEngine.setTierPref(t) }
            }
        }
        Text(
            "Auto picks the highest rate your screen supports and steps quality down by itself if frames run late" +
                (if (AnimationEngine.stepDowns > 0) " (stepped down ${AnimationEngine.stepDowns}× this session)" else "") +
                ". Animations, the trailer and chat effects follow the quality level.",
            style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = p.inkDim),
        )
    }
}

@Composable
private fun SelectChip(label: String, selected: Boolean, accent: Color, ink: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (selected) accent else ink.copy(alpha = 0.10f), NotchCutShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            label,
            style = TextStyle(
                fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.5.sp,
                color = if (selected) (if (accent.luminance() > 0.45f) Color.Black else Color.White) else ink,
            ),
        )
    }
}

@Composable
private fun InstallSlot(count: Int) {
    val p by ThemeEngine.palette.collectAsState()
    var open by remember { mutableStateOf(false) }
    val shape = NotchCutShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .dashedBorder(p.ink.copy(alpha = 0.45f), shape)
            .clickable { open = !open }
            .animateContentSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("+ INSTALL ENGINE", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = p.ink.copy(alpha = 0.85f)))
            if (open) {
                Text(
                    "$count engines installed. New engines arrive with major updates (v-${AbsoluteMagin.version.major + 1}:0) and slot in here without rebuilding the app. Voice and Cinema are the first two plug-ins.",
                    style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, color = p.inkDim),
                )
            }
        }
    }
}

@Composable
private fun ExperimentalBox(on: Set<String>) {
    val p by ThemeEngine.palette.collectAsState()
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("[ EXPERIMENTAL ]", style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = p.ink, letterSpacing = 1.sp))
            Spacer(Modifier.width(10.dp))
            HazardStripes(p.ink.copy(alpha = 0.85f), Modifier.weight(1f).height(14.dp))
        }
        Text("New and unfinished features land here first. Off by default.", style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 12.sp, color = p.inkDim))
        Experimental.ALL.forEach { f ->
            NotchPanel(fill = Color.Black.copy(alpha = 0.22f), line = p.line, notch = p.line, cut = 9.dp, modifier = Modifier.fillMaxWidth().testTag("exp_${f.id}")) {
                Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(f.title, style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (f.ready) p.ink else p.inkDim))
                            Spacer(Modifier.width(6.dp))
                            HudTag(f.since, p.inkDim)
                        }
                        Text(f.desc, style = TextStyle(fontFamily = AbsFonts.Body, fontSize = 11.sp, color = p.inkDim))
                    }
                    if (f.ready) {
                        Switch(
                            checked = f.id in on,
                            onCheckedChange = { Experimental.set(f, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = p.primary, checkedThumbColor = Color.White),
                        )
                    } else {
                        HudTag("SOON", p.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChip(label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.background(color.copy(alpha = 0.12f), NotchCutShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(label, style = TextStyle(fontFamily = AbsFonts.Hud, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = color, letterSpacing = 1.sp))
    }
}
