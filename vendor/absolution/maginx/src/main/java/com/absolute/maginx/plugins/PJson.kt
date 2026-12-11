package com.absolute.maginx.plugins

/**
 * Tiny pure-Kotlin JSON for the plugin system (MCP messages, manifests, tool arguments).
 * Pure so it runs in unit tests (Android's org.json is only a stub there).
 * Objects -> LinkedHashMap<String, Any?>, arrays -> List<Any?>, numbers -> Long or Double, plus String / Boolean / null.
 */
object PJson {

    class ParseError(msg: String) : Exception(msg)

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value()
        p.ws()
        if (p.i < text.length) throw ParseError("Unexpected '${text[p.i]}' at ${p.i}")
        return v
    }

    fun parseOrNull(text: String?): Any? = if (text.isNullOrBlank()) null else runCatching { parse(text) }.getOrNull()

    @Suppress("UNCHECKED_CAST")
    fun obj(text: String?): Map<String, Any?>? = parseOrNull(text) as? Map<String, Any?>

    fun str(v: Any?, pretty: Boolean = false): String = StringBuilder().also { write(it, v, pretty, 0) }.toString()

    fun quote(s: String): String = StringBuilder().also { esc(it, s) }.toString()

    private fun write(sb: StringBuilder, v: Any?, pretty: Boolean, depth: Int) {
        when (v) {
            null -> sb.append("null")
            is String -> esc(sb, v)
            is Boolean -> sb.append(v)
            is Int, is Long, is Short, is Byte -> sb.append(v.toString())
            is Double -> if (v.isNaN() || v.isInfinite()) sb.append("null") else if (v == Math.floor(v) && Math.abs(v) < 1e15) sb.append(v.toLong()) else sb.append(v)
            is Float -> write(sb, v.toDouble(), pretty, depth)
            is Number -> sb.append(v.toString())
            is Map<*, *> -> {
                if (v.isEmpty()) { sb.append("{}"); return }
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',')
                    first = false
                    if (pretty) nl(sb, depth + 1)
                    esc(sb, k.toString())
                    sb.append(if (pretty) ": " else ":")
                    write(sb, value, pretty, depth + 1)
                }
                if (pretty) nl(sb, depth)
                sb.append('}')
            }
            is Iterable<*> -> {
                val list = v.toList()
                if (list.isEmpty()) { sb.append("[]"); return }
                sb.append('[')
                list.forEachIndexed { i, x ->
                    if (i > 0) sb.append(',')
                    if (pretty) nl(sb, depth + 1)
                    write(sb, x, pretty, depth + 1)
                }
                if (pretty) nl(sb, depth)
                sb.append(']')
            }
            is Array<*> -> write(sb, v.toList(), pretty, depth)
            else -> esc(sb, v.toString())
        }
    }

    private fun nl(sb: StringBuilder, depth: Int) {
        sb.append('\n')
        repeat(depth) { sb.append("  ") }
    }

    private fun esc(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c < ' ' || c == '\u2028' || c == '\u2029') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0

        fun ws() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t' || s[i] == '\uFEFF')) i++
        }

        fun value(): Any? {
            if (i >= s.length) throw ParseError("Unexpected end of JSON")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> string()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) number() else throw ParseError("Unexpected '$c' at $i")
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) throw ParseError("Bad literal at $i")
            i += word.length
            return v
        }

        private fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++
            ws()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') throw ParseError("Expected a key at $i")
                val k = string()
                ws()
                if (i >= s.length || s[i] != ':') throw ParseError("Expected ':' at $i")
                i++
                ws()
                m[k] = value()
                ws()
                if (i >= s.length) throw ParseError("Unclosed object")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return m }
                    else -> throw ParseError("Expected ',' or '}' at $i")
                }
            }
        }

        private fun arr(): List<Any?> {
            val l = ArrayList<Any?>()
            i++
            ws()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                ws()
                l += value()
                ws()
                if (i >= s.length) throw ParseError("Unclosed array")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return l }
                    else -> throw ParseError("Expected ',' or ']' at $i")
                }
            }
        }

        private fun string(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw ParseError("Unclosed string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) throw ParseError("Bad escape")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw ParseError("Bad unicode escape")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw ParseError("Bad escape \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun number(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            var frac = false
            if (i < s.length && s[i] == '.') { frac = true; i++; while (i < s.length && s[i].isDigit()) i++ }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                frac = true; i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                while (i < s.length && s[i].isDigit()) i++
            }
            val t = s.substring(start, i)
            if (t == "-" || t.isEmpty()) throw ParseError("Bad number at $start")
            return if (frac) t.toDouble() else t.toLongOrNull() ?: t.toDouble()
        }
    }
}

// ---- small accessors used everywhere in the plugin code

@Suppress("UNCHECKED_CAST")
internal fun Any?.asObj(): Map<String, Any?>? = this as? Map<String, Any?>

internal fun Any?.asList(): List<Any?> = (this as? List<Any?>) ?: emptyList()

internal fun Map<String, Any?>?.str(key: String): String? = (this?.get(key))?.let { if (it is String) it else if (it is Number || it is Boolean) it.toString() else null }

internal fun Map<String, Any?>?.obj(key: String): Map<String, Any?>? = this?.get(key).asObj()

internal fun Map<String, Any?>?.list(key: String): List<Any?> = this?.get(key).asList()

internal fun Map<String, Any?>?.bool(key: String): Boolean? = when (val v = this?.get(key)) {
    is Boolean -> v
    is String -> when (v.lowercase()) { "true" -> true; "false" -> false; else -> null }
    else -> null
}

internal fun Map<String, Any?>?.int(key: String): Int? = when (val v = this?.get(key)) {
    is Number -> v.toInt()
    is String -> v.trim().toDoubleOrNull()?.toInt()
    else -> null
}
