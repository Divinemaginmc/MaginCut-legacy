package com.example.ai.magin

import java.util.Locale
import kotlin.random.Random

/**
 * MAGIN-X's thinking controller.
 *
 *  • Normal turns (~2 s budget): no extra round-trips — MAGIN-X picks a *stance* first (a real
 *    opinion it hasn't used lately) and answers in one streamed pass, so it never sounds samey.
 *  • Hard turns (code, maths, proofs, big decisions, long briefs — or a request for its honest
 *    opinion on something weighty): up to ~10 s. Several cores answer in parallel, every candidate
 *    is graded (heuristics + a tiny judge call) and only the best one is shown.
 */
object MaginThink {

    /** Total wall-clock budget for the deep path (answers + grading). */
    const val DEEP_BUDGET_MS = 10_000L
    private const val GATHER_MS = 7_800L
    private const val JUDGE_MS = 1_900L

    // ------------------------------------------------------------------ stance (normal path)

    private val STANCES = listOf(
        "agree, but add a sharper angle they missed",
        "respectfully disagree and say why in one punchy reason",
        "take the contrarian hot take — then admit the one point they got right",
        "answer like you've lived it: one concrete example or mini-story",
        "be the strategist: give the move, then the backup move",
        "pick a side decisively — no fence-sitting",
        "zoom out: the bigger picture they're not seeing",
        "zoom in: the one tiny detail that changes everything",
        "playful challenge: make them defend their position",
        "hype them up, then give the honest reality check"
    )
    private val recentStances = ArrayDeque<Int>()

    /** One fresh opinion stance for this turn (never one of the last 4 used). */
    fun stanceNote(userText: String): String {
        if (userText.isBlank()) return ""
        val idx = synchronized(recentStances) {
            val pool = STANCES.indices.filter { it !in recentStances }
            val pick = pool.random()
            recentStances.addLast(pick)
            while (recentStances.size > 4) recentStances.removeFirst()
            pick
        }
        return "[STANCE] Decide your opinion before you answer: ${STANCES[idx]}. Commit to it."
    }

    // ------------------------------------------------------------------ hard-task detection

    private val HARD = Regex(
        "```|\\b(prove|derive|integral|derivative|equation|algorithm|complexity|debug|stack ?trace|exception|refactor|" +
            "optimi[sz]e|architecture|step[- ]by[- ]step|in detail|deep dive|business plan|strategy for|essay|" +
            "compare .{3,40} (vs|versus|and) |pros and cons|should i (quit|move|buy|invest|leave|marry)|" +
            "what('?s| is) your (honest )?opinion|which is better|analy[sz]e|calculate|solve)\\b",
        RegexOption.IGNORE_CASE
    )
    private val MATH = Regex("\\d+(\\.\\d+)?\\s*[-+*/^×÷]\\s*\\d+(\\.\\d+)?.*[-+*/^×÷=]")

    /** True only for genuinely hard requests — the ones worth Ultra + ~10 s of thinking. */
    fun isHard(text: String): Boolean {
        val t = text.trim()
        if (t.length < 12) return false
        if (t.length > 420) return true
        if (MATH.containsMatchIn(t)) return true
        return HARD.containsMatchIn(t)
    }

    // ------------------------------------------------------------------ grading (deep path)

    private val REFUSAL = Regex("(as an ai|i can(no|')t help|i'?m unable to|i am unable to|cannot assist|i'?m sorry, but)", RegexOption.IGNORE_CASE)

    /** Cheap local score: substance, structure, no refusals, no runaway length. */
    fun heuristicScore(question: String, answer: String): Int {
        val a = answer.trim()
        if (a.isBlank()) return Int.MIN_VALUE / 2
        var s = 0
        val len = a.length
        s += when {
            len < 40 -> -40
            len < 160 -> 0
            len < 2_400 -> 25
            len < 5_000 -> 15
            else -> 0
        }
        if (REFUSAL.containsMatchIn(a)) s -= 60
        val q = question.lowercase(Locale.US)
        if ((q.contains("code") || q.contains("```") || q.contains("function") || q.contains("debug")) && a.contains("```")) s += 25
        if (Regex("(?m)^\\s*(\\d+[.)]|[-*•])\\s+").findAll(a).count() >= 2) s += 8
        if (Regex("\\d").containsMatchIn(q) && Regex("\\d").containsMatchIn(a)) s += 6
        // Keyword overlap with the question = it actually answered *this* question.
        val qWords = q.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 3 }.toSet()
        if (qWords.isNotEmpty()) {
            val aLower = a.lowercase(Locale.US)
            s += (qWords.count { aLower.contains(it) } * 20 / qWords.size)
        }
        return s
    }

    data class Graded(val result: MaginOnlineCore.OnlineResult, val score: Int)

    /**
     * Picks the best candidate. With 2+ candidates a tiny FAST judge votes too (its vote is worth
     * +30); if the judge times out the heuristic decides alone.
     */
    suspend fun pickBest(
        question: String,
        candidates: List<MaginOnlineCore.OnlineResult>,
        judge: suspend (prompt: List<MaginMsg>, timeoutMs: Long) -> String?
    ): MaginOnlineCore.OnlineResult? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.first()
        val graded = candidates.map { Graded(it, heuristicScore(question, it.text)) }.toMutableList()
        val top = graded.sortedByDescending { it.score }.take(3)
        val prompt = listOf(
            MaginMsg(
                "system",
                "You are a strict grader. Pick the answer that is most correct, specific and useful for the question. " +
                    "Reply with ONLY the number."
            ),
            MaginMsg(
                "user",
                buildString {
                    append("QUESTION:\n").append(question.take(1_200)).append("\n\n")
                    top.forEachIndexed { i, g -> append("ANSWER ").append(i + 1).append(":\n").append(g.result.text.take(1_400)).append("\n\n") }
                    append("Best answer number:")
                }
            )
        )
        val vote = runCatching { judge(prompt, JUDGE_MS) }.getOrNull()
            ?.let { Regex("[1-3]").find(it)?.value?.toIntOrNull() }
            ?.takeIf { it in 1..top.size }
        val final = top.mapIndexed { i, g -> if (vote == i + 1) g.copy(score = g.score + 30) else g }
        return final.maxByOrNull { it.score + Random.nextInt(2) }?.result
    }

    val gatherBudgetMs: Long get() = GATHER_MS
}
