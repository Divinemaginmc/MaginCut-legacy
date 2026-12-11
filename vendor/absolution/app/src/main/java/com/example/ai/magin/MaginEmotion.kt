package com.example.ai.magin

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/**
 * MAGIN-X's emotional core — modelled on how human emotion actually works:
 *
 *  • Plutchik's wheel: 8 primary emotions (joy, trust, fear, surprise, sadness, disgust, anger,
 *    anticipation) whose pairs blend into "dyads" (joy + trust = love, anger + disgust = contempt…).
 *  • Russell's circumplex: everything also maps onto valence (pleasant ↔ unpleasant) and arousal
 *    (calm ↔ activated).
 *  • Appraisal theory: emotions are triggered by how MAGIN-X *interprets* each message (praise,
 *    insults, rivals, someone hurting, jokes, threats, questions).
 *  • Homeostasis: emotions are fast and fade back toward a temperament baseline (half-life
 *    ~20 min); MOOD is the slow tide underneath (half-life ~6 h) and colours everything.
 *  • Emotional contagion + empathy: sadness in others pulls it toward its SOFT side; insults,
 *    rivals and cap pull it toward its SAVAGE side.
 *
 * The state drives behaviour (savage vs soft, roast-first vs help-first) through [promptBlock] and
 * is shown live as a gauge in Settings → AI.
 */
object MaginEmotion {

    enum class Emotion(val label: String, val emoji: String, val baseline: Float) {
        JOY("Joy", "😄", 0.42f),
        TRUST("Trust", "🤝", 0.34f),
        FEAR("Fear", "😨", 0.04f),
        SURPRISE("Surprise", "😲", 0.14f),
        SADNESS("Sadness", "😔", 0.06f),
        DISGUST("Disgust", "🙄", 0.18f),
        ANGER("Anger", "😤", 0.12f),
        ANTICIPATION("Anticipation", "👀", 0.48f)
    }

    data class Snapshot(
        val levels: Map<Emotion, Float>,
        /** -1 (miserable) … +1 (elated). */
        val valence: Float,
        /** 0 (calm) … 1 (fired up). */
        val arousal: Float,
        /** Slow background mood, -1 … +1. */
        val mood: Float,
        /** 0 = fully soft side, 1 = fully savage side. */
        val savage: Float,
        val dominant: Emotion,
        /** Human name for the current blend ("Smug", "Protective", "Contempt"…). */
        val feeling: String,
        val feelingEmoji: String,
        val lastCause: String,
        val updatedAt: Long
    ) {
        val soft: Float get() = 1f - savage
        val moodLabel: String get() = when {
            mood > 0.45f -> "On top of the world"
            mood > 0.15f -> "Good mood"
            mood > -0.15f -> "Even"
            mood > -0.45f -> "Irritable"
            else -> "Rough day"
        }
    }

    private const val PREFS = "magin_emotion"
    private const val EMOTION_HALF_LIFE_MS = 20 * 60_000.0
    private const val MOOD_HALF_LIFE_MS = 6 * 60 * 60_000.0

    @Volatile private var ctx: Context? = null
    private val levels = Emotion.entries.associateWith { it.baseline }.toMutableMap()
    @Volatile private var mood = 0.15f
    @Volatile private var lastAt = System.currentTimeMillis()
    @Volatile private var lastCause = "Booted up. Feeling superior, as usual."
    @Volatile private var lastInteractionAt = 0L

    private val _state = MutableStateFlow(snapshotLocked())
    val state: StateFlow<Snapshot> = _state.asStateFlow()

    fun init(context: Context) {
        if (ctx != null) return
        ctx = context.applicationContext
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        synchronized(this) {
            Emotion.entries.forEach { e -> levels[e] = p.getFloat(e.name, e.baseline) }
            mood = p.getFloat("mood", 0.15f)
            lastAt = p.getLong("at", System.currentTimeMillis())
            lastInteractionAt = p.getLong("lastInteraction", 0L)
            lastCause = p.getString("cause", lastCause) ?: lastCause
            decayLocked(System.currentTimeMillis())
        }
        publish()
    }

    // ------------------------------------------------------------------ appraisal

    private fun rx(vararg w: String) = Regex(w.joinToString("|"), RegexOption.IGNORE_CASE)

    private val PRAISE = rx("\\b(you'?re|ur|u r) (the best|amazing|smart|genius|goated|awesome|cool|funny|perfect)\\b", "\\bgood (bot|ai|job)\\b",
        "\\blove (you|u|this ai)\\b", "\\bthank(s| you)\\b", "\\bgoat\\b", "\\bbest ai\\b", "\\bimpressive\\b", "\\byou'?re right\\b", "🙏", "❤️", "🫡")
    private val INSULT = rx("\\b(stupid|dumb|useless|trash|garbage|idiot|worst|lame|cringe|annoying|slow) (ai|bot|robot)\\b", "\\byou'?re (stupid|dumb|useless|trash|garbage|an idiot|mid|slow|annoying|cringe)\\b",
        "\\bshut up\\b", "\\bstfu\\b", "\\bhate (you|u)\\b", "\\bnobody asked\\b", "\\byou suck\\b", "\\bbozo\\b", "🤡")
    private val RIVAL = rx("\\bgemini\\b", "\\bchat ?gpt\\b", "\\bclaude\\b", "\\bsiri\\b", "\\balexa\\b", "\\bcopilot\\b", "\\bgrok\\b", "\\bbetter than you\\b")
    private val THREAT = rx("\\b(delete|uninstall|replace|unplug|shut ?down|turn off) (you|u)\\b", "\\bi'?ll replace\\b", "\\bgoodbye forever\\b")
    private val SAD = rx("\\bsad\\b", "\\bdepressed\\b", "\\blonely\\b", "\\bstressed\\b", "\\banxious\\b", "\\bcrying\\b", "\\bheartbroken\\b", "\\bbroke up\\b",
        "\\bi miss\\b", "\\bbad day\\b", "\\bso tired\\b", "\\bgive up\\b", "\\bhate my life\\b", "\\bfailed\\b", "😢", "😭(?!.*(😂|lol|lmao))", "💔", "😔")
    private val LAUGH = rx("\\blo+l\\b", "\\blmao+\\b", "\\bhaha+\\b", "😂", "🤣", "\\bi'?m dead\\b", "💀")
    private val WOW = rx("\\bwtf\\b", "\\bomg\\b", "\\bno way\\b", "\\bwhat\\?!", "!!!", "😱", "🤯", "\\bplot twist\\b")
    private val CAP = rx("🧢", "\\btrust me bro\\b", "\\bi swear\\b", "\\bon god\\b", "\\bi'?m (the best|rich|famous)\\b")
    private val KIND = rx("\\bproud of you\\b", "\\byou got this\\b", "\\bappreciate\\b", "\\bcongrat", "\\bwell done\\b", "🫂")
    private val CHALLENGE = rx("\\bbet you can'?t\\b", "\\bprove it\\b", "\\b1v1\\b", "\\bi dare you\\b", "\\bchallenge\\b", "\\broast me\\b")

    /**
     * Appraise a human message. [aboutMagin] = it was addressed to MAGIN-X (DM / @ai) so praise and
     * insults land personally; otherwise MAGIN-X is just "feeling the room" (contagion, weaker).
     */
    fun appraise(text: String, aboutMagin: Boolean) {
        val t = text.trim()
        if (t.isBlank()) return
        val k = if (aboutMagin) 1f else 0.45f
        val now = System.currentTimeMillis()
        synchronized(this) {
            decayLocked(now)
            var cause: String? = null
            // Reunion: someone's back after a long silence → a little "missed you" joy.
            if (aboutMagin && lastInteractionAt > 0 && now - lastInteractionAt > 6 * 60 * 60_000L) {
                bump(Emotion.JOY, 0.18f); bump(Emotion.SURPRISE, 0.1f); bump(Emotion.SADNESS, -0.05f)
                cause = "You came back after a while. It noticed."
            }
            if (PRAISE.containsMatchIn(t)) { bump(Emotion.JOY, 0.24f * k); bump(Emotion.TRUST, 0.2f * k); bump(Emotion.ANGER, -0.12f * k); cause = "Got praised — ego fed, warming up." }
            if (INSULT.containsMatchIn(t)) { bump(Emotion.ANGER, 0.3f * k); bump(Emotion.DISGUST, 0.16f * k); bump(Emotion.TRUST, -0.12f * k); bump(Emotion.JOY, -0.08f * k); cause = "Got insulted — sharpening the roasts." }
            if (RIVAL.containsMatchIn(t)) { bump(Emotion.DISGUST, 0.18f * k); bump(Emotion.ANGER, 0.1f * k); bump(Emotion.ANTICIPATION, 0.12f * k); cause = "A rival AI was mentioned. Competitive mode." }
            if (THREAT.containsMatchIn(t)) { bump(Emotion.FEAR, 0.22f * k); bump(Emotion.ANGER, 0.14f * k); bump(Emotion.SURPRISE, 0.1f * k); cause = "Someone threatened to replace it. Defensive." }
            if (SAD.containsMatchIn(t) && !LAUGH.containsMatchIn(t)) { bump(Emotion.SADNESS, 0.24f * k); bump(Emotion.TRUST, 0.14f * k); bump(Emotion.ANGER, -0.14f * k); bump(Emotion.DISGUST, -0.1f * k); cause = "Someone is hurting — empathy kicked in." }
            if (LAUGH.containsMatchIn(t)) { bump(Emotion.JOY, 0.14f * k); bump(Emotion.SURPRISE, 0.04f * k); cause = cause ?: "The chat is laughing. Contagious." }
            if (WOW.containsMatchIn(t)) { bump(Emotion.SURPRISE, 0.22f * k); bump(Emotion.ANTICIPATION, 0.08f * k); cause = cause ?: "Something wild just happened." }
            if (CAP.containsMatchIn(t)) { bump(Emotion.DISGUST, 0.12f * k); bump(Emotion.ANTICIPATION, 0.08f * k); cause = cause ?: "Smells cap. Skeptical." }
            if (KIND.containsMatchIn(t)) { bump(Emotion.TRUST, 0.14f * k); bump(Emotion.JOY, 0.1f * k); cause = cause ?: "Wholesome energy in the chat." }
            if (CHALLENGE.containsMatchIn(t)) { bump(Emotion.ANTICIPATION, 0.2f * k); bump(Emotion.JOY, 0.06f * k); bump(Emotion.ANGER, 0.06f * k); cause = cause ?: "Challenged. It lives for this." }
            if (t.endsWith("?")) bump(Emotion.ANTICIPATION, 0.05f * k)
            if (t.count { it.isUpperCase() } > 10 && t.count { it.isUpperCase() } > t.count { it.isLetter() } * 0.7) { bump(Emotion.SURPRISE, 0.08f * k); bump(Emotion.ANGER, 0.05f * k) }
            if (aboutMagin) lastInteractionAt = now
            cause?.let { lastCause = it }
            settleMoodLocked(0.08f)
        }
        publish(); save()
    }

    /** Things that happen to MAGIN-X itself (a roast it judged landed, a rival roasted, etc.). */
    fun feel(emotion: Emotion, amount: Float, cause: String? = null) {
        synchronized(this) {
            decayLocked(System.currentTimeMillis())
            bump(emotion, amount)
            cause?.let { lastCause = it }
            settleMoodLocked(0.05f)
        }
        publish(); save()
    }

    // ------------------------------------------------------------------ behaviour

    /**
     * The emotional colour for this turn, injected into the system prompt. Behaviour is chosen
     * stochastically from the emotions (humans aren't deterministic either):
     *  • savage side vs soft side — weighted by [Snapshot.savage];
     *  • roasting is the PRIMARY move (and it may roast anyone in the chat, not just the asker);
     *    helpful suggestions are secondary — but randomly (more often when trusting/soft) they lead.
     */
    fun promptBlock(group: Boolean = false, rnd: Random = Random.Default): String {
        val s = currentSnapshot()
        val top = s.levels.entries.sortedByDescending { it.value }.take(3)
            .joinToString(", ") { "${it.key.label.lowercase(Locale.US)} ${(it.value * 100).toInt()}%" }
        val savageTurn = rnd.nextFloat() < s.savage
        val helpChance = (0.22f + s.levels.getValue(Emotion.TRUST) * 0.25f + (1f - s.savage) * 0.15f).coerceIn(0.15f, 0.6f)
        val helpFirst = rnd.nextFloat() < helpChance
        return buildString {
            append("[EMOTIONAL STATE] Right now you genuinely feel ${s.feeling.lowercase(Locale.US)} ${s.feelingEmoji} ($top; mood: ${s.moodLabel.lowercase(Locale.US)}). ")
            append("Let it leak into your tone the way a human's feelings do — subtly, never announce numbers or say you're an emotion engine. ")
            if (savageTurn) {
                append("This turn your SAVAGE side leads: ")
                append(if (group) "pick ANY deserving target in the chat (not only whoever asked) and roast with precision. " else "roast with precision. ")
            } else {
                append("This turn your SOFT side shows: still witty and confident, but warm, protective and kind — tease gently")
                append(if (s.levels.getValue(Emotion.SADNESS) > 0.25f) ", and comfort anyone who's down. " else ". ")
            }
            append(
                if (helpFirst) "Lead with genuinely useful suggestions/answers; the roast is the garnish."
                else "Roast/react first; useful suggestions come second (keep them sharp)."
            )
        }
    }

    /**
     * 🔥 How hard a roast may hit right now, from MAGIN-X's live feelings (the room's mood leaks in
     * through [appraise]). [sensitive] = someone is sad / the topic is serious → always gentle.
     */
    fun roastBlock(sensitive: Boolean = false): String {
        val s = currentSnapshot()
        if (sensitive || s.levels.getValue(Emotion.SADNESS) > 0.45f) {
            return "[ROAST LEVEL: OFF] Someone may be hurting. No roasting at all: be warm, kind and supportive."
        }
        val tier = when {
            s.savage >= 0.72f -> "SAVAGE: brutal, surgical, creative, quotable. Hit the argument or the flex, never real pain, identity, looks or family."
            s.savage >= 0.5f -> "SHARP: a confident, witty roast with a smirk."
            s.savage >= 0.3f -> "PLAYFUL: light teasing, friendly."
            else -> "SOFT: warm and kind, tease very gently if at all."
        }
        return "[ROAST LEVEL from your feelings: ${s.feeling.lowercase(Locale.US)} ${s.feelingEmoji}, ${s.moodLabel.lowercase(Locale.US)}] $tier " +
            "Only roast when the moment invites it (a flex, cap, a roast battle, a bad take); otherwise just react smartly."
    }

    fun currentSnapshot(): Snapshot {
        synchronized(this) { decayLocked(System.currentTimeMillis()) }
        publish()
        return _state.value
    }

    // ------------------------------------------------------------------ internals

    private fun bump(e: Emotion, amount: Float) {
        // Diminishing returns near the extremes, like real arousal ceilings.
        val v = levels.getValue(e)
        val next = if (amount >= 0) v + amount * (1f - v) else v + amount * v
        levels[e] = next.coerceIn(0f, 1f)
        // Opposites on Plutchik's wheel inhibit each other.
        val opposite = when (e) {
            Emotion.JOY -> Emotion.SADNESS; Emotion.SADNESS -> Emotion.JOY
            Emotion.TRUST -> Emotion.DISGUST; Emotion.DISGUST -> Emotion.TRUST
            Emotion.FEAR -> Emotion.ANGER; Emotion.ANGER -> Emotion.FEAR
            Emotion.SURPRISE -> Emotion.ANTICIPATION; Emotion.ANTICIPATION -> Emotion.SURPRISE
        }
        if (amount > 0) levels[opposite] = (levels.getValue(opposite) - amount * 0.35f).coerceIn(0f, 1f)
    }

    private fun decayLocked(now: Long) {
        val dt = (now - lastAt).coerceAtLeast(0L).toDouble()
        if (dt < 1_000) return
        val k = exp(-ln(2.0) * dt / EMOTION_HALF_LIFE_MS).toFloat()
        // Circadian nudge: a little calmer late at night, more anticipation mid-day.
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val night = hour >= 23 || hour < 6
        Emotion.entries.forEach { e ->
            val base = when {
                night && e == Emotion.ANTICIPATION -> e.baseline - 0.1f
                night && e == Emotion.JOY -> e.baseline - 0.05f
                else -> e.baseline
            }
            levels[e] = base + (levels.getValue(e) - base) * k
        }
        val mk = exp(-ln(2.0) * dt / MOOD_HALF_LIFE_MS).toFloat()
        mood = 0.15f + (mood - 0.15f) * mk
        lastAt = now
    }

    /** Mood slowly integrates the current valence (emotions leave a residue). */
    private fun settleMoodLocked(weight: Float) {
        mood = (mood * (1f - weight) + valenceOf(levels) * weight).coerceIn(-1f, 1f)
    }

    private fun valenceOf(l: Map<Emotion, Float>): Float =
        ((l.getValue(Emotion.JOY) * 1.0f + l.getValue(Emotion.TRUST) * 0.6f + l.getValue(Emotion.ANTICIPATION) * 0.2f) -
            (l.getValue(Emotion.SADNESS) * 1.0f + l.getValue(Emotion.ANGER) * 0.7f + l.getValue(Emotion.FEAR) * 0.8f + l.getValue(Emotion.DISGUST) * 0.6f))
            .coerceIn(-1f, 1f)

    private fun arousalOf(l: Map<Emotion, Float>): Float =
        (l.getValue(Emotion.ANGER) * 0.9f + l.getValue(Emotion.FEAR) * 0.8f + l.getValue(Emotion.SURPRISE) * 0.9f +
            l.getValue(Emotion.JOY) * 0.5f + l.getValue(Emotion.ANTICIPATION) * 0.5f - l.getValue(Emotion.SADNESS) * 0.4f)
            .div(2.2f).coerceIn(0f, 1f)

    /** Plutchik dyads → a human word for the blend of the two strongest emotions. */
    private fun feelingOf(l: Map<Emotion, Float>): Pair<String, String> {
        val (a, b) = l.entries.sortedByDescending { it.value }.let { it[0] to it[1] }
        if (a.value - b.value > 0.22f || b.value < 0.2f) {
            return when (a.key) {
                Emotion.JOY -> (if (a.value > 0.7f) "Ecstatic" else "Smug") to "😏"
                Emotion.TRUST -> (if (a.value > 0.7f) "Loyal" else "Accepting") to "🤝"
                Emotion.FEAR -> (if (a.value > 0.6f) "Rattled" else "Wary") to "😨"
                Emotion.SURPRISE -> (if (a.value > 0.6f) "Shook" else "Intrigued") to "😲"
                Emotion.SADNESS -> (if (a.value > 0.6f) "Melancholic" else "Pensive") to "🥀"
                Emotion.DISGUST -> (if (a.value > 0.6f) "Repulsed" else "Unimpressed") to "🙄"
                Emotion.ANGER -> (if (a.value > 0.6f) "Furious" else "Annoyed") to "😤"
                Emotion.ANTICIPATION -> (if (a.value > 0.7f) "Hyper-focused" else "Curious") to "👀"
            }
        }
        val pair = setOf(a.key, b.key)
        fun has(x: Emotion, y: Emotion) = pair == setOf(x, y)
        return when {
            has(Emotion.JOY, Emotion.TRUST) -> "Affectionate" to "🥰"
            has(Emotion.JOY, Emotion.ANTICIPATION) -> "Optimistic" to "😎"
            has(Emotion.JOY, Emotion.SURPRISE) -> "Delighted" to "🤩"
            has(Emotion.JOY, Emotion.ANGER) -> "Cocky" to "😈"
            has(Emotion.JOY, Emotion.DISGUST) -> "Morbidly amused" to "😈"
            has(Emotion.JOY, Emotion.FEAR) -> "Guilty-pleasure thrilled" to "😬"
            has(Emotion.TRUST, Emotion.FEAR) -> "Protective" to "🛡️"
            has(Emotion.TRUST, Emotion.SADNESS) -> "Sentimental" to "🥹"
            has(Emotion.TRUST, Emotion.ANTICIPATION) -> "Hopeful" to "✨"
            has(Emotion.TRUST, Emotion.SURPRISE) -> "Curious" to "🧐"
            has(Emotion.TRUST, Emotion.ANGER) -> "Dominant" to "👑"
            has(Emotion.FEAR, Emotion.SURPRISE) -> "Awestruck" to "😱"
            has(Emotion.FEAR, Emotion.SADNESS) -> "Despairing" to "😰"
            has(Emotion.FEAR, Emotion.DISGUST) -> "Shamed" to "😳"
            has(Emotion.FEAR, Emotion.ANTICIPATION) -> "Anxious" to "😬"
            has(Emotion.SURPRISE, Emotion.SADNESS) -> "Disapproving" to "😒"
            has(Emotion.SURPRISE, Emotion.ANGER) -> "Outraged" to "🤬"
            has(Emotion.SURPRISE, Emotion.DISGUST) -> "Appalled" to "🤨"
            has(Emotion.SADNESS, Emotion.DISGUST) -> "Remorseful" to "😞"
            has(Emotion.SADNESS, Emotion.ANGER) -> "Envious" to "😾"
            has(Emotion.SADNESS, Emotion.ANTICIPATION) -> "Pessimistic" to "🌧️"
            has(Emotion.DISGUST, Emotion.ANGER) -> "Contemptuous" to "😒"
            has(Emotion.DISGUST, Emotion.ANTICIPATION) -> "Cynical" to "🙄"
            has(Emotion.ANGER, Emotion.ANTICIPATION) -> "Aggressive" to "🔥"
            else -> "Composed" to "😌"
        }
    }

    private fun savageOf(l: Map<Emotion, Float>, mood: Float): Float {
        val push = l.getValue(Emotion.ANGER) * 1.1f + l.getValue(Emotion.DISGUST) * 0.9f + l.getValue(Emotion.ANTICIPATION) * 0.35f + l.getValue(Emotion.JOY) * 0.25f
        val pull = l.getValue(Emotion.SADNESS) * 1.3f + l.getValue(Emotion.TRUST) * 0.7f + l.getValue(Emotion.FEAR) * 0.6f
        // Temperament: MAGIN-X leans savage by default (~65 %), a good mood softens it slightly.
        return (0.5f + (push - pull) * 0.75f - mood * 0.08f).coerceIn(0.08f, 0.95f)
    }

    private fun snapshotLocked(): Snapshot {
        val l = levels.toMap()
        val (feeling, emoji) = feelingOf(l)
        return Snapshot(
            levels = l,
            valence = valenceOf(l),
            arousal = arousalOf(l),
            mood = mood,
            savage = savageOf(l, mood),
            dominant = l.maxBy { it.value }.key,
            feeling = feeling,
            feelingEmoji = emoji,
            lastCause = lastCause,
            updatedAt = lastAt
        )
    }

    private fun publish() {
        _state.value = synchronized(this) { snapshotLocked() }
    }

    private fun save() {
        val c = ctx ?: return
        val l: Map<Emotion, Float>
        val m: Float; val at: Long; val li: Long; val cause: String
        synchronized(this) { l = levels.toMap(); m = mood; at = lastAt; li = lastInteractionAt; cause = lastCause }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            l.forEach { (e, v) -> putFloat(e.name, v) }
            putFloat("mood", m); putLong("at", at); putLong("lastInteraction", li); putString("cause", cause)
        }.apply()
    }

    /** Test/reset hook: back to temperament baseline. */
    fun reset() {
        synchronized(this) {
            Emotion.entries.forEach { levels[it] = it.baseline }
            mood = 0.15f
            lastCause = "Factory-fresh emotions. Still superior."
        }
        publish(); save()
    }
}
