package com.absolute.maginx.ai

import org.json.JSONObject
import kotlin.random.Random

/**
 * Pictures inside replies, set up per skill in the Owner Console (Skills → 🖼 Pictures & media), the way ChatGPT
 * drops an image right under a chapter heading:
 *  - the skill's own pictures, each with a "show it when…" rule (the AI places them with [[pic:p1]]),
 *  - random picks from those pictures (count + how often),
 *  - new pictures the AI draws (```image blocks) following the skill's image-generation instruction and style,
 *  - real photos from the web ([[web: words]]) and an instruction for replies that searched / read the web,
 *  - phone-style chat cards (```chat blocks) for texts and DMs,
 *  - extra switches: skill on in every chat, whenever the web was used, or whenever an image is being made.
 *
 * Pure logic (unit-tested). MxViewModel swaps the codes for real pictures after the reply.
 */
object Pictures {

    /** One picture published with a skill. [url] is https (Owner Console storage or any public link). */
    data class Pic(val url: String, val label: String = "", val rule: String = "")

    /** The "Pictures & media" part of a console skill. */
    data class Media(
        val pics: List<Pic> = emptyList(),
        /** "rules" (the AI shows a picture when its rule fits) · "random" · "both". */
        val mode: String = "rules",
        val count: Int = 1,
        /** Chance (0-100) that a reply gets random pictures. */
        val chance: Int = 100,
        val draw: Boolean = false,
        val drawRule: String = "",
        val style: String = "",
        val webPhotos: Boolean = false,
        val webRule: String = "",
        val webAuto: Boolean = false,
        val cards: Boolean = false,
        val maxPics: Int = 4,
        val always: Boolean = false,
        val onWeb: Boolean = false,
        val onImage: Boolean = false
    ) {
        val usesRules: Boolean get() = pics.isNotEmpty() && mode != "random"
        val usesRandom: Boolean get() = pics.isNotEmpty() && mode != "rules"
    }

    /** Everything the active skills ask for in this turn. */
    data class Turn(
        /** Code id ("p1") -> picture, for pictures the AI may place by rule. */
        val pics: Map<String, Pic> = emptyMap(),
        val randomPools: List<Media> = emptyList(),
        val draw: Boolean = false,
        val drawRules: List<String> = emptyList(),
        val style: String = "",
        val web: Boolean = false,
        val webRules: List<String> = emptyList(),
        val webAuto: Boolean = false,
        val cards: Boolean = false,
        val max: Int = 4,
        val skillNames: List<String> = emptyList(),
        /** A personality's own picture rules (Storyteller, Creative Director): replaces the default web-photo line. */
        val webNote: String = ""
    ) {
        val isEmpty: Boolean get() = pics.isEmpty() && randomPools.isEmpty() && !draw && !web && !cards && webRules.isEmpty()
    }

    sealed class Need {
        /** The exact text in the reply that gets replaced. */
        abstract val raw: String
        data class Board(val id: String, override val raw: String) : Need()
        data class Web(val query: String, override val raw: String) : Need()
        data class Draw(val prompt: String, override val raw: String) : Need()
    }

    // Every bracket escaped: Android's regex engine (ICU) is stricter than the JVM's.
    private val boardRx = Regex("\\[\\[\\s*(?:pic|board|my)\\s*:\\s*([A-Za-z0-9_-]{1,40})\\s*\\]\\]")
    private val webRx = Regex("\\[\\[\\s*web\\s*:\\s*([^\\]\\n]{2,120})\\]\\]")
    private val drawRx = Regex("```image[ \\t]*\\n([\\s\\S]*?)```")
    private val mdImageRx = Regex("!\\[([^\\]\\n]*)\\]\\(((?:https?|file)://[^\\s)]+)(?:\\s+\"[^\"\\n]*\")?\\)")

    /** A line that is only a picture code: a placeholder is shown while the picture is found. */
    val tokenLine = Regex("^\\s*\\[\\[\\s*(pic|board|my|web)\\s*:\\s*([^\\]\\n]{1,120})\\]\\]\\s*$")

    // ------------------------------------------------------------------ console JSON

    /** Reads the media fields of a console skill; null when the skill has none (a plain text skill). */
    fun mediaFromJson(o: JSONObject): Media? {
        val pics = mutableListOf<Pic>()
        o.optJSONArray("pics")?.let { a ->
            for (i in 0 until minOf(a.length(), 30)) {
                val p = a.optJSONObject(i) ?: continue
                val url = p.optString("url").trim()
                if (!url.startsWith("https://") || url.length > 600 || url.any { it.isWhitespace() }) continue
                pics += Pic(url, p.optString("label").trim().take(80), p.optString("when").trim().take(240))
            }
        }
        val m = Media(
            pics = pics,
            mode = o.optString("pics_mode").let { if (it == "random" || it == "both") it else "rules" },
            count = o.optInt("pics_count", 1).coerceIn(1, 4),
            chance = o.optInt("pics_chance", 100).coerceIn(0, 100),
            draw = o.optBoolean("draw", false),
            drawRule = o.optString("draw_rule").trim().take(800),
            style = o.optString("image_style").trim().take(300),
            webPhotos = o.optBoolean("web_photos", false),
            webRule = o.optString("web_rule").trim().take(800),
            webAuto = o.optBoolean("web_auto", false),
            cards = o.optBoolean("cards", false),
            maxPics = o.optInt("pics_max", 4).coerceIn(1, 8),
            always = o.optBoolean("always", false),
            onWeb = o.optBoolean("on_web", false),
            onImage = o.optBoolean("on_image", false)
        )
        val any = m.pics.isNotEmpty() || m.draw || m.drawRule.isNotEmpty() || m.style.isNotEmpty() || m.webPhotos ||
            m.webRule.isNotEmpty() || m.cards || m.always || m.onWeb || m.onImage
        return if (any) m else null
    }

    // ------------------------------------------------------------------ this turn

    /** Merges the media of the skills active in this turn. Picture codes are p1, p2… in skill order. */
    fun turn(active: List<Pair<String, Media>>): Turn {
        if (active.isEmpty()) return Turn()
        val pics = LinkedHashMap<String, Pic>()
        active.forEach { (_, m) -> if (m.usesRules) m.pics.forEach { p -> if (pics.size < 40) pics["p${pics.size + 1}"] = p } }
        val ms = active.map { it.second }
        return Turn(
            pics = pics,
            randomPools = ms.filter { it.usesRandom },
            draw = ms.any { it.draw },
            drawRules = ms.filter { it.draw && it.drawRule.isNotBlank() }.map { it.drawRule },
            style = ms.firstOrNull { it.style.isNotBlank() }?.style.orEmpty(),
            web = ms.any { it.webPhotos },
            webRules = ms.map { it.webRule }.filter { it.isNotBlank() },
            webAuto = ms.any { it.webPhotos && it.webAuto },
            cards = ms.any { it.cards },
            max = ms.maxOf { it.maxPics },
            skillNames = active.map { it.first }
        )
    }

    /** Rules block for the system prompt. [usedWeb] = MAGIN X searched or read pages for this reply. */
    fun promptBlock(t: Turn, usedWeb: Boolean): String {
        if (t.isEmpty) return ""
        return buildString {
            append("# PICTURES & MEDIA (from the active skills: ").append(t.skillNames.joinToString(", ").take(200)).append(")\n")
            if (t.pics.isNotEmpty() || t.draw || t.web) {
                append("You can place pictures inside your answer, the way ChatGPT shows an image right under a chapter heading. ")
                append("Each picture code goes on its OWN line, exactly where the picture belongs. At most ").append(t.max)
                append(" pictures in one reply. Never explain or mention the codes; the app swaps them for the real pictures.\n")
            }
            if (t.pics.isNotEmpty()) {
                append("\nPictures you can show (write the code exactly, only when its rule fits):\n")
                t.pics.forEach { (id, p) ->
                    append("- [[pic:").append(id).append("]]")
                    if (p.label.isNotBlank()) append(" — \"").append(p.label).append('"')
                    append(" — show when: ").append(p.rule.ifBlank { "it fits the moment" }).append('\n')
                }
            }
            if (t.draw) {
                append("\nTo DRAW a new picture, write a fenced block whose language is image, containing one detailed prompt ")
                append("(who/what, exact looks, setting, style, lighting, camera). For example:\n```image\n")
                append("Two teenagers under a blossoming tree at sunset, soft anime painting, warm light, wide shot\n```\n")
                append("When and what to draw: ")
                append(if (t.drawRules.isEmpty()) "only when a picture clearly helps or the user asks for one" else t.drawRules.joinToString(" "))
                append('\n')
                if (t.style.isNotBlank()) append("Picture style for everything you draw: ").append(t.style).append('\n')
            }
            if (t.web && t.webNote.isNotBlank()) append("\n").append(t.webNote).append('\n')
            else if (t.web) {
                append("\nTo show a REAL photo from the web (a person, place, product, animal, landmark, event), write [[web: short search words]] on its own line. ")
                append("Never for fiction or private people.\n")
            }
            if (t.webRules.isNotEmpty() && (usedWeb || t.web)) {
                append(if (usedWeb) "\nYou searched / read the web for this reply. Follow these rules for it: " else "\nWhen you use the web or web photos: ")
                append(t.webRules.joinToString(" ")).append('\n')
            }
            if (t.cards) {
                append("\nWhen a story or answer contains text messages, DMs or a group chat, show them as a phone chat card: a fenced block ")
                append("whose language is chat, one message per line as `Name (time): message` (time optional). A line starting with ~ is a small ")
                append("caption between messages, e.g. `~ The next morning`.\n")
            }
        }.trimEnd()
    }

    // ------------------------------------------------------------------ personality signatures

    const val STORY_NOTE = "ILLUSTRATED STORY (your signature): for a story, scene, poem with imagery or worldbuilding, place 2 to 4 pictures " +
        "from the web at the key moments, like an illustrated book. Each picture is its own line: [[web: 3-6 vivid search words]] " +
        "describing the scene as artwork or a cinematic photo, e.g. [[web: misty dragon cave fantasy concept art]] or " +
        "[[web: neon tokyo street rain at night cinematic]]. The first one goes right under the title as the cover; each other " +
        "one sits just before the paragraph it shows. Scenery, creatures, objects, moods only, never a real private person. " +
        "Small talk or a quick question gets no pictures."

    const val MOOD_NOTE = "MOOD BOARD (your signature): when you plan or design anything visual (film, anime, brand, game, app UI, " +
        "campaign, outfit, room, event), end with a heading \"## 🎨 Mood board\" followed by 4 to 6 picture lines, one after " +
        "another: [[web: specific reference search words]] (e.g. [[web: neon cyberpunk alley rain cinematic still]]). Choose " +
        "references that show palette, lighting, texture and composition. Under the board, one line with the palette as colour " +
        "names and hex codes. Non-visual or small-talk answers get no board."

    const val EXPLAIN_NOTE = "EXPLAINER PICTURES (your signature): when you explain how something works, a place, an " +
        "event, a person, a product, or you compare things, place 1 to 2 pictures from the web exactly where they help - " +
        "each on its own line as [[web: 3-6 vivid search words]], e.g. [[web: jet engine cutaway diagram]] or " +
        "[[web: great wall china aerial view]]. Real things only, never fiction or private people. The picture sits right " +
        "after the paragraph it shows. Small talk, code help or a quick question gets no pictures."

    /** The picture rules a personality brings by itself (on top of any console skills). */
    fun personaTurn(persona: String): Turn = when (persona) {
        "story" -> Turn(web = true, max = 4, skillNames = listOf("Storyteller"), webNote = STORY_NOTE)
        "creative" -> Turn(web = true, max = 6, skillNames = listOf("Creative Director"), webNote = MOOD_NOTE)
        // The owner's ChatGPT race: ChatGPT illustrated its EXPLANATIONS with web photos; plain explain-turns on the
        // default persona now carry the same protocol (swapped in after the reply - never delays the answer).
        "default", "learning" -> Turn(web = true, max = 3, webNote = EXPLAIN_NOTE)
        else -> Turn()
    }

    /** Console skills' pictures + the personality's own. */
    fun merge(skills: Turn, persona: Turn): Turn = when {
        persona.isEmpty -> skills
        skills.isEmpty -> persona
        else -> skills.copy(
            web = true, max = maxOf(skills.max, persona.max), skillNames = skills.skillNames + persona.skillNames,
            webNote = persona.webNote
        )
    }

    /** Extra rules for a picture the user asked for directly ("draw…"), from skills switched on for images. */
    fun imageRules(ms: List<Media>): Pair<String, String> {
        val on = ms.filter { it.onImage || it.draw }
        val rules = on.map { it.drawRule }.filter { it.isNotBlank() }.joinToString(" ")
        val style = on.firstOrNull { it.style.isNotBlank() }?.style.orEmpty()
        return rules to style
    }

    // ------------------------------------------------------------------ codes in a reply

    /** All picture codes in [text], in order, at most [max]. */
    fun extract(text: String, max: Int = 8): List<Need> {
        val found = mutableListOf<Pair<Int, Need>>()
        boardRx.findAll(text).forEach { m -> found += m.range.first to Need.Board(m.groupValues[1], m.value) }
        webRx.findAll(text).forEach { m ->
            val q = m.groupValues[1].trim()
            if (q.length >= 2) found += m.range.first to Need.Web(q, m.value)
        }
        drawRx.findAll(text).forEach { m ->
            val p = m.groupValues[1].trim().replace('\n', ' ')
            if (p.length >= 3) found += m.range.first to Need.Draw(p, m.value)
        }
        return found.sortedBy { it.first }.map { it.second }.distinctBy { it.raw }.take(max)
    }

    /** Picture codes (not drawings) beyond the per-reply limit: removed so no stray code is left. */
    fun extra(text: String, max: Int): List<String> =
        extract(text, 100).drop(max).filter { it !is Need.Draw }.map { it.raw }

    /** Markdown for a picture line. [title] becomes the small badge on the picture (like "pinterest"). */
    fun mdImage(alt: String, url: String, title: String = ""): String {
        val a = alt.replace(Regex("[\\[\\]\\n\\r]"), " ").trim().take(120)
        val t = title.replace(Regex("[\"\\n\\r()]"), "").trim().take(40)
        return if (t.isBlank()) "![$a]($url)" else "![$a]($url \"$t\")"
    }

    /**
     * Swaps each code for its picture line ([done]: raw code -> markdown; null = nothing found, so the code is removed)
     * and removes the codes in [remove], so a reply never shows a raw [[web: …]].
     */
    fun apply(text: String, done: Map<String, String?>, remove: List<String> = emptyList()): String {
        var out = text
        done.forEach { (raw, md) -> out = out.replace(raw, md ?: "") }
        remove.forEach { raw -> out = out.replace(raw, "") }
        return out.replace(Regex("\\n[ \\t]+\\n"), "\n\n").replace(Regex("\\n{4,}"), "\n\n\n").trim()
    }

    /** Text to read aloud: picture codes, drawings and image links removed. */
    fun plain(text: String): String = text
        .replace(drawRx, "")
        .replace(boardRx, "")
        .replace(webRx, "")
        .replace(mdImageRx, "")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    /** History sent back to the AI: long picture links become a short "[picture: …]" note. */
    fun forHistory(text: String): String = text.replace(mdImageRx) { m -> "[picture: ${m.groupValues[1].ifBlank { "image" }}]" }

    // ------------------------------------------------------------------ random pictures

    /**
     * Random pictures for this reply: each pool (a skill set to Random or Both) rolls its chance and gives its count,
     * skipping pictures the AI already placed. Quick one-liners only get one from pools set to every reply.
     */
    fun randomPicks(t: Turn, replyLength: Int, used: Set<String>, rnd: Random = Random.Default): List<Pic> {
        val out = mutableListOf<Pic>()
        t.randomPools.forEach { m ->
            if (m.chance <= 0) return@forEach
            if (m.chance < 100 && replyLength < 160) return@forEach
            if (rnd.nextInt(100) >= m.chance) return@forEach
            val pool = m.pics.filter { p -> p.url !in used && out.none { it.url == p.url } }
            out += pool.shuffled(rnd).take(m.count)
        }
        return out.take(t.max)
    }

    /**
     * Places picture lines inside a reply: first right under headings (chapter titles), then evenly between
     * paragraphs, else at the end. Code blocks are never split.
     */
    fun sprinkle(text: String, pics: List<String>): String {
        if (pics.isEmpty()) return text
        val lines = text.split('\n').toMutableList()
        val headings = mutableListOf<Int>()
        val breaks = mutableListOf<Int>()
        var fence = false
        lines.forEachIndexed { i, l ->
            val t = l.trim()
            if (t.startsWith("```")) { fence = !fence; return@forEachIndexed }
            if (fence) return@forEachIndexed
            if (t.startsWith("#") && t.trimStart('#').startsWith(" ")) headings += i
            else if (t.isEmpty() && i > 0 && i < lines.size - 1 && lines[i - 1].isNotBlank()) breaks += i
        }
        // Headings that already have a picture right under them are skipped.
        val freeHeadings = headings.filter { h ->
            val next = lines.drop(h + 1).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            !next.startsWith("![") && !next.startsWith("```image") && !tokenLine.matches(next)
        }
        val inserts = mutableListOf<Pair<Int, String>>() // insert BEFORE this line index
        var left = pics
        freeHeadings.take(left.size).forEach { h -> inserts += (h + 1) to left.first(); left = left.drop(1) }
        if (left.isNotEmpty()) {
            val free = breaks.filter { b -> headings.none { it == b - 1 || it == b + 1 } }
            if (free.isNotEmpty()) {
                val step = (free.size + 1).toDouble() / (left.size + 1)
                val chosen = (1..left.size).map { k -> free[((k * step).toInt() - 1).coerceIn(0, free.size - 1)] }.distinct()
                chosen.forEachIndexed { k, b -> inserts += (b + 1) to left[k] }
                left = left.drop(chosen.size)
            }
        }
        // Bottom-up so earlier indexes stay valid.
        inserts.sortedByDescending { it.first }.forEach { (at, md) -> lines.addAll(at.coerceIn(0, lines.size), listOf("", md, "")) }
        var out = lines.joinToString("\n")
        if (left.isNotEmpty()) out = out.trimEnd() + "\n\n" + left.joinToString("\n\n")
        return out
    }

    /** Draw prompt + the skill's picture style (added once). */
    fun styled(prompt: String, style: String): String {
        val st = style.trim()
        if (st.isEmpty() || prompt.contains(st, ignoreCase = true)) return prompt
        return "${prompt.trim().trimEnd('.', ',')}, $st"
    }

    /** Short alt text for a drawn picture. */
    fun shortAlt(prompt: String): String = prompt.split(',', '.').first().trim().take(70)

    /** Search words for an automatic web photo, from the user's message. */
    fun autoQuery(userText: String): String = userText
        .replace(Regex("https?://\\S+"), " ")
        .replace(Regex("(?i)(?<![a-z])(please|search|google|look up|find|show me|tell me about|what is|who is|the web|online|latest|news)(?![a-z])"), " ")
        .replace(Regex("[^\\p{L}\\p{N} '-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(80)
}
