package com.absolute.maginx.ai

/**
 * Cheat codes: "/pro …", "/factcheck …", "/vibe …". Typing "/" in the composer shows them all (like Discord).
 * Pure Kotlin (unit-tested). MxViewModel turns the parsed code into flags for one reply.
 */
object Commands {

    data class Cmd(
        val id: String,
        val emoji: String,
        val title: String,
        /** One line for the menu. */
        val hint: String,
        val example: String,
        val aliases: List<String> = emptyList(),
        /** Needs words after the code ("/pro" alone does nothing). */
        val needsText: Boolean = true
    )

    data class Parsed(val cmd: Cmd, val rest: String)

    val all: List<Cmd> = listOf(
        Cmd("factcheck", "🔎", "Fact check", "Verdict + proof from YouTube, the web and real people", "/factcheck cold showers boost testosterone", listOf("fc", "fact", "check", "verify")),
        Cmd("deep", "🔬", "Deep research", "Shorts, videos, pages, Reddit, cross-checked", "/deep how do I get my group chat active again", listOf("research")),
        Cmd("quick", "⚡", "Quick answer", "Instant: no research, no search", "/quick what's a good comeback", listOf("fast", "q")),
        Cmd("web", "🌐", "Web search", "Looks it up and shows sources", "/web latest iPhone price in Kenya", listOf("search", "google")),
        Cmd("pro", "👔", "Professional", "Formal and polished, no slang or emoji", "/pro reply to my boss about a raise", listOf("formal", "professional")),
        Cmd("eli5", "🧸", "Explain simply", "Like you're 5: simple words, one analogy", "/eli5 how black holes work", listOf("simple", "explain")),
        Cmd("tldr", "📝", "Summarise", "Short summary of your text, or of the last answer", "/tldr", listOf("sum", "summary", "summarize", "summarise"), needsText = false),
        Cmd("roast", "💀", "Roast", "PSYCHOROAST takes this one", "/roast my friend who's always late"),
        Cmd("story", "📖", "Story", "Storyteller writes it, with pictures", "/story a dragon who is afraid of fire"),
        Cmd("vibe", "🛠️", "Build an app", "Vibe Studio: describe it, preview it live, publish", "/vibe a neon pomodoro timer", listOf("build", "app", "studio")),
        Cmd("image", "🎨", "Draw a picture", "Creates an image", "/image a red fox in the snow", listOf("draw", "img", "picture")),
        Cmd("translate", "🌍", "Translate", "Start with the language", "/translate japanese good morning everyone", listOf("tr")),
        Cmd("sources", "🧾", "Sources", "Where the last answer got its facts", "/sources", listOf("src", "receipts"), needsText = false),
        Cmd("help", "❓", "All cheat codes", "This list", "/help", listOf("codes", "commands", "cheats"), needsText = false)
    )

    private val byName: Map<String, Cmd> = all.flatMap { c -> (listOf(c.id) + c.aliases).map { it to c } }.toMap()
    private val head = Regex("^/([A-Za-z0-9]{1,16})(?=\\s|:|$)[:\\s]*")

    fun byId(id: String): Cmd? = all.firstOrNull { it.id == id }

    /** "/pro write it" → (pro, "write it"). Plain text, unknown codes and paths like "/sdcard/x" → null. */
    fun parse(text: String): Parsed? {
        val t = text.trimStart()
        if (!t.startsWith("/")) return null
        val m = head.find(t) ?: return null
        val c = byName[m.groupValues[1].lowercase()] ?: return null
        return Parsed(c, t.substring(m.range.last + 1).trim())
    }

    /** The menu while typing: every code whose name starts with what follows "/" (no space typed yet). */
    fun suggest(typed: String): List<Cmd> {
        if (!typed.startsWith("/") || typed.any { it.isWhitespace() }) return emptyList()
        val p = typed.drop(1).lowercase()
        if (p.isEmpty()) return all
        val first = all.filter { it.id.startsWith(p) }
        val more = all.filter { c -> c !in first && c.aliases.any { it.startsWith(p) } }
        return first + more
    }

    /** The persona that answers this message, or null to keep the chat's own. */
    fun persona(id: String): String? = when (id) {
        "roast" -> "psychoroast"
        "story" -> "story"
        "vibe" -> "coder"
        else -> null
    }

    /** Extra instruction for this one reply. */
    fun rule(p: Parsed): String = when (p.cmd.id) {
        "pro" -> "PROFESSIONAL MODE (the user typed /pro, this message only): answer like a senior professional. Formal, precise, " +
            "polished and warm; no slang, no emoji, no roasting or jokes. Clear structure. If they want a message or email, give a " +
            "ready-to-send version first, then (optionally) one short tip."
        "eli5" -> "EXPLAIN LIKE I'M 5 (/eli5): very simple words, short sentences, one everyday analogy and a tiny example. No jargon " +
            "(if a term is unavoidable, explain it in brackets). End with a one-line \"So basically…\"."
        "tldr" -> if (p.rest.isBlank()) "SUMMARY (/tldr): summarise YOUR previous answer in at most 5 bullets, then **Bottom line:** in one sentence."
            else "SUMMARY (/tldr): summarise the user's text in at most 5 bullets (keep names, numbers, decisions), then **Bottom line:** in one sentence."
        "translate" -> "TRANSLATE (/translate): if the first word(s) name a language, that's the target (else translate to English, or from " +
            "English to the language they use). Give the translation first, natural not word-for-word; for non-Latin scripts add a " +
            "pronunciation line. No extra commentary."
        "factcheck" -> "FACT-CHECK (/factcheck): open with the verdict on its own line: ✅ True · ⚠️ Partly true · ❌ False · ❔ Unproven. " +
            "Then the proof with its sources, then what is actually true, then the one thing people get wrong."
        "roast" -> "ROAST PROTOCOL (/roast): The user explicitly commanded a savage roast of '${p.rest}'. " +
            "NEVER reply with polite chit-chat ('Got it — you mentioned…') or ask clarifying questions. " +
            "Open immediately with a ruthless, high-impact hook line, follow with razor-sharp one-liners and 3–5 tight bullet takedowns " +
            "exposing real flaws/contradictions/ironies of '${p.rest}', and finish with a devastating two-line FINAL EXECUTION mic-drop closer."
        "web" -> "The user typed /web: rely on the web sources below and cite them."
        "quick" -> "QUICK (/quick): answer in a few lines, straight to the point."
        "vibe" -> "The user typed /vibe: build it as a live app (Vibe Studio rules below)."
        else -> ""
    }

    /** What the AI is asked (the code itself removed). */
    fun ask(p: Parsed): String = when (p.cmd.id) {
        "tldr" -> p.rest.ifBlank { "Summarise your last answer." }
        "roast" -> "Roast ${p.rest}"
        else -> p.rest
    }

    /** Shown when a code needs words after it. */
    fun usage(c: Cmd): String = "${c.emoji} **${c.title}** needs something after it, for example:\n\n`${c.example}`"

    /** /help: every code as a tidy list. */
    fun helpText(): String = buildString {
        append("## ⌨️ Cheat codes\n\nType **/** in the message box to pick one. They work in every personality.\n\n")
        all.forEach { c -> append("- ").append(c.emoji).append(" **/").append(c.id).append("** — ").append(c.hint).append("  \n  `").append(c.example).append("`\n") }
    }.trimEnd()
}
