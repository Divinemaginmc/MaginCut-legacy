package com.absolute.maginx.ai

import com.absolute.maginx.data.Source

/**
 * Web search as a tool for every personality, and receipts:
 *  - PSYCHOROAST runs a quick fact-check when the message has checkable facts, and always at Savage, Ruthless and Max;
 *  - citations [1] [2] in any reply become small tappable chips right after the claim ("🌐 bbc.com").
 * Pure Kotlin (unit-tested).
 */
object Cite {

    private val factHints = Regex(
        "(?i)(is it true|is that true|fact.?check|really true|actually true|true that|studies|study (says|shows|found)|research (says|shows)|" +
            "scientists?|according to|statistic|percent|%|how many|how much|who is|who's|who was|when did|when was|did [a-z]+ really|" +
            "proven|myth|scientifically|data shows|the average|net worth|famous|celebrity|record|world'?s (best|worst|richest|tallest|first)|" +
            "(18|19|20)\\d\\d|\\d+ ?(years?|kg|lbs?|cm|feet|ft|million|billion|k followers|followers|subscribers|dollars|\\$|ksh|shillings))"
    )
    /** Two capitalised words in a row inside a sentence ("Elon Musk", "Andrew Tate"): a real person or thing to check. */
    private val properName = Regex("(?<=[a-z,] )[A-Z][a-z]{2,} [A-Z][a-z]{2,}")
    private val smallTalk = Regex("(?i)^(hi|hey|hello|yo|lol|lmao|ok|okay|thanks|thank you|bye|gn|good (morning|night))[ !.?]*$")

    /** The message states or asks something a quick search can check. */
    fun checkable(text: String): Boolean = factHints.containsMatchIn(text) || properName.containsMatchIn(text)

    /** PSYCHOROAST quick fact-check: checkable facts, or roast level 3+ (Savage, Ruthless, Max). Never for one-liners like "lol". */
    fun roastCheck(text: String, level: Int): Boolean {
        val t = text.trim()
        if (t.length < 14 || smallTalk.matches(t)) return false
        return checkable(t) || level >= 3
    }

    /** Search words for the quick check: the roast instructions removed. */
    fun query(text: String): String = text
        .replace(Regex("https?://\\S+"), " ")
        .replace(Regex("(?i)(?<![a-z])(roast( me| him| her| them| this| it)?|analy[sz]e( this)?|break (it|this) down|give me|psychological breakdown|" +
            "savage|ruthless|level \\d|max(imum)?|destroy|please|pls|and then|then)(?![a-z])"), " ")
        .replace(Regex("[^\\p{L}\\p{N}%$' .-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(140)

    /** Rule for the AI when the quick check found sources. */
    fun receiptsRule(n: Int): String =
        "RECEIPTS (a quick fact-check just ran; $n web sources are listed below as [1]…[$n]): when you use a fact from them, put its " +
            "number right after that claim, like \"…and he's 5 foot 7 [2].\" The app turns each number into a small tappable source chip. " +
            "If a source contradicts what the user claims, use that as ammunition. Never invent a number or a source; facts not in " +
            "the sources get no number."

    // ------------------------------------------------------------------ citation chips

    private val fenceRx = Regex("(?s)```.*?(```|$)")
    private val citeRx = Regex("\\[(\\d{1,2}(?:\\s*,\\s*\\d{1,2})*)\\](?!\\()")

    fun host(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull().orEmpty().removePrefix("www.").removePrefix("m.").ifBlank { "source" }

    /** One chip label: 🌐 + the site ("Page · …" titles use the page's site too). */
    fun label(s: Source): String = "🌐 " + host(s.url)

    /** [1] / [1, 3] / [2][3] → tappable chips. Numbers outside the list and anything in code blocks stay as they are. */
    fun link(text: String, sources: List<Source>): String {
        if (sources.isEmpty() || !text.contains('[')) return text
        val code = fenceRx.findAll(text).map { it.range }.toList()
        return citeRx.replace(text) { m ->
            if (code.any { m.range.first in it }) return@replace m.value
            val nums = m.groupValues[1].split(',').mapNotNull { it.trim().toIntOrNull() }
            if (nums.isEmpty() || nums.any { it < 1 || it > sources.size }) return@replace m.value
            nums.distinct().joinToString(" ") { n ->
                val s = sources[n - 1]
                if (s.url.startsWith("http")) "[${label(s)}](${s.url})" else m.value
            }
        }
    }

    /** Text to read aloud: citation numbers removed. */
    fun strip(text: String, sources: List<Source>): String =
        if (sources.isEmpty()) text else citeRx.replace(text) { m ->
            val nums = m.groupValues[1].split(',').mapNotNull { it.trim().toIntOrNull() }
            if (nums.isNotEmpty() && nums.all { it in 1..sources.size }) "" else m.value
        }.replace(Regex(" +([.,;:!?])"), "$1")

    /** /sources: where the last answer got its facts. */
    fun sourcesReply(sources: List<Source>, research: List<Pair<String, String>>): String {
        if (sources.isEmpty() && research.isEmpty()) return "🧾 The last answer didn't use the web: it came from MAGIN X's own knowledge. " +
            "Ask again with **/web** or **/factcheck** to get sources."
        return buildString {
            append("## 🧾 Sources of the last answer\n\n")
            sources.forEachIndexed { i, s ->
                append(i + 1).append(". [").append(s.title.removePrefix("Page · ").replace(Regex("[\\[\\]]"), "").take(90).ifBlank { host(s.url) })
                    .append("](").append(s.url).append(") · ").append(host(s.url)).append('\n')
            }
            research.forEachIndexed { i, (title, url) ->
                append(sources.size + i + 1).append(". [").append(title.replace(Regex("[\\[\\]]"), "").take(90)).append("](").append(url).append(")\n")
            }
        }.trimEnd()
    }
}
