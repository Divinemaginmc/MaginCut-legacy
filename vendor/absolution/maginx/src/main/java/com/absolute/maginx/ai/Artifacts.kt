package com.absolute.maginx.ai

/**
 * Code artifacts in a reply (the "Artifact workspace": Files | Diff | Live Preview).
 * Pure Kotlin so it is unit-tested.
 */
object Artifacts {

    data class Artifact(val name: String, val lang: String, val code: String) {
        val ext get() = name.substringAfterLast('.', "").lowercase()
        val isHtml get() = lang in setOf("html", "htm") || ext in setOf("html", "htm") || code.trimStart().let { it.startsWith("<!doctype html", true) || it.startsWith("<html", true) }
        val isSvg get() = lang == "svg" || ext == "svg" || (lang in setOf("xml", "") && code.trimStart().startsWith("<svg"))
        val isMermaid get() = lang == "mermaid" || ext in setOf("mmd", "mermaid")
        val isDiff get() = lang in setOf("diff", "patch") || ext in setOf("diff", "patch")
    }

    private val fence = Regex("(?m)^[ \\t]*(```+|~~~+)[ \\t]*([\\w+#.-]*)[^\\n]*\\n([\\s\\S]*?)^[ \\t]*\\1[ \\t]*$")
    private const val EXTS = "kt|kts|java|js|jsx|mjs|cjs|ts|tsx|py|html|htm|css|scss|json|xml|md|gradle|yml|yaml|sh|bash|go|rs|swift|dart|php|rb|c|cc|cpp|h|hpp|cs|sql|toml|svg|vue|svelte|mmd|ini|env|txt|properties"
    private val pathRx = Regex("""(?<![\w/.-])((?:[\w.-]+/)*[\w.-]+\.(?:$EXTS))(?![\w])""", RegexOption.IGNORE_CASE)
    private val firstLineName = Regex("""^\s*(?://|#|<!--|/\*|--|;)\s*(?:file(?:name)?\s*:\s*)?((?:[\w.-]+/)*[\w.-]+\.(?:$EXTS))\s*(?:-->|\*/)?\s*$""", RegexOption.IGNORE_CASE)

    private val langExt = mapOf(
        "kotlin" to "kt", "kt" to "kt", "java" to "java", "javascript" to "js", "js" to "js", "jsx" to "jsx", "typescript" to "ts", "ts" to "ts",
        "tsx" to "tsx", "python" to "py", "py" to "py", "html" to "html", "css" to "css", "json" to "json", "xml" to "xml", "bash" to "sh", "sh" to "sh",
        "shell" to "sh", "yaml" to "yml", "yml" to "yml", "go" to "go", "rust" to "rs", "swift" to "swift", "dart" to "dart", "php" to "php",
        "ruby" to "rb", "c" to "c", "cpp" to "cpp", "csharp" to "cs", "sql" to "sql", "svg" to "svg", "mermaid" to "mmd", "diff" to "diff", "markdown" to "md",
        "gradle" to "gradle", "toml" to "toml", "vue" to "vue"
    )

    fun extract(markdown: String): List<Artifact> {
        val out = ArrayList<Artifact>()
        val used = HashMap<String, Int>()
        fence.findAll(markdown).forEach { m ->
            val lang = m.groupValues[2].lowercase()
            if (lang in setOf("image", "stats")) return@forEach
            val code = m.groupValues[3].trimEnd('\n')
            if (code.isBlank()) return@forEach
            val before = markdown.substring(0, m.range.first).trimEnd().substringAfterLast('\n').take(200)
            val firstLine = code.lineSequence().firstOrNull().orEmpty()
            val named = firstLineName.find(firstLine)?.groupValues?.get(1)
                ?: pathRx.findAll(before).lastOrNull()?.groupValues?.get(1)
            val base = named ?: "snippet-${out.size + 1}.${langExt[lang] ?: lang.ifBlank { "txt" }}"
            val n = used.merge(base, 1, Int::plus) ?: 1
            val name = if (n == 1) base else base.substringBeforeLast('.') + "-$n." + base.substringAfterLast('.')
            out += Artifact(name, lang, code)
        }
        return out
    }

    /** The latest earlier version of each named file across previous replies (oldest first in [history]). */
    fun previousVersions(history: List<String>): Map<String, String> {
        val map = HashMap<String, String>()
        history.forEach { md -> extract(md).filter { !it.name.startsWith("snippet-") }.forEach { map[it.name] = it.code } }
        return map
    }

    // ------------------------------------------------------------------ line diff

    data class DiffLine(val kind: Char, val text: String, val oldNo: Int?, val newNo: Int?) // kind: ' ', '+', '-'

    /**
     * Line diff (Myers O(ND), the algorithm git uses) after trimming the common prefix/suffix.
     * Removed lines come before added ones in each hunk. Gives up gracefully (whole block -/+) only
     * when the files are almost completely different, so it stays fast on a phone.
     */
    fun diff(old: String, new: String): List<DiffLine> {
        val a = old.lines()
        val b = new.lines()
        var pre = 0
        while (pre < a.size && pre < b.size && a[pre] == b[pre]) pre++
        var suf = 0
        while (suf < a.size - pre && suf < b.size - pre && a[a.size - 1 - suf] == b[b.size - 1 - suf]) suf++
        val am = a.subList(pre, a.size - suf)
        val bm = b.subList(pre, b.size - suf)
        val out = ArrayList<DiffLine>()
        for (i in 0 until pre) out += DiffLine(' ', a[i], i + 1, i + 1)
        val script = myers(am, bm, maxD = 3000)
        if (script == null) {
            am.forEachIndexed { i, l -> out += DiffLine('-', l, pre + i + 1, null) }
            bm.forEachIndexed { i, l -> out += DiffLine('+', l, null, pre + i + 1) }
        } else {
            // script: ' ' keep, '-' delete from a, '+' insert from b. Reorder so - precede + inside each change run.
            var i = 0
            var j = 0
            var k = 0
            while (k < script.size) {
                if (script[k] == ' ') { out += DiffLine(' ', am[i], pre + i + 1, pre + j + 1); i++; j++; k++; continue }
                val dels = ArrayList<DiffLine>()
                val adds = ArrayList<DiffLine>()
                while (k < script.size && script[k] != ' ') {
                    if (script[k] == '-') { dels += DiffLine('-', am[i], pre + i + 1, null); i++ } else { adds += DiffLine('+', bm[j], null, pre + j + 1); j++ }
                    k++
                }
                out += dels
                out += adds
            }
        }
        for (k in 0 until suf) {
            val ai = a.size - suf + k
            val bi = b.size - suf + k
            out += DiffLine(' ', a[ai], ai + 1, bi + 1)
        }
        return out
    }

    /** Myers shortest edit script; null when the edit distance exceeds [maxD]. */
    private fun myers(a: List<String>, b: List<String>, maxD: Int): CharArray? {
        val n = a.size
        val m = b.size
        if (n == 0) return CharArray(m) { '+' }
        if (m == 0) return CharArray(n) { '-' }
        // Intern lines to ints so comparisons are cheap.
        val ids = HashMap<String, Int>()
        val ai = IntArray(n) { ids.getOrPut(a[it]) { ids.size } }
        val bi = IntArray(m) { ids.getOrPut(b[it]) { ids.size } }
        val max = minOf(n + m, maxD)
        val off = max + 1
        val v = IntArray(2 * max + 3)
        val trace = ArrayList<IntArray>()
        var found = -1
        loop@ for (d in 0..max) {
            trace += v.copyOf()
            var k = -d
            while (k <= d) {
                var x = if (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) v[off + k + 1] else v[off + k - 1] + 1
                var y = x - k
                while (x < n && y < m && ai[x] == bi[y]) { x++; y++ }
                v[off + k] = x
                if (x >= n && y >= m) { found = d; break@loop }
                k += 2
            }
        }
        if (found < 0) return null
        // Backtrack.
        val ops = ArrayList<Char>(n + m)
        var x = n
        var y = m
        for (d in found downTo 1) {
            val vv = trace[d]
            val k = x - y
            val prevK = if (k == -d || (k != d && vv[off + k - 1] < vv[off + k + 1])) k + 1 else k - 1
            val prevX = vv[off + prevK]
            val prevY = prevX - prevK
            while (x > prevX && y > prevY) { ops += ' '; x--; y-- }
            if (x == prevX) { ops += '+'; y-- } else { ops += '-'; x-- }
        }
        while (x > 0 && y > 0) { ops += ' '; x--; y-- }
        ops.reverse()
        return ops.toCharArray()
    }

    /** Parses a unified diff (```diff block) into lines for colouring, with old/new line numbers from the @@ headers. */
    fun parseUnified(text: String): List<DiffLine> {
        val hunk = Regex("""^@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""")
        var o = 0
        var nn = 0
        return text.lines().map { l ->
            when {
                l.startsWith("+++") || l.startsWith("---") -> DiffLine('@', l, null, null)
                l.startsWith("@@") -> {
                    hunk.find(l)?.let { o = it.groupValues[1].toInt(); nn = it.groupValues[2].toInt() }
                    DiffLine('@', l, null, null)
                }
                l.startsWith("+") -> DiffLine('+', l.drop(1), null, if (nn > 0) nn++ else null)
                l.startsWith("-") -> DiffLine('-', l.drop(1), if (o > 0) o++ else null, null)
                else -> DiffLine(' ', l.removePrefix(" "), if (o > 0) o++ else null, if (nn > 0) nn++ else null)
            }
        }
    }

    /** HTML for the Live Preview / Diagram tab. */
    fun previewHtml(a: Artifact): String? = when {
        a.isHtml -> a.code
        a.isSvg -> "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>" +
            "<body style=\"margin:0;min-height:100vh;display:grid;place-items:center;background:#09090B\">" +
            "<div style=\"width:min(92vw,520px)\">" + a.code.replaceFirst(Regex("<svg\\b"), "<svg style=\"width:100%;height:auto\"") + "</div></body></html>"
        a.isMermaid -> "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<script src=\"https://cdn.jsdelivr.net/npm/mermaid@11/dist/mermaid.min.js\"></script></head>" +
            "<body style=\"margin:0;padding:16px;background:#0D1117;color:#E6EDF3;font-family:sans-serif\">" +
            "<pre class=\"mermaid\">" + a.code.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</pre>" +
            "<script>mermaid.initialize({startOnLoad:true,theme:'dark'});</script></body></html>"
        else -> null
    }
}
