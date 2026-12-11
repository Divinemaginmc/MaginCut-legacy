package com.absolute.maginx.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.absolute.maginx.ai.Artifacts
import com.absolute.maginx.ai.Skills
import com.absolute.maginx.data.ToolUse
import com.absolute.maginx.plugins.Look
import com.absolute.maginx.plugins.Looks
import com.absolute.maginx.plugins.PluginDef
import com.absolute.maginx.util.Media

/** "Premium Pro IDE" palette: GitHub-dark glass + zinc. */
object Pro {
    val Glass = Color(0xFF0D1117)
    val GlassLine = Color(0xFF30363D)
    val Canvas = Color(0xFF09090B)
    val Card = Color(0xFF18181B)
    val Zinc800 = Color(0xFF27272A)
    val Zinc500 = Color(0xFF71717A)
    val Green = Color(0xFF22C55E)
    val Amber = Color(0xFFF59E0B)
    val Red = Color(0xFFEF4444)
    val Ink = Color(0xFFE6EDF3)
    val Dim = Color(0xFF8B949E)
}

// ------------------------------------------------------------------------------------------------ small parts

/** Animated neon toggle: springy thumb, glowing accent track. */
@Composable
fun NeonToggle(on: Boolean, accent: Color = Pro.Green, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (on) 22.dp else 2.dp, spring(dampingRatio = 0.55f, stiffness = 520f), label = "thumb")
    val track by animateColorAsState(if (on) accent.copy(alpha = 0.28f) else Pro.Zinc800, label = "track")
    val edge by animateColorAsState(if (on) accent else Pro.GlassLine, label = "edge")
    val glow by animateFloatAsState(if (on) 1f else 0f, label = "glow")
    Box(
        Modifier.size(width = 48.dp, height = 28.dp)
            .drawBehind {
                if (glow > 0f) drawCircle(
                    Brush.radialGradient(listOf(accent.copy(alpha = 0.40f * glow), Color.Transparent), center = center, radius = size.width * 0.85f),
                    radius = size.width * 0.85f, center = center
                )
            }
            .clip(RoundedCornerShape(50))
            .background(track)
            .border(1.dp, edge, RoundedCornerShape(50))
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
    ) {
        Box(
            Modifier.offset(x = x, y = 2.dp).size(24.dp)
                .shadow(if (on) 10.dp else 0.dp, CircleShape, ambientColor = accent, spotColor = accent)
                .clip(CircleShape).background(if (on) accent else Pro.Zinc500)
        )
    }
}

@Composable
fun CategoryTag(text: String, accent: Color) {
    Text(
        text.uppercase(), color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun LatencyBadge(text: String) {
    Text(
        "⚡ $text", color = Pro.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Pro.Glass).border(1.dp, Pro.GlassLine, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/** Status dot: green ok, amber (pulsing) running, red failed. */
@Composable
fun StatusDot(state: String, size: Int = 8) {
    val color = when (state) { "ok" -> Pro.Green; "run" -> Pro.Amber; else -> Pro.Red }
    val a = if (state == "run") {
        val t = rememberInfiniteTransition(label = "dot")
        t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "a").value
    } else 1f
    Box(Modifier.size(size.dp).alpha(a).shadow(4.dp, CircleShape, ambientColor = color, spotColor = color).clip(CircleShape).background(color))
}

// ------------------------------------------------------------------------------------------------ code visuals

private val tokenRx = Regex(
    "(\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*')" + // 1 strings
        "|(//[^\\n]*|^\\s*#(?!!)[^\\n]*|<!--[^\\n]*)" + // 2 comments
        "|(\\b\\d+(?:[.,]\\d+)*(?:%|ms|s|KB)?\\b)" + // 3 numbers
        "|(\\b(?:fun|val|var|class|const|let|function|return|import|from|def|new|await|async|if|else|for|while|export|true|false|null|POST|GET|" +
        "sequenceDiagram|flowchart|graph|npm|pip|fetch|thought)\\b)" + // 4 keywords
        "|(→|->>|-->>|=>|->)" + // 5 arrows
        "|(✅|✓|PASS|\\+ )" + // 6 ok
        "|(❌|✗|FAIL|- (?=[a-z]))" + // 7 bad
        "|(⚠)" + // 8 warn
        "|(^\\$ |^> |</?[a-zA-Z][\\w-]*|/?>)", // 9 prompt / tags
    RegexOption.MULTILINE
)

/** Lightweight syntax colouring for code visuals and artifacts (GitHub-dark colours). */
fun highlight(code: String, accent: Color = Pro.Green): AnnotatedString = buildAnnotatedString {
    var last = 0
    tokenRx.findAll(code).forEach { m ->
        if (m.range.first < last) return@forEach
        append(code.substring(last, m.range.first))
        val g = (1..9).firstOrNull { m.groups[it] != null } ?: 0
        val color = when (g) {
            1 -> Color(0xFFA5D6FF); 2 -> Color(0xFF8B949E); 3 -> Color(0xFFFFA657); 4 -> Color(0xFFFF7B72)
            5 -> accent; 6 -> Pro.Green; 7 -> Pro.Red; 8 -> Pro.Amber; 9 -> Color(0xFF7EE787); else -> Pro.Ink
        }
        withStyle(SpanStyle(color = color, fontWeight = if (g == 4) FontWeight.Medium else FontWeight.Normal)) { append(m.value) }
        last = m.range.last + 1
    }
    if (last < code.length) append(code.substring(last))
}

/** The plugin's "code" card: a tiny terminal / editor showing what the plugin does. */
@Composable
fun CodeVisual(look: Look, modifier: Modifier = Modifier) {
    val accent = Color(look.accent)
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Pro.Glass).border(1.dp, Pro.GlassLine, RoundedCornerShape(12.dp))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840)).forEach { c ->
                Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                Spacer(Modifier.width(5.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(look.lang, color = Pro.Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Pro.GlassLine))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 9.dp)) {
            Box(Modifier.width(2.dp).heightIn(min = 20.dp).background(Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0f)))))
            Spacer(Modifier.width(10.dp))
            Text(highlight(look.code, accent), color = Pro.Ink, fontSize = 11.5.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace, softWrap = false)
        }
    }
}

/** Store card with category tag, latency badge, code visual and example prompt. */
@Composable
fun ProPluginCard(
    p: PluginDef,
    status: String?,
    showCode: Boolean,
    onClick: () -> Unit,
    onTry: ((String) -> Unit)? = null,
    trailing: @Composable () -> Unit
) {
    val look = Looks.of(p)
    val accent = Color(look.accent)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Pro.Card).border(1.dp, Pro.Zinc800, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), Pro.Glass)))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) { Text(p.icon, fontSize = 21.sp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 3.dp)) {
                    CategoryTag(look.category, accent)
                    LatencyBadge(Looks.latency(look))
                    Text(p.author, color = Mx.Faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        Spacer(Modifier.height(8.dp))
        Text(p.description, color = Mx.Sub, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (showCode) {
            Spacer(Modifier.height(10.dp))
            CodeVisual(look)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Try: ", color = Mx.Faint, fontSize = 12.sp)
                Text(
                    "“${look.example}”", color = Mx.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).let { m -> if (onTry != null) m.clickable { onTry(look.example) } else m }
                )
            }
        }
        if (!status.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val warn = status.startsWith("⚠") || status.startsWith("Needs")
                StatusDot(if (warn) "bad" else if (status.contains("Connecting")) "run" else "ok", 6)
                Spacer(Modifier.width(6.dp))
                Text(status, color = if (warn) Color(0xFFFFB74D) else Mx.Faint, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ roast heat bar

/** 🔥 Hot / 🌶️ Spicy / 💀 Savage pills; the active one glows red. Values stay Mild / Spicy / Savage. */
@Composable
fun HeatBar(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Skills.heatKeys.forEach { k ->
            val on = k == selected
            val bg by animateColorAsState(if (on) Color(0xFF3B0D0D) else Pro.Card, label = "heatbg")
            Text(
                Skills.heatLabel(k), color = if (on) Color(0xFFFFD4D4) else Mx.Sub, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier
                    .shadow(if (on) 12.dp else 0.dp, RoundedCornerShape(50), ambientColor = Pro.Red, spotColor = Pro.Red)
                    .clip(RoundedCornerShape(50)).background(bg)
                    .border(1.dp, if (on) Pro.Red else Pro.Zinc800, RoundedCornerShape(50))
                    .clickable { onSelect(k) }.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

// ------------------------------------------------------------------------------------------------ composer: repo badge + slash chips

/** Repo badge above the keyboard: name, branch and a live connection dot. */
@Composable
fun RepoBadge(owner: String, repo: String, branch: String, state: String, onClose: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background(Pro.Glass).border(1.dp, Pro.GlassLine, RoundedCornerShape(14.dp))
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("🐙", fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Text("$owner/$repo", color = Pro.Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
        if (branch.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text("⎇ $branch", color = Pro.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Pro.Zinc800).padding(horizontal = 5.dp, vertical = 1.dp))
        }
        Spacer(Modifier.width(8.dp))
        StatusDot(when (state) { "connected" -> "ok"; "connecting" -> "run"; else -> "bad" }, 7)
        Spacer(Modifier.width(5.dp))
        Text(
            when (state) { "connected" -> "Connected"; "connecting" -> "Connecting…"; else -> "Offline" },
            color = when (state) { "connected" -> Pro.Green; "connecting" -> Pro.Amber; else -> Pro.Red }, fontSize = 11.sp
        )
        Text("✕", color = Pro.Dim, fontSize = 12.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/** Slash chips: one tap inserts a ready instruction. */
val SLASH_CHIPS = listOf(
    "+ Docs" to "Check the official docs (MDN / DevDocs / Context7) and answer with working code: ",
    "+ Read URL" to "Read this page and summarise the key points: https://",
    "+ Diagram" to "Draw a Mermaid diagram of: ",
    "+ Debug" to "Debug this. Find the root cause first, then give the fixed code:\n"
)

@Composable
fun SlashChips(onPick: (String) -> Unit, onAttachRepo: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlassChip("+ Attach Repo", Pro.Green, onAttachRepo)
        SLASH_CHIPS.forEach { (label, text) -> GlassChip(label, Color(0xFF58A6FF)) { onPick(text) } }
    }
}

@Composable
fun GlassChip(label: String, accent: Color, onClick: () -> Unit) {
    Text(
        label, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Pro.Glass).border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 11.dp, vertical = 6.dp)
    )
}

@Composable
fun AttachRepoDialog(initial: String, onClose: () -> Unit, onAttach: (String) -> Boolean) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Pro.Card,
        title = { Text("Attach a GitHub repo", color = Mx.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MAGIN X connects it through GitMCP and reads its real docs and code before answering.", color = Mx.Sub, fontSize = 13.sp)
                MxField(text, { text = it; error = false }, "https://github.com/owner/repo")
                if (error) Text("That isn't a GitHub repo link.", color = Mx.Danger, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { if (onAttach(text)) onClose() else error = true }) { Text("Attach") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

// ------------------------------------------------------------------------------------------------ agent execution drawer

private fun stepSummary(t: ToolUse): String {
    if (t.ms < 0) return t.args.ifBlank { "working…" }
    if (!t.ok) return "failed: " + t.result.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(70)
    val r = t.result
    Regex("""(\d+) files""").find(r)?.let { return "Indexed ${it.groupValues[1]} files" }
    Regex("""(\d+) match""").find(r)?.let { return "${it.groupValues[1]} matches" }
    Regex("""(\d+) known vulnerabilit""").find(r)?.let { return "${it.groupValues[1]} vulnerabilities" }
    if (r.contains("No known vulnerabilities")) return "No known vulnerabilities"
    if (r.contains("No JavaScript errors")) return "No JS errors"
    Regex("""❌ (\d+) error""").find(r)?.let { return "${it.groupValues[1]} errors found" }
    return r.lineSequence().map { it.trim().removePrefix("#").trim() }.firstOrNull { it.isNotBlank() }?.take(64) ?: "done"
}

/** Text revealed left-to-right like it is being written in glowing ink (Absolution-style, no boxes). */
@Composable
fun InkText(text: String, color: Color, fontSize: TextUnit = 13.sp, writing: Boolean = true, modifier: Modifier = Modifier) {
    val ink = remember(text) { Animatable(0f) }
    LaunchedEffect(text, writing) {
        if (writing) { ink.snapTo(0f); ink.animateTo(1f, tween(1100, easing = LinearEasing)) } else ink.snapTo(1f)
    }
    Box(
        modifier.drawWithContent {
            val f = ink.value
            clipRect(right = size.width * f) { this@drawWithContent.drawContent() }
            // the pen tip: a small white spark with a blue glow riding the write edge
            if (f in 0.001f..0.999f) {
                val tip = Offset(size.width * f, size.height / 2f)
                drawCircle(color.copy(alpha = 0.30f), radius = 5.dp.toPx(), center = tip)
                drawCircle(Color.White.copy(alpha = 0.9f), radius = 1.5.dp.toPx(), center = tip)
            }
        }
    ) {
        Text(text, color = color, fontSize = fontSize, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
    }
}

/** The agent's trace written straight onto the page: no card, no borders — ink on black, blue when it works. */
@Composable
fun AgentDrawer(tools: List<ToolUse>) {
    var open by remember { mutableStateOf(false) }
    var trace by remember { mutableStateOf<Int?>(null) }
    val running = tools.any { it.ms < 0 }
    val failed = tools.count { !it.ok && it.ms >= 0 }
    val total = tools.filter { it.ms > 0 }.sumOf { it.ms }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 4.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusDot(if (running) "run" else if (failed > 0) "bad" else "ok")
            Spacer(Modifier.width(8.dp))
            InkText(if (running) "Agent working" else "Agent", color = if (running) Mx.Brand else Mx.Text, fontSize = 13.sp, writing = running)
            Spacer(Modifier.width(8.dp))
            Text(
                "${tools.size} step${if (tools.size == 1) "" else "s"}" + (if (total > 0) " · " + (if (total < 1000) "${total}ms" else "%.1fs".format(total / 1000.0)) else "") +
                    (if (failed > 0) " · $failed failed" else ""),
                color = Mx.Sub, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f)
            )
            Text(if (open) "▴" else "▾", color = Mx.Sub, fontSize = 14.sp)
        }
        if (!open) {
            // live steps: plain dot + name, written on the page (no pills, no boxes)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 4.dp, end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                tools.takeLast(8).forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (t.ms < 0) "run" else if (t.ok) "ok" else "bad", 6)
                        Spacer(Modifier.width(5.dp))
                        Text("${t.icon} ${t.plugin}", color = Mx.Sub, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        } else {
            tools.forEachIndexed { i, t ->
                Column(Modifier.fillMaxWidth().clickable { trace = if (trace == i) null else i }.padding(horizontal = 4.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}".padStart(2), color = Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.width(8.dp))
                        StatusDot(if (t.ms < 0) "run" else if (t.ok) "ok" else "bad", 7)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Mx.Brand)) { append("⚡ ") }
                                withStyle(SpanStyle(color = Mx.Text, fontWeight = FontWeight.SemiBold)) { append(t.plugin) }
                                withStyle(SpanStyle(color = Mx.Sub)) { append(" → ") }
                                withStyle(SpanStyle(color = if (!t.ok && t.ms >= 0) Mx.Danger else Color(0xFF79C0FF))) { append(stepSummary(t)) }
                            },
                            fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        Text(
                            when { t.ms < 0 -> "…"; t.ms < 1000 -> "${t.ms}ms"; else -> "%.1fs".format(t.ms / 1000.0) },
                            color = Mx.Sub, fontSize = 11.sp, fontFamily = FontFamily.Monospace
                        )
                    }
                    if (trace == i) {
                        Spacer(Modifier.height(6.dp))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF0A1220)).padding(10.dp)) {
                            Text("${t.tool}(${t.args.take(300)})", color = Color(0xFF79C0FF), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            if (t.result.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(highlight(t.result.take(1200)), color = Mx.Text, fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ artifact workspace

/** Bottom sheet: Files dropdown, Code (line numbers) | Diff | Live Preview / Diagram, Copy and Download. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtifactSheet(items: List<Artifacts.Artifact>, start: Int, previous: Map<String, String>, onClose: () -> Unit) {
    if (items.isEmpty()) return
    var idx by remember { mutableStateOf(start.coerceIn(0, items.size - 1)) }
    var menu by remember { mutableStateOf(false) }
    var changesOnly by remember { mutableStateOf(false) }
    val a = items[idx]
    val prev = previous[a.name]?.takeIf { it != a.code }
    val tabs = buildList {
        add("Code")
        if (prev != null || a.isDiff) add("Diff")
        if (a.isHtml || a.isSvg) add("Live Preview")
        if (a.isMermaid) add("Diagram")
    }
    var tabPick by remember(idx) { mutableStateOf(if (a.isMermaid) "Diagram" else "Code") }
    val tab = if (tabPick in tabs) tabPick else "Code"
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    var saved by remember(idx) { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Pro.Glass) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            // file picker + actions
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Row(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(Pro.Zinc800).clickable(enabled = items.size > 1) { menu = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("📄 ", fontSize = 13.sp)
                        Text(a.name, color = Pro.Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 190.dp))
                        if (items.size > 1) Text("  ▾ ${idx + 1}/${items.size}", color = Pro.Dim, fontSize = 12.sp)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        items.forEachIndexed { i, it ->
                            DropdownMenuItem(text = { Text(it.name, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }, onClick = { idx = i; menu = false })
                        }
                    }
                }
                GlassChip("Copy", Pro.Ink) { clip.setText(AnnotatedString(a.code)); saved = "Copied" }
                Spacer(Modifier.width(6.dp))
                GlassChip("Download", Pro.Green) { saved = if (Media.saveTextToDownloads(ctx, a.name, a.code)) "Saved to Downloads/${a.name}" else "Couldn't save" }
            }
            saved?.let { Text(it, color = Pro.Dim, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, top = 6.dp)) }
            Spacer(Modifier.height(10.dp))
            // tabs
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                tabs.forEach { t ->
                    val on = t == tab
                    Text(
                        t, color = if (on) Pro.Ink else Pro.Dim, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) Pro.Zinc800 else Color.Transparent)
                            .clickable { tabPick = t }.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                if (tab == "Diff") {
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (changesOnly) "Changes only" else "Full file", color = Pro.Dim, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { changesOnly = !changesOnly }.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 560.dp).padding(horizontal = 10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF010409)).border(1.dp, Pro.GlassLine, RoundedCornerShape(10.dp))) {
                when (tab) {
                    "Diff" -> DiffView(if (a.isDiff && prev == null) Artifacts.parseUnified(a.code) else Artifacts.diff(prev.orEmpty(), a.code), changesOnly)
                    "Live Preview", "Diagram" -> Artifacts.previewHtml(a)?.let { PreviewWeb(it) }
                    else -> NumberedCode(a.code)
                }
            }
        }
    }
}

@Composable
private fun NumberedCode(code: String) {
    val lines = code.lines()
    val digits = lines.size.toString().length
    Row(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp)) {
            lines.indices.forEach { i -> Text("${i + 1}".padStart(digits), color = Color(0xFF484F58), fontSize = 12.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace) }
        }
        Box(Modifier.width(1.dp).heightIn(min = 20.dp).background(Pro.GlassLine))
        Text(
            highlight(code), color = Pro.Ink, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace, softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 10.dp, end = 12.dp)
        )
    }
}

@Composable
private fun DiffView(lines: List<Artifacts.DiffLine>, changesOnly: Boolean) {
    val shown = if (!changesOnly) lines else lines.filterIndexed { i, l ->
        l.kind != ' ' || (maxOf(0, i - 2)..minOf(lines.size - 1, i + 2)).any { lines[it].kind != ' ' }
    }
    val added = lines.count { it.kind == '+' }
    val removed = lines.count { it.kind == '-' }
    Column(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Text("+$added  −$removed", color = Pro.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(start = 10.dp, bottom = 6.dp))
        shown.forEach { l ->
            val (bg, fg, sign) = when (l.kind) {
                '+' -> Triple(Color(0x3323863A), Color(0xFFAFF5B4), "+")
                '-' -> Triple(Color(0x33DA3633), Color(0xFFFFDCD7), "−")
                '@' -> Triple(Color(0x221F6FEB), Color(0xFF79C0FF), " ")
                else -> Triple(Color.Transparent, Color(0xFFC9D1D9), " ")
            }
            Row(Modifier.background(bg).padding(horizontal = 8.dp)) {
                Text((l.oldNo?.toString() ?: "").padStart(4), color = Color(0xFF484F58), fontSize = 11.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
                Text((l.newNo?.toString() ?: "").padStart(4), color = Color(0xFF484F58), fontSize = 11.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
                Text(" $sign ", color = fg, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
                Text(l.text, color = fg, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace, softWrap = false)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PreviewWeb(html: String) {
    AndroidView(
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                setBackgroundColor(android.graphics.Color.parseColor("#0D1117"))
            }
        },
        update = { wv ->
            if (wv.tag != html) {
                wv.tag = html
                wv.loadDataWithBaseURL("https://preview.maginx.app/", html, "text/html", "utf-8", null)
            }
        },
        modifier = Modifier.fillMaxWidth().height(520.dp)
    )
}
