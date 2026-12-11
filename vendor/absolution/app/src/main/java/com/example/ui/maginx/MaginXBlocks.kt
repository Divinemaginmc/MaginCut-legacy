package com.example.ui.maginx

/**
 * v-2:5 MAGIN-X answers: splits a reply into blocks so headings, lists, code and tables render properly
 * (inline **bold** / _italic_ / `code` is still handled by ChatMarkdown inside each block). Pure Kotlin.
 */
object MaginXBlocks {
    sealed class Block {
        data class Heading(val level: Int, val text: String) : Block()
        data class Bullet(val text: String, val indent: Int) : Block()
        data class Numbered(val number: String, val text: String) : Block()
        data class Code(val language: String, val code: String) : Block()
        data class Table(val rows: List<List<String>>) : Block()
        data class Quote(val text: String) : Block()
        data class Paragraph(val text: String) : Block()
        object Rule : Block()
    }

    private val heading = Regex("^(#{1,6})\\s+(.+)$")
    private val bullet = Regex("^(\\s*)[-*•]\\s+(.+)$")
    private val numbered = Regex("^\\s*(\\d{1,3})[.)]\\s+(.+)$")
    private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

    fun parse(text: String): List<Block> {
        val out = ArrayList<Block>()
        val lines = text.replace("\r\n", "\n").split("\n")
        val para = StringBuilder()
        fun flushPara() {
            if (para.isNotBlank()) out += Block.Paragraph(para.toString().trim())
            para.setLength(0)
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushPara()
                    val lang = trimmed.removePrefix("```").trim()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        if (code.isNotEmpty()) code.append('\n')
                        code.append(lines[i])
                        i++
                    }
                    out += Block.Code(lang, code.toString())
                }
                trimmed.isEmpty() -> flushPara()
                trimmed.startsWith("|") && i + 1 < lines.size && tableSep.matches(lines[i + 1]) -> {
                    flushPara()
                    val rows = ArrayList<List<String>>()
                    rows += cells(trimmed)
                    i += 2
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        rows += cells(lines[i].trim())
                        i++
                    }
                    out += Block.Table(rows)
                    continue
                }
                rule.matches(line) -> { flushPara(); out += Block.Rule }
                heading.matches(trimmed) -> {
                    flushPara()
                    val m = heading.find(trimmed)!!
                    out += Block.Heading(m.groupValues[1].length, m.groupValues[2].trim().trimEnd('#').trim())
                }
                bullet.matches(line) -> {
                    flushPara()
                    val m = bullet.find(line)!!
                    out += Block.Bullet(m.groupValues[2].trim(), (m.groupValues[1].length / 2).coerceAtMost(3))
                }
                numbered.matches(line) -> {
                    flushPara()
                    val m = numbered.find(line)!!
                    out += Block.Numbered(m.groupValues[1], m.groupValues[2].trim())
                }
                trimmed.startsWith(">") -> { flushPara(); out += Block.Quote(trimmed.trimStart('>').trim()) }
                else -> {
                    if (para.isNotEmpty()) para.append('\n')
                    para.append(trimmed)
                }
            }
            i++
        }
        flushPara()
        return out
    }

    private fun cells(row: String): List<String> =
        row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
}
