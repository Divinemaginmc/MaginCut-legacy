package com.example.ai.magin

/**
 * Risky MAGIN-X actions (clear chat, forget, sign out) are parked here until the user says "yes"
 * in their very next message. Anything else — or 3 minutes passing — cancels them.
 */
object MaginConfirm {
    private const val TTL_MS = 3 * 60_000L
    private val YES = Regex("^\\s*(y|ya|yes|yeah|yep|yup|sure|ok|okay|confirm|confirmed|do it|go|go ahead|proceed|absolutely|100%?)\\b[\\s.!👍✅]*$", RegexOption.IGNORE_CASE)

    private data class Pending(val actions: List<MaginAction>, val at: Long)
    private val pending = HashMap<String, Pending>()

    sealed class Outcome {
        data class Confirmed(val actions: List<MaginAction>) : Outcome()
        data object Cancelled : Outcome()
        data object None : Outcome()
    }

    /** Splits [actions] into (safe to run now, needs confirmation) and parks the risky ones. */
    @Synchronized
    fun split(scope: String, actions: List<MaginAction>): Pair<List<MaginAction>, List<MaginAction>> {
        val (risky, safe) = actions.partition { it.risky }
        if (risky.isNotEmpty()) pending[scope] = Pending(risky, System.currentTimeMillis()) else pending.remove(scope)
        return safe to risky
    }

    @Synchronized
    fun consume(scope: String, userText: String): Outcome {
        val p = pending.remove(scope) ?: return Outcome.None
        if (System.currentTimeMillis() - p.at > TTL_MS) return Outcome.None
        return if (YES.containsMatchIn(userText.trim())) Outcome.Confirmed(p.actions) else Outcome.Cancelled
    }

    fun prompt(risky: List<MaginAction>): String =
        "⚠️ Hold up — I'm about to ${risky.joinToString(" and ") { it.describe() }}. Reply YES to confirm, anything else cancels."
}
