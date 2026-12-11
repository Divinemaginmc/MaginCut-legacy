package com.absolute.maginx.plugins

import java.net.URL

/** Small HTML -> Markdown converter for the fetch plugin (readability-lite: prefers <article> / <main>). Pure. */
object HtmlMd {

    private val DROP_BLOCKS = listOf("script", "style", "noscript", "svg", "template", "iframe", "canvas", "select", "button")
    private val CHROME_BLOCKS = listOf("nav", "footer", "aside", "form", "dialog")

    fun title(html: String): String =
        Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.let { decode(it).trim().replace(Regex("\\s+"), " ") }
            ?: Regex("<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']*)", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.let { decode(it) }
            ?: ""

    fun convert(html: String, baseUrl: String = ""): String {
        var h = html.replace("\r\n", "\n")
        h = h.replace(Regex("<!--[\\s\\S]*?-->"), "")
        h = h.replace(Regex("<head[\\s>][\\s\\S]*?</head>", RegexOption.IGNORE_CASE), "")
        DROP_BLOCKS.forEach { t -> h = h.replace(Regex("<$t[\\s>][\\s\\S]*?</$t>", RegexOption.IGNORE_CASE), " ") }
        h = pickMain(h)
        CHROME_BLOCKS.forEach { t -> h = h.replace(Regex("<$t[\\s>][\\s\\S]*?</$t>", RegexOption.IGNORE_CASE), "\n") }

        // <pre> keeps its whitespace: park it in placeholders.
        val pres = ArrayList<String>()
        h = Regex("<pre[^>]*>([\\s\\S]*?)</pre>", RegexOption.IGNORE_CASE).replace(h) { m ->
            val lang = Regex("language-([\\w+-]+)").find(m.value)?.groupValues?.get(1).orEmpty()
            val code = decode(m.groupValues[1].replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), "")).trimEnd()
            pres += "```$lang\n$code\n```"
            "\n\n\u0000PRE${pres.size - 1}\u0000\n\n"
        }

        h = Regex("<h([1-6])[^>]*>([\\s\\S]*?)</h\\1>", RegexOption.IGNORE_CASE).replace(h) { m ->
            val text = inline(m.groupValues[2]).trim()
            if (text.isEmpty()) "" else "\n\n" + "#".repeat(m.groupValues[1].toInt()) + " " + text + "\n\n"
        }
        h = Regex("<a\\s[^>]*?href\\s*=\\s*[\"']([^\"']*)[\"'][^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE).replace(h) { m ->
            val text = m.groupValues[2].replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()
            val href = decode(m.groupValues[1]).trim()
            when {
                text.isEmpty() -> ""
                href.isEmpty() || href.startsWith("#") || href.startsWith("javascript:", true) -> text
                else -> "[$text](${absolute(baseUrl, href)})"
            }
        }
        h = Regex("<img\\s[^>]*?alt\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>", RegexOption.IGNORE_CASE).replace(h) { m -> " [image: ${m.groupValues[1].trim()}] " }
        h = h.replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "\n- ")
        h = h.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        h = h.replace(Regex("<hr[^>]*>", RegexOption.IGNORE_CASE), "\n\n---\n\n")
        h = h.replace(Regex("</?(strong|b)(\\s[^>]*)?>", RegexOption.IGNORE_CASE), "**")
        h = h.replace(Regex("</?(em|i)(\\s[^>]*)?>", RegexOption.IGNORE_CASE), "_")
        h = h.replace(Regex("</?code(\\s[^>]*)?>", RegexOption.IGNORE_CASE), "`")
        h = h.replace(Regex("<blockquote[^>]*>", RegexOption.IGNORE_CASE), "\n\n> ")
        h = h.replace(Regex("</t[dh]>", RegexOption.IGNORE_CASE), " | ")
        h = h.replace(Regex("</?(p|div|section|article|main|header|tr|table|ul|ol|dl|dt|dd|figure|figcaption|blockquote)(\\s[^>]*)?>", RegexOption.IGNORE_CASE), "\n\n")
        h = h.replace(Regex("<[^>]+>"), "")
        h = decode(h)

        val lines = h.split('\n').map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
        var out = lines.joinToString("\n")
            .replace(Regex("\\*\\*\\s*\\*\\*"), "")
            .replace(Regex("(?m)^- *$\\n?"), "")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        pres.forEachIndexed { i, p -> out = out.replace("\u0000PRE$i\u0000", p) }
        return out
    }

    private fun pickMain(h: String): String {
        val article = Regex("<article[\\s>][\\s\\S]*</article>", RegexOption.IGNORE_CASE).find(h)?.value
        if (article != null && textLen(article) > 500) return article
        val main = Regex("<main[\\s>][\\s\\S]*</main>", RegexOption.IGNORE_CASE).find(h)?.value
        if (main != null && textLen(main) > 300) return main
        val body = Regex("<body[^>]*>([\\s\\S]*)</body>", RegexOption.IGNORE_CASE).find(h)?.groupValues?.get(1)
        val b = body ?: h
        // Site headers are chrome on most pages, but keep them if they are all there is.
        val noHeader = b.replace(Regex("<header[\\s>][\\s\\S]*?</header>", RegexOption.IGNORE_CASE), "\n")
        return if (textLen(noHeader) > 200) noHeader else b
    }

    private fun textLen(s: String): Int = s.replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").length

    private fun inline(s: String): String = decode(s.replace(Regex("<[^>]+>"), " ")).replace(Regex("\\s+"), " ")

    private fun absolute(base: String, href: String): String =
        if (base.isEmpty() || href.startsWith("http://") || href.startsWith("https://") || href.startsWith("mailto:")) href
        else runCatching { URL(URL(base), href).toString() }.getOrDefault(href)

    private val ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "mdash" to "—", "ndash" to "–",
        "hellip" to "…", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“", "copy" to "©", "reg" to "®",
        "trade" to "™", "middot" to "·", "bull" to "•", "times" to "×", "euro" to "€", "pound" to "£", "yen" to "¥", "deg" to "°"
    )

    fun decode(s: String): String = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z]+);").replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> e.substring(2).toIntOrNull(16)?.let { cp -> String(Character.toChars(cp)) } ?: m.value
            e.startsWith("#") -> e.substring(1).toIntOrNull()?.let { cp -> runCatching { String(Character.toChars(cp)) }.getOrDefault(m.value) } ?: m.value
            else -> ENTITIES[e] ?: ENTITIES[e.lowercase()] ?: m.value
        }
    }
}
