package com.absolute.maginx.ai

/**
 * Learning mode's signature: a ```quiz block becomes tappable quiz cards (tap an answer, see right/wrong and why).
 *
 *     ```quiz
 *     Q: What does DNA stand for?
 *     A) Deoxyribonucleic acid
 *     B) Dynamic nuclear atom
 *     C) Double nitrogen acid
 *     Answer: A
 *     Why: DNA = deoxyribonucleic acid, the molecule that stores genes.
 *     ```
 *
 * Pure Kotlin (unit-tested).
 */
object Quiz {
    data class Question(val q: String, val options: List<String>, val answer: Int, val why: String)

    private val qRx = Regex("^\\s*(?:Q\\d*|\\d+)\\s*[:.)]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val optRx = Regex("^\\s*[-*]?\\s*\\(?([A-Fa-f])[).:]\\s*(.+)$")
    private val ansRx = Regex("^\\s*(?:Answer|Correct|Ans)\\s*[:=-]\\s*\\(?([A-Fa-f])\\)?.*$", RegexOption.IGNORE_CASE)
    private val whyRx = Regex("^\\s*(?:Why|Because|Explanation)\\s*[:=-]\\s*(.+)$", RegexOption.IGNORE_CASE)

    fun parse(block: String): List<Question> {
        val out = mutableListOf<Question>()
        var q = ""
        val opts = mutableListOf<String>()
        var ans = -1
        var why = ""
        fun flush() {
            if (q.isNotBlank() && opts.size >= 2) {
                // An option ending with " *" or "(correct)" marks the answer when there's no Answer: line.
                var a = ans
                if (a !in opts.indices) a = opts.indexOfFirst { it.endsWith("*") || it.endsWith("(correct)", true) }
                if (a in opts.indices) {
                    out += Question(q.trim(), opts.map { it.removeSuffix("*").removeSuffix("(correct)").trim() }, a, why.trim())
                }
            }
            q = ""; opts.clear(); ans = -1; why = ""
        }
        block.lines().forEach { raw ->
            val l = raw.trimEnd()
            if (l.isBlank()) return@forEach
            ansRx.find(l)?.let { m -> ans = m.groupValues[1].uppercase()[0] - 'A'; return@forEach }
            whyRx.find(l)?.let { m -> why = m.groupValues[1]; return@forEach }
            optRx.find(l)?.let { m ->
                if (q.isNotBlank()) { opts += m.groupValues[2].trim(); return@forEach }
            }
            qRx.find(l)?.let { m -> flush(); q = m.groupValues[1]; return@forEach }
            // A line after the question but before options continues the question.
            if (q.isNotBlank() && opts.isEmpty()) q += " " + l.trim()
        }
        flush()
        return out.take(10)
    }
}
