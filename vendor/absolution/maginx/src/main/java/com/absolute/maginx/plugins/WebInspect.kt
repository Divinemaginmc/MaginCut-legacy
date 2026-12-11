package com.absolute.maginx.plugins

/**
 * Loads a page or an HTML snippet in a real (off-screen) browser and reports what DevTools would show.
 * The app supplies an Android WebView implementation; null (tests, JVM) means static analysis only.
 */
fun interface WebProbe {
    /**
     * @return console messages, failed requests and layout metrics, or null if the probe couldn't run.
     * Keys: title, console (list of "level: message (source:line)"), errors (list), width, scrollWidth, height,
     * images, imagesNoAlt, buttonsNoLabel, links, loadMs.
     */
    fun inspect(target: String, isHtml: Boolean, timeoutMs: Long): Map<String, Any?>?
}

/** Playwright / Chrome DevTools-style inspector: console errors, layout overflow, accessibility and HTML problems. */
class WebInspectServer(private val probe: () -> WebProbe?) : NativeRuntime {
    override val tools = listOf(
        ToolDef(
            "inspect_page", "Open a web page (URL) or your own HTML in a real mobile browser and report console errors, failed requests, horizontal " +
                "overflow, missing viewport, images without alt text, unlabeled buttons and other problems. Use it to debug or verify generated web apps.",
            obj("url" to s("Page URL (or leave empty and pass html)"), "html" to s("Full HTML document to test instead of a URL"), required = emptyList()), readOnly = true
        ),
        ToolDef(
            "lint_html", "Static check of an HTML document (no browser): structure, viewport, a11y, unsafe patterns, unstyled-page smells, mixed content.",
            obj("html" to s("HTML source"), required = listOf("html")), readOnly = true
        )
    )

    override fun call(tool: String, args: Map<String, Any?>): ToolResult = try {
        when (tool) {
            "lint_html" -> ToolResult(lint(args.req("html")).ifEmpty { listOf("✅ No problems found.") }.joinToString("\n"))
            else -> {
                val url = args.str("url")?.trim()?.takeIf { it.isNotEmpty() }
                val html = args.str("html")?.takeIf { it.isNotBlank() }
                if (url == null && html == null) throw IllegalArgumentException("Give a url or html.")
                val target = url?.let { if (it.startsWith("http")) it else "https://$it" }
                target?.let { Net.checkPublic(it) }
                val source = html ?: runCatching { Net.request(target!!, timeoutMs = 20_000).body }.getOrDefault("")
                val live = runCatching { probe()?.inspect(html ?: target!!, html != null, 12_000) }.getOrNull()
                val out = StringBuilder()
                if (live != null) {
                    out.append("Live browser check (Android WebView, ${live.int("width") ?: 412}px wide)").append(target?.let { " of $it" }.orEmpty()).append('\n')
                    live.str("title")?.let { out.append("Title: ").append(it).append('\n') }
                    live.str("loadMs")?.let { out.append("Loaded in ").append(it).append(" ms\n") }
                    val errors = live.list("errors").map { it.toString() }
                    val console = live.list("console").map { it.toString() }
                    out.append(if (errors.isEmpty()) "✅ No JavaScript errors\n" else "❌ ${errors.size} error(s):\n" + errors.take(15).joinToString("\n") { "  - $it" } + "\n")
                    val warn = console.filter { !errors.contains(it) }.take(10)
                    if (warn.isNotEmpty()) out.append("Console:\n").append(warn.joinToString("\n") { "  - $it" }).append('\n')
                    val w = live.int("width") ?: 0
                    val sw = live.int("scrollWidth") ?: 0
                    if (w > 0) out.append(if (sw > w + 1) "❌ Horizontal overflow: content is ${sw}px wide on a ${w}px screen\n" else "✅ No horizontal overflow\n")
                    live.int("imagesNoAlt")?.takeIf { it > 0 }?.let { out.append("⚠ $it image(s) without alt text\n") }
                    live.int("buttonsNoLabel")?.takeIf { it > 0 }?.let { out.append("⚠ $it button(s)/link(s) with no text or aria-label\n") }
                    live.int("smallTargets")?.takeIf { it > 0 }?.let { out.append("⚠ $it tap target(s) smaller than 40px\n") }
                    live.str("note")?.let { out.append("⚠ ").append(it).append('\n') }
                } else out.append("(No live browser available here; static checks only.)\n")
                val issues = lint(source)
                if (issues.isNotEmpty()) out.append("\nHTML checks:\n").append(issues.joinToString("\n")).append('\n')
                ToolResult(out.toString().trim())
            }
        }
    } catch (e: IllegalArgumentException) {
        ToolResult(e.message ?: "Bad arguments", true)
    } catch (e: Exception) {
        ToolResult("${e.javaClass.simpleName}: ${e.message}", true)
    }

    fun lint(html: String): List<String> {
        if (html.isBlank()) return listOf("❌ The page is empty.")
        val h = html.lowercase()
        val out = ArrayList<String>()
        if (!h.trimStart().startsWith("<!doctype html")) out += "⚠ Missing <!DOCTYPE html> (quirks mode)."
        if (!h.contains("name=\"viewport\"") && !h.contains("name='viewport'") && !h.contains("name=viewport")) out += "❌ No <meta name=\"viewport\">: it will look tiny on phones."
        else if (!h.contains("width=device-width")) out += "⚠ The viewport tag has no width=device-width."
        if (!h.contains("<title")) out += "⚠ No <title>."
        if (!h.contains("charset")) out += "⚠ No <meta charset=\"utf-8\">."
        val imgs = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).toList()
        val noAlt = imgs.count { !it.value.contains("alt=", true) }
        if (noAlt > 0) out += "⚠ $noAlt <img> without alt."
        val emptyButtons = Regex("<button\\b([^>]*)>\\s*(<(svg|i|span)[^>]*>\\s*(</(svg|i|span)>)?\\s*)?</button>", RegexOption.IGNORE_CASE).findAll(html).count { !it.groupValues[1].contains("aria-label", true) }
        if (emptyButtons > 0) out += "⚠ $emptyButtons icon-only <button> without aria-label."
        if (Regex("\\balert\\s*\\(").containsMatchIn(html)) out += "⚠ Uses alert(): use an in-page toast/modal instead."
        if (Regex("\\b(todo|fixme|lorem ipsum)\\b", RegexOption.IGNORE_CASE).containsMatchIn(html)) out += "⚠ Placeholder text (TODO / lorem ipsum) left in."
        if (Regex("\\bdocument\\.write\\s*\\(").containsMatchIn(html)) out += "⚠ document.write() blocks rendering."
        if (Regex("\\beval\\s*\\(").containsMatchIn(html)) out += "⚠ eval() is unsafe."
        if (Regex("(src|href)=[\"']http://", RegexOption.IGNORE_CASE).containsMatchIn(html)) out += "❌ Mixed content: http:// resources won't load on https or in Android WebView."
        if (Regex("width\\s*:\\s*(\\d{4,}|[5-9]\\d\\d)px").containsMatchIn(h)) out += "⚠ Fixed widths over 500px: likely horizontal overflow on phones."
        if (!h.contains("<style") && !h.contains("stylesheet") && !h.contains("tailwind") && !h.contains("style=")) out += "❌ No CSS at all: the page will look unstyled."
        if (h.contains("<form") && !h.contains("preventdefault") && !h.contains("action=")) out += "⚠ A <form> without action or preventDefault() reloads the page on submit."
        val opens = Regex("<(div|section|main|ul|button|span)\\b", RegexOption.IGNORE_CASE).findAll(html).count()
        val closes = Regex("</(div|section|main|ul|button|span)>", RegexOption.IGNORE_CASE).findAll(html).count()
        if (opens - closes > 2) out += "⚠ About ${opens - closes} unclosed container tags (div/section/span…)."
        val ids = Regex("\\bid=[\"']([^\"']+)[\"']").findAll(html).map { it.groupValues[1] }.groupingBy { it }.eachCount().filter { it.value > 1 }
        if (ids.isNotEmpty()) out += "⚠ Duplicate ids: ${ids.keys.take(5).joinToString()}."
        val scripts = Regex("<script\\b[^>]*>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE).findAll(html).map { it.groupValues[1] }
        scripts.forEach { js ->
            val bal = js.count { it == '{' } - js.count { it == '}' }
            if (bal != 0) out += "❌ A <script> has unbalanced braces ($bal): probably a syntax error."
            val p = js.count { it == '(' } - js.count { it == ')' }
            if (p != 0) out += "❌ A <script> has unbalanced parentheses ($p)."
        }
        return out
    }
}
