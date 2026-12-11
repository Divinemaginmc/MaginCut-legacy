package com.absolute.maginx.plugins

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

/**
 * Pulls the text out of a PDF without any library (Android has no PDF text API). Handles what real-world PDFs from
 * Word, Google Docs, Chrome "Save as PDF", LaTeX and fpdf use: Flate-compressed content streams, object streams
 * (PDF 1.5+), Tj / TJ / ' / " text operators, literal and hex strings, and ToUnicode CMaps for embedded (CID) fonts.
 * Scanned (image-only) PDFs have no text; [extract] then returns an empty string.
 */
object PdfText {

    private class Obj(val dict: String, val stream: ByteArray?)
    private class Name(val v: String)

    fun isPdf(bytes: ByteArray): Boolean = bytes.size > 5 && String(bytes, 0, 5, Charsets.ISO_8859_1) == "%PDF-"

    fun extract(bytes: ByteArray, maxChars: Int = 200_000): String {
        if (!isPdf(bytes)) return ""
        val objs = parseObjects(bytes)
        // Font name -> ToUnicode map, from every /Font resource dictionary we can find.
        val cmaps = HashMap<Int, Map<Int, String>>()
        fun cmapOf(ref: Int): Map<Int, String>? = cmaps.getOrPut(ref) {
            val o = objs[ref] ?: return null
            val data = decode(o) ?: return null
            parseCMap(String(data, Charsets.ISO_8859_1))
        }
        val fontByName = HashMap<String, Map<Int, String>>()
        val fontWidth = HashMap<String, Int>() // bytes per glyph code (2 for Identity-H CID fonts)
        val fontDictRx = Regex("""/Font\s*<<(.*?)>>""", RegexOption.DOT_MATCHES_ALL)
        val entryRx = Regex("""/([^\s/<>\[\]()]+)\s+(\d+)\s+\d+\s+R""")
        val fontRefRx = Regex("""/Font\s+(\d+)\s+\d+\s+R""")
        fun scanFonts(dictText: String) {
            entryRx.findAll(dictText).forEach { m ->
                val name = m.groupValues[1]
                val fo = objs[m.groupValues[2].toInt()] ?: return@forEach
                val tu = Regex("""/ToUnicode\s+(\d+)\s+\d+\s+R""").find(fo.dict)?.groupValues?.get(1)?.toInt()
                tu?.let { cmapOf(it) }?.let { map -> fontByName[name] = map }
                fontWidth[name] = if (fo.dict.contains("/Type0") || fo.dict.contains("Identity-H")) 2 else 1
            }
        }
        objs.values.forEach { o ->
            fontDictRx.findAll(o.dict).forEach { scanFonts(it.groupValues[1]) }
            fontRefRx.findAll(o.dict).forEach { m -> objs[m.groupValues[1].toInt()]?.let { scanFonts(it.dict) } }
        }
        // Content streams in page order when we can find the page tree, else every stream that has text operators.
        val pageContents = ArrayList<Int>()
        objs.entries.sortedBy { it.key }.forEach { (_, o) ->
            if (Regex("""/Type\s*/Page(?![s\w])""").containsMatchIn(o.dict)) {
                val c = Regex("""/Contents\s*(\[[^\]]*]|\d+\s+\d+\s+R)""").find(o.dict)?.groupValues?.get(1).orEmpty()
                Regex("""(\d+)\s+\d+\s+R""").findAll(c).forEach { pageContents += it.groupValues[1].toInt() }
            }
        }
        val streams = (if (pageContents.isNotEmpty()) pageContents.mapNotNull { objs[it] } else objs.values.filter { it.stream != null && !it.dict.contains("/Font") })
        // Form XObjects (text drawn inside reusable forms, common in scanned-then-OCR'd and "printed to PDF" files).
        val xobjByName = HashMap<String, Int>()
        val xDictRx = Regex("""/XObject\s*<<(.*?)>>""", RegexOption.DOT_MATCHES_ALL)
        objs.values.forEach { o -> xDictRx.findAll(o.dict).forEach { d -> entryRx.findAll(d.groupValues[1]).forEach { m -> xobjByName[m.groupValues[1]] = m.groupValues[2].toInt() } } }
        val formsSeen = HashSet<Int>()
        val formText: (String) -> String? = { name ->
            val num = xobjByName[name]
            val fo = num?.let { objs[it] }
            if (num == null || fo == null || !fo.dict.contains("/Form") || formsSeen.size > 500 || !formsSeen.add(num)) null
            else decode(fo)?.let { String(it, Charsets.ISO_8859_1) }
        }
        val out = StringBuilder()
        for (o in streams) {
            if (out.length >= maxChars) break
            val data = decode(o) ?: continue
            val text = String(data, Charsets.ISO_8859_1)
            if (!text.contains("BT") && !text.contains("Do")) continue
            runText(text, fontByName, fontWidth, out, formText, 0)
            out.append("\n\n")
        }
        return out.toString()
            .replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").replace(Regex("[ \\t]{2,}"), " ")
            .trim().take(maxChars)
    }

    // ------------------------------------------------------------------ objects

    private fun parseObjects(bytes: ByteArray): Map<Int, Obj> {
        val text = String(bytes, Charsets.ISO_8859_1)
        val out = HashMap<Int, Obj>()
        val objRx = Regex("""(\d+)\s+(\d+)\s+obj\b""")
        var m = objRx.find(text)
        while (m != null) {
            val num = m.groupValues[1].toInt()
            val start = m.range.last + 1
            val end = text.indexOf("endobj", start).let { if (it < 0) text.length else it }
            val body = text.substring(start, end)
            val si = body.indexOf("stream")
            val obj = if (si >= 0 && body.substring(0, si).contains("<<")) {
                var ds = si + 6
                if (ds < body.length && body[ds] == '\r') ds++
                if (ds < body.length && body[ds] == '\n') ds++
                val dict = body.substring(0, si)
                val len = Regex("""/Length\s+(\d+)(?!\s+\d+\s+R)""").find(dict)?.groupValues?.get(1)?.toIntOrNull()
                val es = body.lastIndexOf("endstream")
                val dataEnd = when {
                    len != null && ds + len <= body.length -> ds + len
                    es > ds -> es
                    else -> body.length
                }
                val abs = start + ds
                Obj(dict, bytes.copyOfRange(abs, start + dataEnd))
            } else Obj(body, null)
            out[num] = obj
            m = objRx.find(text, end)
        }
        // Objects packed inside object streams (/Type /ObjStm).
        out.values.filter { it.dict.contains("/ObjStm") }.toList().forEach { os ->
            val data = decode(os) ?: return@forEach
            val s = String(data, Charsets.ISO_8859_1)
            val n = Regex("""/N\s+(\d+)""").find(os.dict)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
            val first = Regex("""/First\s+(\d+)""").find(os.dict)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
            val nums = s.substring(0, minOf(first, s.length)).trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
            val pairs = nums.chunked(2).filter { it.size == 2 }.take(n)
            pairs.forEachIndexed { i, (objNum, off) ->
                val a = first + off
                val b = if (i + 1 < pairs.size) first + pairs[i + 1][1] else s.length
                if (a in 0..s.length && b in a..s.length && !out.containsKey(objNum)) out[objNum] = Obj(s.substring(a, b), null)
            }
        }
        return out
    }

    private fun decode(o: Obj): ByteArray? {
        var data = o.stream ?: return null
        val f = Regex("""/Filter\s*(\[[^\]]*]|/\w+)""").find(o.dict)?.groupValues?.get(1) ?: return data
        val filters = Regex("/(\\w+)").findAll(f).map { it.groupValues[1] }.toList()
        for (name in filters) {
            data = when (name) {
                "FlateDecode", "Fl" -> inflate(data) ?: return null
                "ASCII85Decode", "A85" -> ascii85(data)
                "ASCIIHexDecode", "AHx" -> asciiHex(data)
                else -> return null // DCT, JPX, LZW, CCITT...: images or rare, skip
            }
        }
        return data
    }

    private fun ascii85(src: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(src.size)
        var s = String(src, Charsets.ISO_8859_1).trim()
        if (s.startsWith("<~")) s = s.drop(2)
        s = s.substringBefore("~>")
        val group = IntArray(5)
        var n = 0
        for (ch in s) {
            if (ch.isWhitespace()) continue
            if (ch == 'z' && n == 0) { repeat(4) { out.write(0) }; continue }
            if (ch < '!' || ch > 'u') continue
            group[n++] = ch - '!'
            if (n == 5) {
                var v = 0L
                for (k in 0 until 5) v = v * 85 + group[k]
                for (k in 3 downTo 0) out.write(((v shr (8 * k)) and 0xff).toInt())
                n = 0
            }
        }
        if (n > 1) {
            for (k in n until 5) group[k] = 84
            var v = 0L
            for (k in 0 until 5) v = v * 85 + group[k]
            for (k in 3 downTo 4 - (n - 1)) out.write(((v shr (8 * k)) and 0xff).toInt())
        }
        return out.toByteArray()
    }

    private fun asciiHex(src: ByteArray): ByteArray {
        val h = String(src, Charsets.ISO_8859_1).substringBefore('>').filter { it.isLetterOrDigit() }
        val e = if (h.length % 2 == 1) h + "0" else h
        return ByteArray(e.length / 2) { e.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    private fun inflate(data: ByteArray): ByteArray? {
        for (nowrap in listOf(false, true)) {
            val inf = Inflater(nowrap)
            try {
                inf.setInput(data)
                val out = ByteArrayOutputStream(data.size * 3)
                val buf = ByteArray(16 * 1024)
                while (!inf.finished()) {
                    val n = inf.inflate(buf)
                    if (n == 0) {
                        if (inf.needsInput() || inf.needsDictionary()) break
                    }
                    out.write(buf, 0, n)
                    if (out.size() > 30_000_000) break
                }
                if (out.size() > 0) return out.toByteArray()
            } catch (_: Exception) {
            } finally {
                inf.end()
            }
        }
        return null
    }

    // ------------------------------------------------------------------ ToUnicode CMaps

    private fun parseCMap(s: String): Map<Int, String> {
        val map = HashMap<Int, String>()
        Regex("""beginbfchar(.*?)endbfchar""", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { blk ->
            Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]*)>""").findAll(blk.groupValues[1]).forEach { m ->
                map[m.groupValues[1].toInt(16)] = utf16(m.groupValues[2])
            }
        }
        Regex("""beginbfrange(.*?)endbfrange""", RegexOption.DOT_MATCHES_ALL).findAll(s).forEach { blk ->
            val body = blk.groupValues[1]
            Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*(<[0-9A-Fa-f]*>|\[[^\]]*])""").findAll(body).forEach { m ->
                val lo = m.groupValues[1].toInt(16)
                val hi = m.groupValues[2].toInt(16)
                val dst = m.groupValues[3]
                if (hi - lo > 65_535) return@forEach
                if (dst.startsWith("[")) {
                    Regex("<([0-9A-Fa-f]*)>").findAll(dst).forEachIndexed { i, d -> map[lo + i] = utf16(d.groupValues[1]) }
                } else {
                    val hex = dst.trim('<', '>')
                    val base = utf16(hex)
                    if (base.isEmpty()) return@forEach
                    val lastCp = base.last().code
                    for (c in lo..hi) map[c] = base.dropLast(1) + (lastCp + (c - lo)).toChar()
                }
            }
        }
        return map
    }

    private fun utf16(hex: String): String {
        if (hex.isEmpty()) return ""
        val h = if (hex.length % 4 != 0) hex.padStart((hex.length + 3) / 4 * 4, '0') else hex
        val sb = StringBuilder()
        var i = 0
        while (i + 4 <= h.length) { sb.append(h.substring(i, i + 4).toInt(16).toChar()); i += 4 }
        return sb.toString()
    }

    // ------------------------------------------------------------------ content stream text

    private fun runText(
        s: String, fonts: Map<String, Map<Int, String>>, widths: Map<String, Int>, out: StringBuilder,
        forms: (String) -> String?, depth: Int
    ) {
        var i = 0
        val n = s.length
        val operands = ArrayList<Any>() // String (decoded bytes as Latin-1) or List<Any> for TJ arrays or Double
        var font = ""
        var lastY: Double? = null
        fun show(raw: String) {
            val cmap = fonts[font]
            val w = widths[font] ?: 1
            if (cmap != null) {
                if (w == 2 || raw.length % 2 == 0 && cmap.keys.any { it > 255 }) {
                    var k = 0
                    while (k + 1 < raw.length) {
                        val code = (raw[k].code shl 8) or raw[k + 1].code
                        out.append(cmap[code] ?: "")
                        k += 2
                    }
                } else raw.forEach { ch -> out.append(cmap[ch.code] ?: winAnsi(ch)) }
            } else raw.forEach { ch -> out.append(winAnsi(ch)) }
        }
        while (i < n) {
            val c = s[i]
            when {
                c == '(' -> { val (str, end) = literal(s, i); operands += str; i = end }
                c == '<' && i + 1 < n && s[i + 1] != '<' -> {
                    val end = s.indexOf('>', i).let { if (it < 0) n else it }
                    operands += hexStr(s.substring(i + 1, end)); i = end + 1
                }
                c == '[' -> {
                    val arr = ArrayList<Any>()
                    i++
                    while (i < n && s[i] != ']') {
                        val ch = s[i]
                        when {
                            ch == '(' -> { val (str, end) = literal(s, i); arr += str; i = end }
                            ch == '<' -> { val end = s.indexOf('>', i).let { if (it < 0) n else it }; arr += hexStr(s.substring(i + 1, end)); i = end + 1 }
                            ch == '-' || ch == '.' || ch.isDigit() -> {
                                val st = i; i++
                                while (i < n && (s[i].isDigit() || s[i] == '.')) i++
                                s.substring(st, i).toDoubleOrNull()?.let { arr += it }
                            }
                            else -> i++
                        }
                    }
                    i++
                    operands.add(arr)
                }
                c == '%' -> { while (i < n && s[i] != '\n' && s[i] != '\r') i++ }
                c == '/' -> {
                    val st = i; i++
                    while (i < n && !s[i].isWhitespace() && s[i] !in "/[]()<>{}%") i++
                    operands += Name(s.substring(st + 1, i))
                }
                c == '-' || c == '+' || c == '.' || c.isDigit() -> {
                    val st = i; i++
                    while (i < n && (s[i].isDigit() || s[i] == '.')) i++
                    s.substring(st, i).toDoubleOrNull()?.let { operands += it }
                }
                c.isLetter() || c == '\'' || c == '"' || c == '*' -> {
                    val st = i
                    if (c == '\'' || c == '"') i++ else { while (i < n && (s[i].isLetter() || s[i] == '*' || s[i].isDigit())) i++ }
                    val op = s.substring(st, i)
                    when (op) {
                        "Tf" -> font = (operands.firstOrNull { it is Name } as? Name)?.v ?: font
                        "Tj" -> (operands.lastOrNull { it is String } as? String)?.let { show(it) }
                        "'", "\"" -> { out.append('\n'); (operands.lastOrNull { it is String } as? String)?.let { show(it) } }
                        "TJ" -> (operands.lastOrNull { it is List<*> } as? List<*>)?.forEach { e ->
                            when (e) {
                                is String -> show(e)
                                is Double -> if (e < -180) out.append(' ')
                            }
                        }
                        "T*" -> out.append('\n')
                        "Td", "TD" -> {
                            val ty = operands.filterIsInstance<Double>().lastOrNull() ?: 0.0
                            val tx = operands.filterIsInstance<Double>().dropLast(1).lastOrNull() ?: 0.0
                            if (ty != 0.0) out.append('\n') else if (tx > 0 && out.isNotEmpty() && out.last() != ' ') out.append(' ')
                        }
                        "Tm" -> {
                            val y = operands.filterIsInstance<Double>().lastOrNull()
                            if (y != null && lastY != null && kotlin.math.abs(y - lastY!!) > 1.0) out.append('\n')
                            else if (out.isNotEmpty() && out.last() != ' ' && out.last() != '\n') out.append(' ')
                            lastY = y
                        }
                        "ET" -> if (out.isNotEmpty() && out.last() != '\n') out.append(' ')
                        "Do" -> if (depth < 8) (operands.lastOrNull { it is Name } as? Name)?.v?.let(forms)?.let { inner ->
                            runText(inner, fonts, widths, out, forms, depth + 1)
                        }
                        "BI" -> { val e = s.indexOf("EI", i); i = if (e < 0) n else e + 2 } // inline image: skip binary
                    }
                    operands.clear()
                }
                else -> i++
            }
        }
    }

    /** Literal string starting at s[i] == '('. Returns the decoded bytes (as Latin-1 chars) and the index after ')'. */
    private fun literal(s: String, start: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = start + 1
        var depth = 1
        while (i < s.length) {
            val c = s[i]
            when (c) {
                '\\' -> {
                    i++
                    if (i >= s.length) break
                    when (val e = s[i]) {
                        'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        '(', ')', '\\' -> sb.append(e)
                        '\r' -> { if (i + 1 < s.length && s[i + 1] == '\n') i++ }
                        '\n' -> {}
                        in '0'..'7' -> {
                            var v = e - '0'
                            var k = 0
                            while (k < 2 && i + 1 < s.length && s[i + 1] in '0'..'7') { i++; v = v * 8 + (s[i] - '0'); k++ }
                            sb.append((v and 0xff).toChar())
                        }
                        else -> sb.append(e)
                    }
                }
                '(' -> { depth++; sb.append(c) }
                ')' -> { depth--; if (depth == 0) return sb.toString() to i + 1; sb.append(c) }
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString() to i
    }

    private fun hexStr(h: String): String {
        val clean = h.filter { it.isLetterOrDigit() }.let { if (it.length % 2 == 1) it + "0" else it }
        val sb = StringBuilder()
        var i = 0
        while (i + 2 <= clean.length) { clean.substring(i, i + 2).toIntOrNull(16)?.let { sb.append(it.toChar()) }; i += 2 }
        return sb.toString()
    }

    /** Standard / WinAnsi bytes to Unicode (the common punctuation that differs from Latin-1). */
    private fun winAnsi(c: Char): String = when (c.code) {
        0x91, 0x60 -> "\u2018"; 0x92 -> "\u2019"; 0x93 -> "\u201C"; 0x94 -> "\u201D"
        0x95 -> "\u2022"; 0x96 -> "\u2013"; 0x97 -> "\u2014"; 0x85 -> "\u2026"; 0x80 -> "\u20AC"
        0x99 -> "\u2122"; 0xAD -> "-"
        0x0B -> "ff"; 0x0C -> "fi"; 0x0D -> "fl"; 0x0E -> "ffi"; 0x0F -> "ffl" // TeX OT1 ligatures
        in 0..8, in 14..31 -> ""
        else -> c.toString()
    }
}
