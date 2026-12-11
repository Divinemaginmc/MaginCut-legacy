package com.absolute.maginx.ai

import kotlin.math.ln

/**
 * On-phone knowledge packs (assets/knowledge, one .md per pack). This is retrieval, not training: for each message the
 * most relevant sections are picked by keyword overlap and added to the system prompt.
 * Pure Kotlin so it can be unit-tested without Android.
 */
object Knowledge {

    data class Section(val pack: String, val title: String, val text: String) {
        val titleLower: String = title.lowercase()
        val haystack: String = (title + "\n" + text).lowercase()
    }

    private val stop = setOf(
        "about", "after", "again", "always", "because", "been", "being", "could", "does", "doing", "every", "from",
        "have", "just", "know", "like", "make", "more", "much", "need", "really", "should", "some", "that", "their",
        "them", "then", "there", "these", "they", "thing", "think", "this", "want", "what", "when", "where", "which",
        "with", "would", "your", "you're", "help", "please", "feel", "feeling", "very", "into", "than", "will", "explain",
        "tell", "says"
    )

    /** Splits a Markdown pack into sections at `##` / `###` headings (the `#` title line is skipped). */
    fun parse(pack: String, md: String): List<Section> {
        val out = mutableListOf<Section>()
        var title: String? = null
        val buf = StringBuilder()
        fun flush() {
            val t = title
            if (t != null && buf.isNotBlank()) out += Section(pack, t, buf.toString().trim())
            buf.setLength(0)
        }
        md.lineSequence().forEach { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("## ") || trimmed.startsWith("### ")) {
                flush()
                title = trimmed.trimStart('#').trim()
            } else if (!trimmed.startsWith("# ")) {
                buf.append(line).append('\n')
            }
        }
        flush()
        return out
    }

    private val suffixes = listOf("ships", "ship", "ments", "ment", "ings", "ing", "ations", "ation", "edly", "ed", "ies", "es", "s", "ly")

    /** Light stemmer: drops a common suffix, then keeps 6 letters ("sleeping" → "sleep", "attachment" → "attach"). */
    fun stem(word: String): String {
        var w = word.removeSuffix("'s")
        for (suf in suffixes) {
            if (w.endsWith(suf) && w.length - suf.length >= 4) { w = w.dropLast(suf.length); break }
        }
        return w.take(6)
    }

    /** Lower-cased, stemmed content words of 4+ letters. */
    fun terms(text: String): Set<String> =
        Regex("[a-zA-Z']{4,}").findAll(text.lowercase()).map { it.value.trim('\'') }
            .filter { it.length >= 4 && it !in stop }
            .map { stem(it) }
            .toSet()

    fun score(section: Section, terms: Set<String>): Int {
        var s = 0
        for (t in terms) {
            if (section.title.lowercase().contains(t)) s += 3
            if (section.haystack.contains(t)) s += 1
        }
        return s
    }

    /**
     * Best [max] sections for [query] from the given packs, capped at [charBudget] characters in total.
     * Ranking is TF-IDF-like: rare words (like "dissonance" or "Milgram") count far more than common ones (like
     * "people"), and a word in the section title counts triple. A section needs a title hit or two body hits.
     */
    fun pick(sections: List<Section>, query: String, packs: Set<String>, max: Int = 2, charBudget: Int = 3200): List<Section> {
        val q = terms(query)
        if (q.isEmpty()) return emptyList()
        val pool = sections.filter { it.pack in packs }
        if (pool.isEmpty()) return emptyList()
        val n = pool.size.toDouble()
        val weight = q.associateWith { t ->
            val df = pool.count { it.haystack.contains(t) }
            if (df == 0) 0.0 else ln(1.0 + n / df)
        }
        val ranked = pool.mapNotNull { s ->
            var sc = 0.0
            var hits = 0
            var titleHit = false
            for (t in q) {
                val w = weight[t] ?: 0.0
                if (w == 0.0 || !s.haystack.contains(t)) continue
                hits++
                sc += w
                if (s.titleLower.contains(t)) { sc += 2 * w; titleHit = true }
            }
            if (titleHit || hits >= 2) s to sc else null
        }.sortedByDescending { it.second }.map { it.first }
        val out = mutableListOf<Section>()
        var used = 0
        for (s in ranked) {
            if (out.size >= max) break
            val len = s.text.length + s.title.length
            if (used + len > charBudget) continue
            out += s
            used += len
        }
        return out
    }

    private val feelings = listOf(
        "sad", "stress", "anxious", "anxiety", "overwhelm", "lonely", "alone", "depress", "panic", "breakup", "broke up",
        "angry", "worried", "worry", "scared", "afraid", "cry", "hopeless", "overthink", "can't sleep", "cant sleep",
        "insomnia", "heartbroken", "grief", "tired of", "burnout", "burned out", "pressure", "nervous", "exam"
    )

    fun soundsEmotional(text: String): Boolean {
        val t = text.lowercase()
        return feelings.any { t.contains(it) }
    }

    private val archiveWords = listOf(
        "rolent", "angela", "mishael", "vihenda", "fragstrenght", "fragstrength", "frag strength", "fragsspeed", "fragspeed",
        "frag speed", "frag crew", "your enemy", "ur enemy", "nemesis", "your rival", "pretended not to care", "season one"
    )

    /** True when a message is about the creator's stored archive (Rolent, Angela, Mishael, the rivalry). */
    fun aboutArchive(text: String): Boolean {
        val t = text.lowercase()
        return archiveWords.any { t.contains(it) }
    }

    /** Packs for this turn. Quick one-liners skip the textbooks but still get the archive ("who is Rolent?"). */
    fun packsForTurn(personaId: String, text: String, quick: Boolean): Set<String> {
        val all = packsFor(personaId, text)
        return if (quick && personaId != "psychoroast") all.filter { it == "archive" }.toSet() else all
    }

    /** Which packs a personality may draw from for this message. */
    fun packsFor(personaId: String, text: String): Set<String> = packsForBase(personaId, text).let { if (aboutArchive(text)) it + "archive" else it }

    private fun packsForBase(personaId: String, text: String): Set<String> = when (personaId) {
        // PSYCHOROAST: real psychology notes for accuracy; no canned roast lines (its roasts must be original).
        "psychoroast" -> setOf("darkpsych", "psychology", "psych2e", "psychideas")
        "mentor" -> buildSet {
            add("roast")
            if (soundsEmotional(text)) add("psychology")
            if (aboutPsychology(text)) { add("psychideas"); add("psych2e") }
        }
        else -> buildSet {
            if (soundsEmotional(text)) add("psychology")
            if (aboutPsychology(text)) { add("psychideas"); add("psych2e"); add("darkpsych") }
        }
    }

    /** How much knowledge a personality may pull in: (sections, characters). Psychology gets the most. */
    fun budgetFor(personaId: String, text: String = ""): Pair<Int, Int> = when {
        // The archive: whole chapters, so "tell me the full story" gets most of it.
        aboutArchive(text) -> 6 to 9000
        personaId == "psychoroast" -> 3 to 5200
        else -> 2 to 3200
    }

    private val psychWords = listOf(
        "manipulat", "gaslight", "narcissis", "dark psychology", "persuasion", "influence", "love bomb", "dark triad",
        "mentalis", "cold reading", "frame control", "48 laws", "power move", "guilt trip", "coercive", "intermittent",
        "psycholog", "freud", "jung", "pavlov", "skinner", "milgram", "zimbardo", "maslow", "piaget", "bandura",
        "cognitive", "conditioning", "dissonance", "bias", "personality", "subconscious", "unconscious", "behavio",
        "neuro", "dopamine", "serotonin", "attachment", "conformity", "obedience", "heuristic", "body language",
        "manipulat", "persuasi", "narciss", "gaslight", "big five", "mbti", "introvert", "extrovert", "memory"
    )

    /** True when a message asks about psychology itself (theories, studies, behaviour), in any personality. */
    fun aboutPsychology(text: String): Boolean {
        val t = text.lowercase()
        return psychWords.any { t.contains(it) }
    }
}
