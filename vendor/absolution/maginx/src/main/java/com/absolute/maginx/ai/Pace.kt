package com.absolute.maginx.ai

/**
 * How long MAGIN X should think before answering, like a person: a quick "hi" or a short question gets a
 * fast engine race and no textbook lookup (about 2 seconds to the first word); a decision, plan, proof or
 * debugging job gets the deep reasoning models. Pure and unit-tested.
 */
object Pace {
    enum class Level { QUICK, NORMAL, DEEP }

    private val hard = Regex(
        "(?i)(should (i|we)(?![a-z])|which (one|is better|should|would you)|better option|help me (decide|choose)|decide|decision|" +
            "pros and cons|compare|comparison|\\svs\\.?\\s|versus|worth it|trade.?offs?|strategy|business plan|step.by.step|" +
            "prove|derive|solve|calculate|equation|algorithm|architecture|debug|refactor|optimi[sz]e|in depth|in detail|" +
            "deep dive|thorough|think (hard|carefully|it through))"
    )

    fun of(text: String, hasFile: Boolean, hasImages: Boolean, deepPref: Boolean): Level {
        if (deepPref) return Level.DEEP
        val t = text.trim()
        val words = t.split(Regex("\\s+")).count { it.isNotBlank() }
        if (hasFile) return Level.NORMAL
        if (words >= 4 && hard.containsMatchIn(t)) return Level.DEEP
        if (t.length > 900) return Level.DEEP
        if (hasImages) return Level.NORMAL
        if (words <= 8 && t.length <= 60) return Level.QUICK
        return Level.NORMAL
    }

    /** How long to wait for an engine's first word before racing the next one too. */
    fun hedgeMs(l: Level): Long = when (l) {
        Level.QUICK -> 1_100L
        Level.NORMAL -> 2_200L
        Level.DEEP -> 6_000L
    }

    /** "thought 2s" under a reply - MAGIN X phrasing, lowercase mono, not ChatGPT's pill. */
    fun label(ms: Long): String = "thought ${((ms + 500) / 1000).coerceAtLeast(1)}s"
}
