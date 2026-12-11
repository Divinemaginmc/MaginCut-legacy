package com.absolute.maginx.ui

import androidx.compose.foundation.background
import coil.compose.SubcomposeAsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Block-level Markdown pieces (pure; unit-tested via [MdParser]). */
sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Para(val text: String) : MdBlock()
    data class Bullet(val text: String, val ordered: String?, val indent: Int) : MdBlock()
    data class Code(val lang: String, val code: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Table(val rows: List<List<String>>) : MdBlock()
    /** ```stats block: "Label: Value" lines, shown as big-number cards. */
    data class Stats(val items: List<Pair<String, String>>) : MdBlock()
    /** ```image block: a concept-art prompt drawn inline. [ready] = the fence is closed (never draw half a prompt). */
    data class Image(val prompt: String, val ready: Boolean) : MdBlock()
    /** A real image link written as ![alt](https://...): memes, QR codes, charts, avatars, cover art from the plugins.
     *  [title] (from ![alt](url "title")) is shown as a small source badge, like "pinterest". */
    data class Picture(val alt: String, val url: String, val title: String = "") : MdBlock()
    /** A picture code ([[pic:p1]] / [[web: words]]) still being swapped for its picture (see ai/Pictures). */
    data class Pending(val kind: String, val label: String) : MdBlock()
    /** ```chat block: texts / DMs drawn as a phone chat card. */
    data class Chat(val lines: List<ChatLine>) : MdBlock()
    object Rule : MdBlock()
}

/** One line of a ```chat card: a message ([name] + optional [time]) or a small caption between messages. */
data class ChatLine(val name: String, val time: String, val text: String, val caption: Boolean = false)

object MdParser {
    private val ordered = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val bullet = Regex("^(\\s*)[-*•]\\s+(.*)$")
    /** An image alone on its line. The link may contain spaces (chart configs), so take everything up to the last ')'. */
    private val imgLine = Regex("""^!\[([^\]]*)]\(((?:https?|file)://.+)\)$""")
    private val imgInline = Regex("""!\[([^\]]*)]\(((?:https?|file)://[^\s)]+)(?:\s+"([^"]*)")?\)""")
    /** A trailing  "title"  inside the link: the source badge. */
    private val titled = Regex("""^(\S+)\s+"([^"]{0,60})"$""")
    private val chatMsg = Regex("""^\**([^:*()\[\]]{1,40}?)\**\s*(?:\(([^)]{1,24})\))?\s*:\s*(.+)$""")

    private fun picture(alt: String, url: String, title: String = ""): MdBlock.Picture {
        val u = url.trim()
        val m = if (title.isEmpty()) titled.find(u) else null
        return if (m != null) MdBlock.Picture(alt.trim(), m.groupValues[1], m.groupValues[2].trim())
        else MdBlock.Picture(alt.trim(), u.replace(" ", "%20"), title.trim())
    }

    /** ```chat body -> lines. "Name (11:47 PM): text" or "Name: text"; "~ The next morning" is a caption. */
    fun parseChat(body: String): List<ChatLine> {
        val out = mutableListOf<ChatLine>()
        body.lines().forEach { raw ->
            val t = raw.trim()
            if (t.isEmpty()) return@forEach
            if (t.startsWith("~") || t == "---" || (t.startsWith("--") && t.endsWith("--"))) {
                val c = t.trim('~', '-', ' ', '*', '_')
                if (c.isNotEmpty()) out += ChatLine("", "", c, caption = true)
                return@forEach
            }
            val m = chatMsg.find(t)
            if (m != null && m.groupValues[1].isNotBlank()) {
                out += ChatLine(m.groupValues[1].trim(), m.groupValues[2].trim(), m.groupValues[3].trim())
            } else if (out.isNotEmpty() && !out.last().caption) {
                val last = out.removeAt(out.size - 1)
                out += last.copy(text = last.text + "\n" + t)
            } else out += ChatLine("", "", t, caption = true)
        }
        return out.take(80)
    }

    fun parse(src: String): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        val lines = src.replace("\r", "").split('\n')
        var i = 0
        val para = StringBuilder()
        fun flush() {
            if (para.isNotBlank()) out += MdBlock.Para(para.toString().trim())
            para.clear()
        }
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trim()
            when {
                t.startsWith("```") -> {
                    flush()
                    val lang = t.removePrefix("```").trim()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        if (code.isNotEmpty()) code.append('\n')
                        code.append(lines[i])
                        i++
                    }
                    val closed = i < lines.size
                    out += when (lang.lowercase()) {
                        "stats" -> MdBlock.Stats(
                            code.lines().mapNotNull { l ->
                                val k = l.substringBefore(':', "").trim().trim('-', '*', ' ')
                                val v = l.substringAfter(':', "").trim()
                                if (k.isEmpty() || v.isEmpty()) null else k to v
                            }.take(8)
                        )
                        "image" -> MdBlock.Image(code.toString().trim().replace('\n', ' '), closed && code.isNotBlank())
                        "chat" -> MdBlock.Chat(parseChat(code.toString()))
                        else -> MdBlock.Code(lang, code.toString())
                    }
                }
                t.isEmpty() -> flush()
                t.startsWith("#") && t.trimStart('#').startsWith(" ") -> {
                    flush()
                    val level = t.takeWhile { it == '#' }.length.coerceAtMost(4)
                    out += MdBlock.Heading(level, t.drop(level).trim())
                }
                t == "---" || t == "***" || t == "___" -> { flush(); out += MdBlock.Rule }
                imgLine.matches(t) -> {
                    flush()
                    val m = imgLine.find(t)!!
                    out += picture(m.groupValues[1], m.groupValues[2])
                }
                com.absolute.maginx.ai.Pictures.tokenLine.matches(t) -> {
                    flush()
                    val m = com.absolute.maginx.ai.Pictures.tokenLine.find(t)!!
                    out += MdBlock.Pending(if (m.groupValues[1].equals("web", true)) "web" else "pic", m.groupValues[2].trim())
                }
                t.startsWith(">") -> { flush(); out += MdBlock.Quote(t.removePrefix(">").trim()) }
                t.startsWith("|") && t.endsWith("|") -> {
                    flush()
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        val r = lines[i].trim().trim('|').split('|').map { it.trim() }
                        if (!r.all { cell -> cell.isNotEmpty() && cell.all { it == '-' || it == ':' } }) rows += r
                        i++
                    }
                    i--
                    out += MdBlock.Table(rows)
                }
                ordered.matches(line) -> {
                    flush()
                    val m = ordered.find(line)!!
                    out += MdBlock.Bullet(m.groupValues[3], m.groupValues[2], m.groupValues[1].length / 2)
                }
                bullet.matches(line) -> {
                    flush()
                    val m = bullet.find(line)!!
                    val img = imgLine.find(m.groupValues[2].trim())
                    out += if (img != null) picture(img.groupValues[1], img.groupValues[2]) else MdBlock.Bullet(m.groupValues[2], null, m.groupValues[1].length / 2)
                }
                imgInline.containsMatchIn(line) -> {
                    // Images inside a sentence: text before goes into the paragraph, each image gets its own block.
                    var last = 0
                    for (m in imgInline.findAll(line)) {
                        val before = line.substring(last, m.range.first).trim()
                        if (before.isNotEmpty()) { if (para.isNotEmpty()) para.append('\n'); para.append(before) }
                        flush()
                        out += picture(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                        last = m.range.last + 1
                    }
                    val rest = line.substring(last).trim()
                    if (rest.isNotEmpty()) para.append(rest)
                }
                else -> {
                    if (para.isNotEmpty()) para.append('\n')
                    para.append(line.trimEnd())
                }
            }
            i++
        }
        flush()
        return out
    }
}

private val inlineRx = Regex("(\\*\\*[^*]+\\*\\*|`[^`]+`|\\[[^\\]]+\\]\\([^)]+\\)|https?://[^\\s<>\"'`\\[\\]{}|\\\\^]+|\\*[^*\\s][^*]*\\*|\\[\\d+\\])")

private val chipStyle = SpanStyle(color = Color(0xFF9EC3FF), background = Color(0xFF16263F), fontSize = 13.sp, fontWeight = FontWeight.Medium)

/** A tappable link: research citations and bare links become small chips with short labels ([Links.short]). */
private fun AnnotatedString.Builder.appendLink(label: String, rawUrl: String, clickable: Boolean) {
    val url = rawUrl.trim().substringBefore(' ')
    val shown = Links.label(label, url)
    val chip = Links.isChip(shown)
    val style = if (chip) chipStyle else SpanStyle(color = Mx.Blue, textDecoration = TextDecoration.Underline)
    val text = if (chip) "\u2009$shown\u2009" else shown
    if (!clickable || !(url.startsWith("https://") || url.startsWith("http://"))) {
        withStyle(style) { append(text) }
        return
    }
    withLink(LinkAnnotation.Url(url, TextLinkStyles(style = style, pressedStyle = SpanStyle(background = Color(0xFF24426E))))) { append(text) }
}

fun mdInline(text: String, onLink: Boolean = true): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in inlineRx.findAll(text)) {
        append(text.substring(last, m.range.first))
        val s = m.value
        when {
            s.startsWith("**") -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.removeSurrounding("**")) }
            s.startsWith("`") -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF2B2B2B), fontSize = 14.sp)) {
                append(" " + s.removeSurrounding("`") + " ")
            }
            s.startsWith("[") && s.contains("](") -> {
                val label = s.substring(1, s.indexOf("]("))
                appendLink(label, s.substring(s.indexOf("](") + 2, s.length - 1), onLink)
            }
            s.startsWith("http") -> {
                // A bare link glued into the text: short tappable chip; sentence punctuation stays text.
                val url = Links.trimUrl(s)
                appendLink("", url, onLink)
                append(s.substring(url.length))
            }
            s.startsWith("[") -> withStyle(SpanStyle(color = Mx.Sub, fontSize = 12.sp)) { append(s) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.removeSurrounding("*")) }
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

/** True while the reply is still streaming or its pictures are still being found (placeholders instead of codes). */
val LocalPicsBusy = androidx.compose.runtime.compositionLocalOf { false }

/** Opens a picture saved on the phone (drawn pictures) in the app's viewer. */
val LocalOpenImage = androidx.compose.runtime.compositionLocalOf<((String) -> Unit)?> { null }

@Composable
fun Markdown(text: String, modifier: Modifier = Modifier, previous: Map<String, String> = emptyMap()) {
    val blocks = androidx.compose.runtime.remember(text) { MdParser.parse(text) }
    val artifacts = remember(text) { com.absolute.maginx.ai.Artifacts.extract(text) }
    InAppLinks {
        SelectionContainer {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val groups = remember(blocks) { boardGroups(blocks) }
                groups.forEach { g ->
                    if (g.size > 1) MoodBoard(g.filterIsInstance<MdBlock.Picture>()) else MdBlockView(g[0], artifacts, previous)
                }
            }
        }
    }
}

@Composable
private fun MdBlockView(b: MdBlock, artifacts: List<com.absolute.maginx.ai.Artifacts.Artifact> = emptyList(), previous: Map<String, String> = emptyMap()) {
    when (b) {
        is MdBlock.Heading -> Text(
            mdInline(b.text),
            color = Mx.Text,
            fontWeight = FontWeight.Bold,
            fontSize = when (b.level) { 1 -> 22.sp; 2 -> 19.sp; else -> 17.sp },
            modifier = Modifier.padding(top = 4.dp)
        )
        is MdBlock.Para -> Text(androidx.compose.runtime.remember(b.text) { mdInline(b.text) }, color = Mx.Text, fontSize = 16.sp, lineHeight = 25.sp)
        is MdBlock.Bullet -> Row(Modifier.padding(start = (b.indent * 16).dp)) {
            Text(if (b.ordered != null) "${b.ordered}." else "•", color = Mx.Text, fontSize = 16.sp, modifier = Modifier.width(24.dp))
            Text(mdInline(b.text), color = Mx.Text, fontSize = 16.sp, lineHeight = 25.sp)
        }
        is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(Mx.Line))
            Spacer(Modifier.width(10.dp))
            Text(mdInline(b.text), color = Mx.Sub, fontSize = 16.sp, fontStyle = FontStyle.Italic)
        }
        is MdBlock.Code -> {
            if (b.lang.equals("mxmonitor", true)) {
                val parsed = remember(b.code) { com.absolute.maginx.termux.TermuxStats.decode(b.code) }
                if (parsed != null) TermuxMonitorCard(parsed.first, parsed.second.first, parsed.second.second)
                else CodeBlock("bash", b.code, artifacts, previous)
            } else {
                // Learning mode: a ```quiz block becomes tappable quiz cards.
                val quiz = remember(b.lang, b.code) { if (b.lang.equals("quiz", true)) com.absolute.maginx.ai.Quiz.parse(b.code) else emptyList() }
                if (quiz.isNotEmpty()) QuizCards(quiz) else CodeBlock(b.lang, b.code, artifacts, previous)
            }
        }
        is MdBlock.Table -> TableBlock(b.rows)
        is MdBlock.Stats -> StatsBlock(b.items)
        is MdBlock.Image -> ConceptImage(b.prompt, b.ready)
        is MdBlock.Picture -> LinkedImage(b.alt, b.url, b.title)
        is MdBlock.Pending -> PendingPicture(b.kind, b.label)
        is MdBlock.Chat -> ChatCard(b.lines)
        MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Mx.Line).padding(top = 1.dp))
    }
}

@Composable
private fun CodeBlock(lang: String, code: String, artifacts: List<com.absolute.maginx.ai.Artifacts.Artifact> = emptyList(), previous: Map<String, String> = emptyMap()) {
    val clip = LocalClipboardManager.current
    val openTermux = LocalOpenTermux.current
    val runnable = isRunnableHtml(lang, code)
    val preview = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val sheet = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (preview.value) HtmlPreviewDialog(code) { preview.value = false }
    val trimmed = code.trimEnd('\n')
    val isTerm = lang.equals("bash", true) && (trimmed.startsWith("$ ") || trimmed.startsWith("[1/"))
    val found = artifacts.indexOfFirst { it.code == trimmed }
    val items = if (found >= 0) artifacts else listOf(com.absolute.maginx.ai.Artifacts.Artifact("snippet.${lang.ifBlank { "txt" }}", lang.lowercase(), trimmed))
    val me = items[maxOf(found, 0)]
    if (sheet.value) ArtifactSheet(items, maxOf(found, 0), previous) { sheet.value = false }
    val changed = previous[me.name]?.let { it != me.code } == true

    // Borderless obsidian surface matching AgentDrawer & the concept art (zero harsh grey outline).
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (isTerm) Color(0xFF050A14) else Color(0xFF08101E))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when {
                    isTerm -> "termux"
                    me.name.startsWith("snippet") -> lang.ifBlank { "code" }
                    else -> me.name
                },
                color = if (isTerm) Mx.Brand.copy(alpha = 0.85f) else Pro.Dim,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (changed) {
                Text("● changed", color = Pro.Amber, fontSize = 11.sp)
                Spacer(Modifier.width(10.dp))
            }
            if (isTerm && openTermux != null) {
                val readyCmd = trimmed.lineSequence()
                    .firstOrNull { it.startsWith("▶ ready: ") }?.removePrefix("▶ ready: ")?.trim()
                    ?: ""
                Text(
                    "⤢ Live Termux",
                    color = Mx.Brand,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Brand.copy(alpha = 0.14f))
                        .clickable { openTermux(readyCmd) }.padding(horizontal = 9.dp, vertical = 3.dp)
                )
                Spacer(Modifier.width(8.dp))
            } else {
                Text(
                    "⤢ Open", color = Pro.Green, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { sheet.value = true }.padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            if (runnable) {
                Text(
                    "▶ Preview", color = Mx.Blue, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { preview.value = true }.padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
            Row(
                Modifier.clickable { clip.setText(AnnotatedString(com.absolute.maginx.termux.TermuxTools.stripAnsi(code))) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.ContentCopy, null, tint = Mx.Sub, modifier = Modifier.padding(end = 4.dp).size(13.dp))
                Text("Copy", color = Mx.Sub, fontSize = 11.5.sp)
            }
        }
        // A ```bash capture from Termux carries ANSI colors: render them like a real terminal (MAGIN X vibe)
        // instead of dumping escape codes. Other code keeps the syntax highlight.
        if (lang.equals("bash", true) && (code.contains('\u001B') || isTerm)) {
            Text(
                termSpans(com.absolute.maginx.termux.TermuxTools.cleanTerminal(code.trimEnd('\n'))),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
            )
        } else {
            Text(
                highlight(code.trimEnd('\n')),
                color = Pro.Ink,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
            )
        }
    }
}

/** Termux's palette (close to the phone's default): SGR 30-37 / 90-97 on the dark panel. */
private val TERM_FG = mapOf(
    30 to Color(0xFF6E7681), 31 to Color(0xFFFF6B6B), 32 to Color(0xFF5AF78E), 33 to Color(0xFFF3F99D),
    34 to Color(0xFF6C9EF8), 35 to Color(0xFFFF7AC6), 36 to Color(0xFF5AC8FA), 37 to Color(0xFFE6E6E6),
    90 to Color(0xFF8B949E), 91 to Color(0xFFFF7B72), 92 to Color(0xFF7EE787), 93 to Color(0xFFFFEA7F),
    94 to Color(0xFF79C0FF), 95 to Color(0xFFD2A8FF), 96 to Color(0xFF76E4EA), 97 to Color(0xFFFFFFFF)
)

/** Turns a terminal capture (SGR color codes already kept by [TermuxTools.cleanTerminal]) into styled text. */
private fun termSpans(text: String): AnnotatedString {
    val sb = AnnotatedString.Builder()
    val run = StringBuilder()
    var fg: Color? = null
    var bold = false
    fun flush() {
        if (run.isNotEmpty()) {
            val s = run.toString()
            val autoColor = when {
                fg != null -> fg
                s.startsWith("$ ") || s.contains("\n$ ") -> Color(0xFF79C0FF)
                s.contains("✓ done") -> Color(0xFF5AF78E)
                s.contains("✖ exit") || s.contains("✖ ") -> Color(0xFFFF6B6B)
                else -> Pro.Ink
            }
            val style = SpanStyle(color = autoColor ?: Pro.Ink, fontWeight = if (bold) FontWeight.Bold else null)
            sb.withStyle(style) { append(s) }
            run.setLength(0)
        }
    }
    var i = 0
    while (i < text.length) {
        if (text[i] == '\u001B') {
            val m = Regex("\\u001B\\[([0-9;]*)m").find(text, i)
            if (m != null && m.range.first == i) {
                flush()
                val codes = m.groupValues[1].split(';').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }
                if (codes.isEmpty()) { fg = null; bold = false }
                for (cd in codes) when (cd) {
                    0 -> { fg = null; bold = false }
                    1 -> bold = true
                    22 -> bold = false
                    39 -> fg = null
                    else -> if ((cd in 30..37) || (cd in 90..97)) fg = TERM_FG[cd]
                }
                i = m.range.last + 1
                continue
            }
        }
        run.append(text[i])
        i++
    }
    flush()
    return sb.toAnnotatedString()
}

@Composable
private fun TableBlock(rows: List<List<String>>) {
    if (rows.isEmpty()) return
    val cols = rows.maxOf { it.size }
    Column(
        Modifier.clip(RoundedCornerShape(10.dp)).background(Mx.Surface).horizontalScroll(rememberScrollState())
    ) {
        rows.forEachIndexed { r, row ->
            Row(Modifier.background(if (r == 0) Mx.Surface2 else Color.Transparent)) {
                for (c in 0 until cols) {
                    Text(
                        mdInline(row.getOrElse(c) { "" }),
                        color = Mx.Text,
                        fontSize = 14.sp,
                        fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.width(140.dp).padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

/** Big-number cards in a two-column grid (like a "Final production target" panel). */
@Composable
private fun StatsBlock(items: List<Pair<String, String>>) {
    if (items.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mx.Surface)
            .border(1.dp, Mx.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items.chunked(2).forEachIndexed { r, pair ->
            Row(Modifier.fillMaxWidth()) {
                pair.forEachIndexed { c, (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            value, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            color = if (r == 0) Color(0xFF22C55E) else Mx.Text
                        )
                        Text(label, color = Mx.Sub, fontSize = 13.sp)
                    }
                    if (c == 0 && pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Inline concept art from an ```image prompt (free Pollinations endpoint; the same prompt always draws the same art). */
@Composable
private fun ConceptImage(prompt: String, ready: Boolean) {
    val shape = RoundedCornerShape(16.dp)
    val box = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Mx.Surface)
    if (!ready || prompt.isBlank() || LocalPicsBusy.current) {
        // While the reply streams (or MAGIN X is drawing it with the best engine), never start a second drawing.
        Box(box, contentAlignment = Alignment.Center) { Text(if (ready) "Drawing the picture…" else "Sketching concept art…", color = Mx.Sub, fontSize = 13.sp) }
        return
    }
    val url = remember(prompt) {
        val seed = (prompt.hashCode().toLong() and 0x7fffffffL) % 1_000_000L
        "https://image.pollinations.ai/prompt/" + java.net.URLEncoder.encode(prompt.take(700), "UTF-8").replace("+", "%20") +
            "?width=1024&height=576&nologo=true&model=flux&seed=$seed"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SubcomposeAsyncImage(
            model = url, contentDescription = prompt, contentScale = ContentScale.Crop, modifier = box,
            loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Drawing concept art…", color = Mx.Sub, fontSize = 13.sp) } },
            error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Concept art unavailable right now", color = Mx.Faint, fontSize = 13.sp) } }
        )
        Text(prompt, color = Mx.Faint, fontSize = 12.sp, maxLines = 2)
    }
}

/** An image the answer links to (meme, QR code, chart, avatar, cover art, a skill's picture, a web photo, a drawing).
 *  Tap to open it. [title] is the small source badge (bottom-left, like ChatGPT's "pinterest"). */
/** 3+ pictures in a row (the Creative Director's mood board) become one swipeable board; everything else stays one block each. */
internal fun boardGroups(blocks: List<MdBlock>): List<List<MdBlock>> {
    val out = mutableListOf<List<MdBlock>>()
    var run = mutableListOf<MdBlock>()
    fun flush() {
        if (run.size >= 3) out += run.toList() else run.forEach { out += listOf(it) }
        run = mutableListOf()
    }
    blocks.forEach { b -> if (b is MdBlock.Picture) run.add(b) else { flush(); out += listOf(b) } }
    flush()
    return out
}

/** Swipeable mood board: reference pictures side by side, each with its source badge. */
@Composable
private fun MoodBoard(pics: List<MdBlock.Picture>) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pics.forEach { p -> Box(Modifier.width(250.dp)) { LinkedImage(p.alt, p.url, p.title) } }
        }
        Text("Swipe for more  ·  ${pics.size} references", color = Mx.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Quiz cards: tap an answer, see right or wrong and why, then a score. */
@Composable
private fun QuizCards(qs: List<com.absolute.maginx.ai.Quiz.Question>) {
    val picked = remember(qs) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("🧠 Quick quiz", color = Mx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        qs.forEachIndexed { qi, q ->
            val choice = picked[qi]
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mx.Surface2).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${qi + 1}. " + q.q, color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                q.options.forEachIndexed { oi, opt ->
                    val right = oi == q.answer
                    val bg = when {
                        choice == null -> Mx.Pill
                        right -> Color(0xFF1B4D2E)
                        oi == choice -> Color(0xFF5A1E1E)
                        else -> Mx.Pill
                    }
                    val mark = when {
                        choice == null -> ('A' + oi).toString()
                        right -> "✓"
                        oi == choice -> "✗"
                        else -> ('A' + oi).toString()
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
                            .clickable(enabled = choice == null) { picked[qi] = oi }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(mark, color = Mx.Sub, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                        Text(opt, color = Mx.Text, fontSize = 15.sp)
                    }
                }
                if (choice != null) {
                    Text(
                        (if (choice == q.answer) "✅ Correct! " else "❌ Not quite. The answer is ${'A' + q.answer}. ") + q.why,
                        color = Mx.Sub, fontSize = 14.sp, lineHeight = 20.sp
                    )
                }
            }
        }
        if (picked.size == qs.size && qs.isNotEmpty()) {
            val score = qs.indices.count { picked[it] == qs[it].answer }
            Text(
                "Score: $score / ${qs.size}" + when { score == qs.size -> "  🏆 Perfect!"; score * 2 >= qs.size -> "  💪 Nice!"; else -> "  📚 Ask me to explain the ones you missed." },
                color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
            )
            Text(
                "Try again", color = Mx.Blue, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { picked.clear() }.padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun LinkedImage(alt: String, url: String, title: String = "") {
    val uri = LocalUriHandler.current
    val open = LocalOpenImage.current
    // Web pictures open in MAGIN X's own browser directly (not via whatever UriHandler wraps this); links that must
    // leave the app (Links.external) and the case where no app shell provides a browser still use the phone's.
    val openLink = LocalOpenLink.current
    val openWeb: () -> Unit = { if (openLink != null && !Links.external(url)) openLink(url) else runCatching { uri.openUri(url) } }
    val shape = RoundedCornerShape(14.dp)
    val local = url.startsWith("file://")
    val path = if (local) runCatching { java.net.URI(url).path }.getOrNull() ?: url.removePrefix("file://") else ""
    Box(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
        SubcomposeAsyncImage(
            model = if (local) java.io.File(path) else url, contentDescription = alt.ifBlank { "image" }, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(shape)
                .clickable { if (local) open?.invoke(path) else openWeb() },
            loading = {
                Box(Modifier.fillMaxWidth().height(180.dp).background(Mx.Surface), contentAlignment = Alignment.Center) {
                    Text(if (alt.isBlank()) "Loading image…" else "Loading $alt…", color = Mx.Sub, fontSize = 13.sp)
                }
            },
            error = {
                Box(Modifier.fillMaxWidth().height(64.dp).background(Mx.Surface), contentAlignment = Alignment.Center) {
                    Text(if (local) "This picture is on another phone" else "Image unavailable — tap to open the link", color = Mx.Faint, fontSize = 13.sp)
                }
            }
        )
        if (title.isNotBlank()) {
            Text(
                title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(50))
                    .background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/** A picture code waiting for its picture. Once the reply is done and nothing was found, it disappears. */
@Composable
private fun PendingPicture(kind: String, label: String) {
    if (!LocalPicsBusy.current) return
    Box(
        Modifier.widthIn(max = 460.dp).fillMaxWidth().height(160.dp).clip(RoundedCornerShape(14.dp)).background(Mx.Surface),
        contentAlignment = Alignment.Center
    ) {
        Text(if (kind == "web") "Finding a photo of $label…" else "Adding a picture…", color = Mx.Sub, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
    }
}

private val chatTints = listOf(Color(0xFFE9D5FF), Color(0xFFBFDBFE), Color(0xFFBBF7D0), Color(0xFFFDE68A), Color(0xFFFECACA), Color(0xFFC7D2FE))

/** Texts / DMs as a phone chat card: avatar, name, time, message; captions like "The next morning" between them. */
@Composable
private fun ChatCard(lines: List<ChatLine>) {
    if (lines.isEmpty()) return
    val names = remember(lines) { lines.filter { !it.caption }.map { it.name }.distinct() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Mx.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        lines.forEachIndexed { i, l ->
            if (l.caption) {
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Mx.Line))
                Text(l.text, color = Mx.Sub, fontSize = 13.sp)
            } else {
                Row(verticalAlignment = Alignment.Top) {
                    val tint = chatTints[(names.indexOf(l.name).coerceAtLeast(0)) % chatTints.size]
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(tint), contentAlignment = Alignment.Center) {
                        Text(l.name.take(1).uppercase(), color = Color(0xFF3B0764), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(l.name, color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (l.time.isNotBlank()) Text(l.time, color = Mx.Faint, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(mdInline(l.text), color = Mx.Text, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                }
            }
        }
    }
}
