package com.example.ai

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Decides which engine answers a Magin AI question so the API-keyed model (NVIDIA NIM) is only
 * spent on genuinely complicated work.
 *
 *  - [AiComplexity.SIMPLE]: greetings, small talk, short factual/lookup questions, quick maths →
 *    instant on-device answer when possible, otherwise the free "normal" AI (Firebase Gemini).
 *  - [AiComplexity.COMPLEX]: long or multi-part prompts, code, analysis/planning/writing tasks,
 *    step-by-step reasoning, image analysis → the keyed model first, Gemini as backup.
 */
enum class AiComplexity { SIMPLE, COMPLEX }

data class AiRoute(
    val complexity: AiComplexity,
    val score: Int,
    val reasons: List<String>
)

object AiTaskRouter {

    private val CODE_MARKERS = listOf(
        "```", "fun ", "def ", "class ", "function ", "const ", "var ", "val ", "import ", "#include",
        "public static", "select ", " from ", "=>", "</", "/>", "stack trace", "stacktrace", "exception",
        "traceback", "nullpointer", "segfault", "compile error", "syntax error"
    )

    private val CODE_WORDS = listOf(
        "code", "coding", "program", "script", "debug", "bug", "regex", "sql", "algorithm", "kotlin",
        "python", "javascript", "typescript", "java ", "c++", "html", "css", "api", "json", "android studio",
        "gradle", "compile", "refactor", "function"
    )

    private val HEAVY_TASK_WORDS = listOf(
        "explain why", "explain how", "step by step", "step-by-step", "in detail", "in depth", "in-depth",
        "detailed", "compare", "comparison", "analyze", "analyse", "analysis", "pros and cons", "evaluate",
        "strategy", "business plan", "itinerary", "essay", "write a", "write me", "draft", "rewrite",
        "summarize", "summarise", "summary of", "translate", "prove", "derive", "solve", "equation",
        "calculate", "research", "difference between", "how does", "how do i build", "how to build",
        "design a", "architecture", "optimize", "optimise", "brainstorm", "outline", "cover letter",
        "resume", "report", "thesis", "lesson plan", "workout plan", "meal plan", "budget", "schedule for",
        "why does", "what would happen", "critique", "review my", "fix my", "fix this", "fix the", "error", "not working", "improve my"
    )

    private val GREETINGS = listOf(
        "hi", "hii", "hiii", "hello", "hey", "heya", "yo", "sup", "hola", "jambo", "habari", "niaje",
        "good morning", "good afternoon", "good evening", "good night", "morning", "gm", "hey there", "hello there"
    )

    /** Classifies [question]; [hasImage] marks an attached image (vision analysis counts as complex). */
    fun classify(question: String, hasImage: Boolean = false): AiRoute {
        val q = question.trim()
        val lower = q.lowercase(Locale.US)
        val words = lower.split(Regex("\\s+")).filter { it.isNotBlank() }
        var score = 0
        val reasons = mutableListOf<String>()

        if (hasImage) { score += 3; reasons += "image analysis" }
        if (q.length > 280 || words.size > 55) { score += 2; reasons += "long prompt" }
        else if (q.length > 160 || words.size > 30) { score += 1; reasons += "medium prompt" }
        if (CODE_MARKERS.any { lower.contains(it) }) { score += 3; reasons += "code" }
        else if (CODE_WORDS.any { containsWord(lower, it.trim()) }) { score += 2; reasons += "programming topic" }
        val heavyHits = HEAVY_TASK_WORDS.count { lower.contains(it) }
        if (heavyHits > 0) { score += 1 + minOf(heavyHits, 2); reasons += "reasoning/writing task" }
        if (q.count { it == '?' } >= 2) { score += 1; reasons += "multiple questions" }
        val listLines = q.lines().count { it.trim().matches(Regex("^(\\d+[.)]|[-*•]).+")) }
        if (listLines >= 3) { score += 2; reasons += "multi-part list" }
        if (q.lines().size >= 6) { score += 1; reasons += "multi-line" }

        // Very short chit-chat is always simple, whatever words it contains.
        if (words.size <= 4 && !hasImage && !lower.contains("```")) {
            score = minOf(score, 1)
        }
        val complexity = if (score >= 3) AiComplexity.COMPLEX else AiComplexity.SIMPLE
        return AiRoute(complexity, score, reasons)
    }

    private fun containsWord(text: String, word: String): Boolean =
        Regex("(^|[^a-z0-9])" + Regex.escape(word) + "([^a-z0-9]|$)").containsMatchIn(text)

    /**
     * Instant on-device answers for simple things the small local engine can get exactly right,
     * so they never need a network model. Returns null when it can't answer confidently.
     */
    fun quickLocalAnswer(
        question: String,
        nowMillis: Long = System.currentTimeMillis(),
        memoryCount: Int = 0,
        reminderCount: Int = 0
    ): String? {
        val q = question.trim()
        if (q.isBlank()) return null
        val lower = q.lowercase(Locale.US).trimEnd('!', '.', '?', ' ')
        val now = Date(nowMillis)

        // Pure arithmetic: "12*7", "what is 15% of 80", "(3+4)/2".
        evaluateArithmetic(lower)?.let { return it }

        if (lower in GREETINGS || GREETINGS.any { lower == "$it magin" || lower == "$it ai" || lower == "$it there" }) {
            val hour = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
            val part = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hey, night owl" }
            val vault = when {
                reminderCount > 0 -> " You have $reminderCount active reminder${if (reminderCount == 1) "" else "s"}."
                memoryCount > 0 -> " Your vault holds $memoryCount memor${if (memoryCount == 1) "y" else "ies"}."
                else -> ""
            }
            return "$part! 👋$vault What can I help you with — a question, an idea to save, or a reminder?"
        }
        if (lower in setOf("thanks", "thank you", "thx", "ty", "asante", "thanks a lot", "thank you so much", "appreciate it")) {
            return "Anytime! 💗 Tell me if there's anything else you want to look up or remember."
        }
        if (lower in setOf("how are you", "how are you doing", "how's it going", "hows it going", "how r u", "wassup", "what's up", "whats up")) {
            return "Running smooth and ready! ⚡ What are we working on?"
        }
        if (lower in setOf("who are you", "what are you", "what can you do", "help", "what is magin ai", "who made you")) {
            return "I'm Magin AI, your assistant inside Absolution. I answer questions, search your saved memories, " +
                "set reminders from plain sentences (\"remind me to call mum at 7pm\"), and hand complicated work like " +
                "code, analysis, writing and image questions to a stronger model automatically."
        }
        if (Regex("^(what('?s| is)? (the )?)?time( is it)?( now)?$").matches(lower) || lower == "current time") {
            return "It's ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)}."
        }
        if (Regex("^(what('?s| is) )?(today'?s? )?(the )?date( today)?$").matches(lower) || lower in setOf("what day is it", "what day is today", "today's date", "todays date")) {
            return "Today is ${SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(now)}."
        }
        if (lower in setOf("flip a coin", "toss a coin", "heads or tails")) {
            return if ((nowMillis / 7) % 2 == 0L) "🪙 Heads!" else "🪙 Tails!"
        }
        if (lower in setOf("roll a dice", "roll a die", "roll dice")) {
            return "🎲 You rolled a ${(nowMillis % 6) + 1}."
        }
        return null
    }

    /** True when a local answer is just the generic template (i.e. the local engine had nothing). */
    fun isGenericLocalAnswer(text: String): Boolean {
        val t = text.trim()
        return t.isBlank() || t.startsWith("Here are a few creative sparks for")
    }

    // ---------------- tiny safe arithmetic evaluator ----------------

    private val PERCENT_OF = Regex("^(?:what(?:'s| is)\\s+)?([0-9]+(?:\\.[0-9]+)?)\\s*%\\s*of\\s*([0-9]+(?:\\.[0-9]+)?)$")
    private val EXPR_PREFIX = Regex("^(?:what(?:'s| is)|calculate|compute|solve|=)\\s+")

    internal fun evaluateArithmetic(lower: String): String? {
        PERCENT_OF.find(lower)?.let { m ->
            val p = m.groupValues[1].toDouble()
            val base = m.groupValues[2].toDouble()
            return "${m.groupValues[1]}% of ${m.groupValues[2]} = ${formatNumber(p * base / 100.0)}"
        }
        val expr = lower.replace(EXPR_PREFIX, "")
            .replace("×", "*").replace("x", "*").replace("÷", "/")
            .replace(" plus ", "+").replace(" minus ", "-").replace(" times ", "*").replace(" divided by ", "/")
            .replace(" ", "")
        if (Regex("\\d{4}-\\d{1,2}-\\d{1,2}").containsMatchIn(expr)) return null // a date, not maths
        if (expr.length < 3 || !expr.any { it in "+-*/^" } || !expr.all { it.isDigit() || it in "+-*/^().%" }) return null
        if (!expr.any { it.isDigit() }) return null
        val value = runCatching { ExprParser(expr).parse() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return "${expr.replace("*", " × ").replace("/", " ÷ ").replace("+", " + ").replace("-", " − ").replace("^", " ^ ")} = ${formatNumber(value)}"
    }

    private fun formatNumber(v: Double): String =
        if (v == Math.floor(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString()
        else String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')

    private class ExprParser(private val s: String) {
        private var i = 0
        fun parse(): Double {
            val v = expr()
            require(i == s.length)
            return v
        }
        private fun expr(): Double {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) {
                val op = s[i++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }
        private fun term(): Double {
            var v = power()
            while (i < s.length && (s[i] == '*' || s[i] == '/' || s[i] == '%')) {
                val op = s[i++]
                val r = power()
                v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
            }
            return v
        }
        private fun power(): Double {
            val b = unary()
            if (i < s.length && s[i] == '^') { i++; return Math.pow(b, power()) }
            return b
        }
        private fun unary(): Double {
            if (i < s.length && s[i] == '-') { i++; return -unary() }
            if (i < s.length && s[i] == '+') { i++; return unary() }
            return atom()
        }
        private fun atom(): Double {
            if (i < s.length && s[i] == '(') {
                i++
                val v = expr()
                require(i < s.length && s[i] == ')')
                i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            require(i > start)
            return s.substring(start, i).toDouble()
        }
    }
}
