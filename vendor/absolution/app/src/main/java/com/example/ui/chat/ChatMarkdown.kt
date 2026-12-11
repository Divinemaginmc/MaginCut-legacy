package com.example.ui.chat

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Tiny chat markdown: **bold**, __bold__, *italic* / _italic_ and `code`, so AI replies stop showing
 * raw asterisks ("**490 → 470**"). Unmatched markers are left as typed. Pure parsing lives in
 * [ChatMarkdownParser] (JVM-testable); this just maps spans to Compose styles.
 */
object ChatMarkdown {
    fun render(text: String): AnnotatedString {
        val spans = ChatMarkdownParser.parse(text)
        if (spans.size == 1 && spans[0].style == ChatMarkdownParser.Style.PLAIN) return AnnotatedString(spans[0].text)
        return buildAnnotatedString {
            spans.forEach { s ->
                when (s.style) {
                    ChatMarkdownParser.Style.PLAIN -> append(s.text)
                    ChatMarkdownParser.Style.BOLD -> withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(s.text) }
                    ChatMarkdownParser.Style.ITALIC -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.text) }
                    ChatMarkdownParser.Style.CODE -> withStyle(SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) { append(s.text) }
                }
            }
        }
    }
}

object ChatMarkdownParser {
    enum class Style { PLAIN, BOLD, ITALIC, CODE }
    data class Span(val text: String, val style: Style)

    fun parse(text: String): List<Span> {
        if (text.none { it == '*' || it == '_' || it == '`' }) return listOf(Span(text, Style.PLAIN))
        val out = ArrayList<Span>()
        val plain = StringBuilder()
        fun flush() { if (plain.isNotEmpty()) { out += Span(plain.toString(), Style.PLAIN); plain.clear() } }
        var i = 0
        while (i < text.length) {
            val rest = text.length - i
            val m2 = if (rest >= 2) text.substring(i, i + 2) else ""
            val (marker, style) = when {
                m2 == "**" || m2 == "__" -> m2 to Style.BOLD
                text[i] == '`' -> "`" to Style.CODE
                (text[i] == '*' || text[i] == '_') && wordStart(text, i) -> text[i].toString() to Style.ITALIC
                else -> "" to Style.PLAIN
            }
            if (marker.isNotEmpty()) {
                val close = text.indexOf(marker, i + marker.length)
                val inner = if (close > i + marker.length) text.substring(i + marker.length, close) else ""
                // A real span: non-empty, not padded with spaces, on one line.
                if (inner.isNotEmpty() && !inner.startsWith(' ') && !inner.endsWith(' ') && '\n' !in inner) {
                    flush()
                    out += Span(inner, style)
                    i = close + marker.length
                    continue
                }
            }
            plain.append(text[i]); i++
        }
        flush()
        return out.ifEmpty { listOf(Span("", Style.PLAIN)) }
    }

    /** Single * or _ only opens italics at a word start (keeps "snake_case" and "2*3*4" intact). */
    private fun wordStart(t: String, i: Int): Boolean =
        (i == 0 || !t[i - 1].isLetterOrDigit()) && i + 1 < t.length && !t[i + 1].isWhitespace()
}
