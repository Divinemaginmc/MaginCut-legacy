package com.absolute.maginx.ai

import com.absolute.maginx.data.ChatMsg

/**
 * Vibe Studio (Lovable / Bolt style, on the phone): describe an app → MAGIN X builds a real multi-file web app →
 * live preview (errors caught, one tap to fix) → change it by chatting → every reply is a version you can restore →
 * publish a live link or push to GitHub.
 *
 * The project is never stored separately: it is rebuilt from the chat (files in each reply, restore markers), so it
 * syncs, backs up and survives an app reset with the chat itself. Pure Kotlin (unit-tested).
 */
object Studio {

    data class Version(
        val n: Int,
        /** The assistant message that made this version. */
        val msgId: String,
        /** Every file of the app at this version (path → full text). */
        val files: Map<String, String>,
        /** Files this version created or changed. */
        val changed: List<String>,
        /** Restored from an older version (its number), else 0. */
        val restoredFrom: Int = 0
    )

    data class Project(val versions: List<Version>) {
        val head: Version? get() = versions.lastOrNull()
        fun version(msgId: String): Version? = versions.firstOrNull { it.msgId == msgId }
        fun before(v: Version): Version? = versions.getOrNull(versions.indexOf(v) - 1)
    }

    const val RESTORE = "restore:"
    private val webExt = setOf("html", "htm", "css", "js", "mjs", "json", "svg", "txt", "md", "webmanifest")
    private val buildRx = Regex(
        "(?i)(?<![a-z])(build|make|create|code|develop|design|generate)\\s+(me\\s+|us\\s+)?(a|an|my|the|some)?\\s*([a-z0-9'-]+\\s+){0,4}" +
            "(app|apps|website|web ?site|web ?app|site|landing page|game|dashboard|tool|calculator|timer|tracker|to-?do list|portfolio|quiz app|clone|page|ui)(?![a-z])"
    )

    /** Questions about building ("how do I make a website?") are answered, not built. */
    private val askRx = Regex(
        "(?i)(?<![a-z])(how (do|does|can|could|would|should|to|much|long)|what (is|are|does|do)|why|explain|tutorial|learn|teach|steps to|cost to|difference between)(?![a-z])"
    )

    /** "build me a pomodoro app", "make a website for my bakery". */
    fun wants(text: String): Boolean = text.length in 8..1200 && buildRx.containsMatchIn(text) && !askRx.containsMatchIn(text)

    /** Index of the message that started the build in this chat (a /vibe code, or a build request in a coding chat), else -1. */
    fun start(messages: List<ChatMsg>, persona: String): Int = messages.indexOfFirst { m ->
        m.role == "user" && (Commands.parse(m.text)?.cmd?.id == "vibe" || (persona in setOf("coder", "auto", "default") && wants(m.text)))
    }

    // ------------------------------------------------------------------ files in a reply

    private fun ext(path: String) = path.substringAfterLast('.', "").lowercase()

    private fun clean(path: String): String = path.trim().removePrefix("./").trimStart('/').replace('\\', '/')

    private val nameLine = Regex("^\\s*(?:<!--|/\\*|//|#)\\s*(?:file(?:name)?\\s*:\\s*)?[\\w./-]+\\.[A-Za-z0-9]{1,12}\\s*(?:-->|\\*/)?\\s*$")

    /** App files in a reply: fenced blocks named by their first line (or by the line above). Unnamed html/css/js get the usual names. */
    fun filesIn(reply: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        Artifacts.extract(reply).forEach { a ->
            var name = a.name
            if (name.startsWith("snippet-")) {
                name = when {
                    a.isHtml -> "index.html"
                    a.lang == "css" -> "style.css"
                    a.lang in setOf("js", "javascript") -> "app.js"
                    else -> return@forEach
                }
                if (out.containsKey(name)) return@forEach
            }
            name = clean(name)
            if (ext(name) !in webExt || name.contains("..")) return@forEach
            // The "<!-- index.html -->" naming line is not part of the file.
            val code = a.code.lines().let { ls -> if (ls.isNotEmpty() && nameLine.matches(ls.first())) ls.drop(1).joinToString("\n") else a.code }
            if (code.isNotBlank()) out[name] = code.trimEnd() + "\n"
        }
        return out
    }

    /** The app at every version, rebuilt from the chat. Empty when this chat is not a build. */
    fun project(messages: List<ChatMsg>, persona: String): Project {
        val from = start(messages, persona)
        if (from < 0) return Project(emptyList())
        val versions = mutableListOf<Version>()
        var cur: Map<String, String> = emptyMap()
        messages.drop(from).forEach { m ->
            if (m.role != "assistant" || m.error) return@forEach
            if (m.studio.startsWith(RESTORE)) {
                val target = versions.firstOrNull { it.msgId == m.studio.removePrefix(RESTORE) } ?: return@forEach
                cur = target.files
                versions += Version(versions.size + 1, m.id, cur, cur.keys.toList(), restoredFrom = target.n)
                return@forEach
            }
            val files = filesIn(m.text)
            if (files.isEmpty()) return@forEach
            cur = cur + files
            versions += Version(versions.size + 1, m.id, cur, files.keys.toList())
        }
        return Project(versions)
    }

    // ------------------------------------------------------------------ preview

    private val linkRx = Regex("<link(?=[\\s/>])[^>]*>", RegexOption.IGNORE_CASE)
    private val hrefRx = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val scriptRx = Regex("<script(?=[\\s>])([^>]*)>\\s*</script\\s*>", RegexOption.IGNORE_CASE)
    private val srcRx = Regex("\\s*src\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)

    private fun local(ref: String, files: Map<String, String>): String? {
        if (ref.startsWith("http:") || ref.startsWith("https:") || ref.startsWith("//") || ref.startsWith("data:")) return null
        return files[clean(ref.substringBefore('?').substringBefore('#'))]
    }

    /** The entry page. */
    fun entry(files: Map<String, String>): String? =
        files.keys.firstOrNull { it.equals("index.html", true) } ?: files.keys.firstOrNull { ext(it) == "html" || ext(it) == "htm" }

    /** One self-contained page for the preview and the live link: local style.css / app.js are put inline. */
    fun bundle(files: Map<String, String>): String {
        val entryName = entry(files)
        if (entryName == null) {
            val css = files.filterKeys { ext(it) == "css" }.values.joinToString("\n")
            val js = files.filterKeys { ext(it) == "js" || ext(it) == "mjs" }.values.joinToString("\n")
            return "<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
                "<style>\n$css\n</style></head><body>\n<script>\n${js.replace("</script", "<\\/script")}\n</script>\n</body></html>"
        }
        var html = files[entryName].orEmpty()
        html = linkRx.replace(html) { m ->
            val tag = m.value
            if (!tag.contains("stylesheet", true)) return@replace tag
            val href = hrefRx.find(tag)?.groupValues?.get(1) ?: return@replace tag
            val css = local(href, files) ?: return@replace tag
            "<style>\n" + css.replace("</style", "<\\/style") + "\n</style>"
        }
        html = scriptRx.replace(html) { m ->
            val attrs = m.groupValues[1]
            val src = srcRx.find(attrs)?.groupValues?.get(1) ?: return@replace m.value
            val js = local(src, files) ?: return@replace m.value
            "<script" + srcRx.replace(attrs, "") + ">\n" + js.replace("</script", "<\\/script") + "\n</script>"
        }
        if (!html.contains("name=\"viewport\"", true) && html.contains("<head>", true)) {
            html = html.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        }
        return html
    }

    // ------------------------------------------------------------------ what the chat shows

    private val closedFence = Regex("(?ms)^[ \\t]*(```+|~~~+)[^\\n]*\\n.*?^[ \\t]*\\1[ \\t]*$")
    private val nextRx = Regex("(?im)^[ \\t>*_-]*\\**next\\**\\s*[:：]\\**\\s*(.+)$")

    /** The reply without its files (they're in the project card) and without the "Next:" line (shown as chips). */
    fun display(text: String): String {
        var t = closedFence.replace(text, "")
        // A file still being written: hide it (the card shows "Writing app.js…").
        val open = Regex("(?m)^[ \\t]*```").findAll(t).lastOrNull()
        if (open != null) t = t.substring(0, open.range.first)
        t = nextRx.replace(t, "")
        return t.replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    /** The file being written right now (while streaming), else null. */
    fun writing(text: String): String? {
        val fences = Regex("(?m)^[ \\t]*```([^\\n]*)$").findAll(text).toList()
        if (fences.size % 2 == 0) return null
        val last = fences.last()
        val firstLine = text.substring(minOf(text.length, last.range.last + 2)).lineSequence().firstOrNull().orEmpty()
        val named = Regex("[\\w./-]+\\.[A-Za-z0-9]{1,12}").find(firstLine)?.value
        return named ?: last.groupValues[1].trim().ifBlank { "code" }
    }

    /** "Next: dark mode | sound effects | high scores" → chips. */
    fun ideas(text: String): List<String> =
        nextRx.findAll(text).lastOrNull()?.groupValues?.get(1)?.split('|', '·')
            ?.map { it.trim().trim('*', '_', '`', '.', ' ') }?.filter { it.length in 3..60 }?.take(4).orEmpty()

    /** "my-neon-timer" for a repo or file name. */
    fun slug(title: String): String =
        title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifBlank { "maginx-app" }

    // ------------------------------------------------------------------ for the AI

    /** Build rules + the current files, inside [budget] characters. */
    fun promptBlock(p: Project, budget: Int = 18_000): String = buildString {
        append("# VIBE STUDIO (you are building a LIVE app the user previews and publishes from their phone)\n")
        append("- Plain HTML + CSS + JavaScript that runs in a phone browser with NO build step. CDN libraries over https are fine ")
        append("(e.g. Tailwind CDN, GSAP, Chart.js, Three.js). No backend and no API keys: keep data in localStorage.\n")
        append("- Make it look stunning: mobile-first, touch-friendly, modern UI, smooth animations, good empty states, dark-mode friendly.\n")
        append("- Files: index.html (entry), style.css, app.js; more files only when it really helps. Link them relatively: ")
        append("<link rel=\"stylesheet\" href=\"style.css\"> and <script src=\"app.js\"></script>. One page (use sections or #hash routes, not extra .html pages).\n")
        append("- Output EVERY file you create or change as the COMPLETE file in its own fenced block whose FIRST line is a comment with the path: ")
        append("<!-- index.html -->, /* style.css */, // app.js. Never partial files, diffs or \"rest unchanged\". Files you don't change: don't repeat them (they are kept).\n")
        append("- Before the files: one or two short lines on what you built or changed (no code talk). After the files, the LAST line is exactly: ")
        append("`Next: idea | idea | idea` with 3 short follow-up ideas the user can tap.\n")
        append("- If the user pastes an error, find the root cause and fix it. Keep everything that already works.\n")
        val head = p.head
        if (head == null) {
            append("\nNEW PROJECT: no files yet. Build the first complete version now (don't ask questions unless the request is truly unclear).\n")
            return@buildString
        }
        append("\nCURRENT PROJECT (version ").append(head.n).append(", ").append(head.files.size).append(" files). Change it; don't start over unless asked.\n")
        val total = head.files.values.sumOf { it.length }
        if (total <= budget) {
            head.files.forEach { (path, code) -> append("\n--- ").append(path).append(" ---\n").append(code) }
        } else {
            // Too big to send whole: every file's name and size, the entry + the most recently changed files in full.
            head.files.forEach { (path, code) -> append("- ").append(path).append(" (").append(code.length).append(" chars)\n") }
            var left = budget
            val order = (head.changed + listOfNotNull(entry(head.files)) + head.files.keys).distinct()
            for (path in order) {
                val code = head.files[path] ?: continue
                if (code.length > left) continue
                append("\n--- ").append(path).append(" ---\n").append(code)
                left -= code.length
            }
            append("\n(Files not shown above exist unchanged; if you must change one you can't see, rewrite it completely.)\n")
        }
    }
}
