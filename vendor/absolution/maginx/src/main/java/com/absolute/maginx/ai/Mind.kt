package com.absolute.maginx.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * MAGIN X's memory of the user, ChatGPT-style. Two layers:
 *  - facts: short durable things worth remembering ("Studies medicine in Nairobi"), shown and editable in
 *    Settings → Memory together with the ones the user saved by hand ("Remember that…");
 *  - a profile: a running analysis of who the user is and how they like to be answered (personality,
 *    communication style, interests, goals, what works and what annoys them).
 * After some replies a background pass reads the latest messages plus the current memory and returns what to
 * add, update or forget ([SYSTEM] → [parse]). The profile goes into the system prompt ([promptBlock]) so every
 * personality answers the same person, not a stranger. Nothing here is sent anywhere except the chat engine
 * itself and the user's own account sync.
 */
object Mind {
    data class Profile(
        val summary: String = "",
        val traits: List<String> = emptyList(),
        val style: String = "",
        val interests: List<String> = emptyList(),
        val goals: List<String> = emptyList(),
        val avoid: List<String> = emptyList(),
        val updated: Long = 0L,
        /** How many user messages the analysis is based on (grows over time). */
        val basedOn: Int = 0
    ) {
        val isEmpty: Boolean get() = summary.isBlank() && traits.isEmpty() && style.isBlank() && interests.isEmpty() && goals.isEmpty()

        fun toJson(): JSONObject = JSONObject()
            .put("summary", summary).put("style", style)
            .put("traits", JSONArray(traits)).put("interests", JSONArray(interests))
            .put("goals", JSONArray(goals)).put("avoid", JSONArray(avoid))
            .put("updated", updated).put("basedOn", basedOn)
    }

    /** What one analysis pass wants changed. */
    data class Update(val add: List<String>, val forget: List<String>, val profile: Profile?)

    fun fromJson(raw: String?): Profile = runCatching {
        if (raw.isNullOrBlank()) return Profile()
        val o = JSONObject(raw)
        Profile(
            o.optString("summary"), list(o.optJSONArray("traits")), o.optString("style"),
            list(o.optJSONArray("interests")), list(o.optJSONArray("goals")), list(o.optJSONArray("avoid")),
            o.optLong("updated"), o.optInt("basedOn")
        )
    }.getOrDefault(Profile())

    private fun list(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotBlank() && s != "null" } }

    const val SYSTEM = "You are the memory of a personal AI assistant. You read the latest conversation and keep two things " +
        "up to date about the USER (never about the assistant):\n" +
        "1) FACTS: short, durable, specific things worth remembering for future chats: name, age range, where they live, " +
        "studies/work, projects, tools and languages they use, relationships they mention, preferences, dislikes, routines, " +
        "important dates and ongoing situations. One fact per line, max 15 words, written like \"Is learning Kotlin for an " +
        "Android timer app\". Skip small talk, one-off questions, things only true for this moment, and anything already in " +
        "the known facts. Never store passwords, keys, card numbers or health details unless the user asked you to remember them.\n" +
        "2) PROFILE: a character and response analysis that helps the assistant answer this person better: personality " +
        "(e.g. curious, direct, competitive, anxious about exams), how they write (short/long, slang, languages, emojis), how " +
        "they want answers (depth, tone, format, humour), interests, goals, and things to avoid. Base it on evidence in the " +
        "messages, refine the old profile rather than restarting it, and stay respectful and non-clinical.\n" +
        "Reply with ONLY one JSON object, no prose, no code fence:\n" +
        "{\"add\":[\"new fact\", ...], \"forget\":[\"exact text of an old fact that is now wrong or the user asked to forget\", ...], " +
        "\"profile\":{\"summary\":\"2-4 sentences: who they are and how to talk to them\", \"traits\":[\"3-8 short traits\"], " +
        "\"style\":\"one sentence on how they like replies\", \"interests\":[...], \"goals\":[...], \"avoid\":[\"things that annoy them\"]}}\n" +
        "Use empty lists when nothing new was learned. Keep every list under 10 items."

    /** The user message for one analysis pass. */
    fun request(profile: Profile, facts: List<String>, convo: List<Pair<String, String>>): String = buildString {
        append("CURRENT PROFILE:\n").append(if (profile.isEmpty) "(none yet)" else profile.toJson().toString())
        append("\n\nKNOWN FACTS:\n")
        if (facts.isEmpty()) append("(none yet)") else facts.take(80).forEach { append("- ").append(it).append('\n') }
        append("\n\nLATEST CONVERSATION (oldest first):\n")
        convo.forEach { (role, text) -> append(if (role == "user") "USER: " else "ASSISTANT: ").append(text.take(if (role == "user") 1200 else 500)).append("\n\n") }
        append("Return the JSON now.")
    }

    /** Lenient parse: finds the JSON object even if the engine wrapped it in a fence or a sentence. */
    fun parse(reply: String?, old: Profile, now: Long, messages: Int): Update? = runCatching {
        val r = reply ?: return null
        val start = r.indexOf('{')
        val end = r.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val o = JSONObject(r.substring(start, end + 1))
        fun clean(l: List<String>, max: Int) = l.map { it.trim().trimEnd('.').take(160) }.filter { it.length >= 3 }.distinct().take(max)
        val add = clean(list(o.optJSONArray("add")), 12)
        val forget = clean(list(o.optJSONArray("forget")), 12)
        val p = o.optJSONObject("profile")?.let { j ->
            Profile(
                summary = j.optString("summary").trim().take(900).ifBlank { old.summary },
                traits = clean(list(j.optJSONArray("traits")), 10).ifEmpty { old.traits },
                style = j.optString("style").trim().take(300).ifBlank { old.style },
                interests = clean(list(j.optJSONArray("interests")), 10).ifEmpty { old.interests },
                goals = clean(list(j.optJSONArray("goals")), 10).ifEmpty { old.goals },
                avoid = clean(list(j.optJSONArray("avoid")), 10).ifEmpty { old.avoid },
                updated = now,
                basedOn = old.basedOn + messages
            )
        }
        Update(add, forget, p)
    }.getOrNull()

    /** Profile block for the system prompt. Empty when there is nothing to say yet. */
    fun promptBlock(p: Profile): String {
        if (p.isEmpty) return ""
        return buildString {
            append("WHAT YOU KNOW ABOUT THIS USER (your own long-term memory of them; let it shape tone, depth and examples. ")
            append("Never recite it or say \"according to my memory\" unless they ask what you remember):")
            if (p.summary.isNotBlank()) append("\n- Who they are: ").append(p.summary)
            if (p.traits.isNotEmpty()) append("\n- Personality: ").append(p.traits.joinToString(", "))
            if (p.style.isNotBlank()) append("\n- How they like answers: ").append(p.style)
            if (p.interests.isNotEmpty()) append("\n- Interests: ").append(p.interests.joinToString(", "))
            if (p.goals.isNotEmpty()) append("\n- Goals: ").append(p.goals.joinToString(", "))
            if (p.avoid.isNotEmpty()) append("\n- Avoid: ").append(p.avoid.joinToString(", "))
        }
    }

    /** Messages that say something personal are worth a pass right away, not after the usual few. */
    private val personal = Regex(
        "(?i)(?<![a-z])(i am|i'm|im|my|i like|i love|i hate|i prefer|i want|i need|i work|i study|i live|call me|my name|remember|forget|i usually|i always|i never)(?![a-z])"
    )

    fun worthLearning(text: String): Boolean = text.length in 8..4000 && personal.containsMatchIn(text)
}
