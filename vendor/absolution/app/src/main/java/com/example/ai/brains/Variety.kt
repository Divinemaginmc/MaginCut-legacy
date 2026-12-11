package com.example.ai.brains

import com.example.voice.VoiceCharacter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * 🎲 Anti-repetition engine for the whole mob cast (lines AND voices).
 *
 *  - [pick]: shuffle-bag picking for offline line banks. Every line plays once before any repeats,
 *    and a refill never starts with the line that just played.
 *  - [remember] / [isStale]: each brain sees its own last lines, and anything too close to a recent
 *    line from ANY mob (same opener, ≥ 60% word overlap) gets rejected and rewritten.
 *  - [direction]: a rotating creative direction per line (a fresh angle, a callback, a pun,
 *    ultra-short, a question…), so the same moment never gets the same shape of answer twice.
 *  - [deliveryTag] / [rateJitter]: a pool of acted Orpheus tags per character plus a ±1.5% playback
 *    nudge, so even a line that repeats is delivered differently.
 *
 * Pure Kotlin, no Android types: unit-testable on the JVM.
 */
object Variety {

    // ------------------------------------------------------------------ shuffle bags

    private class Bag(val size: Int) {
        val queue = ArrayDeque<Int>()
        var last = -1
    }

    private val bags = ConcurrentHashMap<String, Bag>()

    /** One item from [bank], keyed by [key] (defaults to the bank's identity). Never the same item twice in a row. */
    fun <T> pick(bank: List<T>, key: String = "b" + System.identityHashCode(bank), rnd: Random = Random.Default): T {
        require(bank.isNotEmpty()) { "empty bank" }
        if (bank.size == 1) return bank[0]
        val bag = bags.compute(key) { _, old -> if (old == null || old.size != bank.size) Bag(bank.size) else old }!!
        synchronized(bag) {
            if (bag.queue.isEmpty()) {
                val order = bank.indices.shuffled(rnd).toMutableList()
                // Don't open the new cycle with the line that closed the previous one.
                if (order.first() == bag.last) order.add(order.removeAt(0))
                bag.queue.addAll(order)
            }
            val i = bag.queue.removeFirst()
            bag.last = i
            return bank[i]
        }
    }

    // ------------------------------------------------------------------ line memory

    private const val PER_CHARACTER = 12
    private const val GLOBAL = 40
    private val byCharacter = ConcurrentHashMap<String, ArrayDeque<String>>()
    private val global = ArrayDeque<String>()

    fun remember(ch: VoiceCharacter, line: String) = remember(ch.id, line)

    @Synchronized
    fun remember(characterId: String, line: String) {
        val clean = line.trim()
        if (clean.isBlank()) return
        val mine = byCharacter.getOrPut(characterId) { ArrayDeque() }
        mine.addLast(clean); while (mine.size > PER_CHARACTER) mine.removeFirst()
        global.addLast(clean); while (global.size > GLOBAL) global.removeFirst()
    }

    @Synchronized
    fun recentOf(characterId: String, n: Int = 6): List<String> = byCharacter[characterId]?.toList()?.takeLast(n).orEmpty()

    @Synchronized
    private fun allRecent(): List<String> = global.toList()

    /** True when [line] is a rerun: same 3-word opener as a recent line, or ≥ 60% word overlap with one. */
    fun isStale(characterId: String, line: String): Boolean {
        val words = words(line)
        if (words.isEmpty()) return true
        val opener = words.take(3).joinToString(" ")
        val mine = recentOf(characterId, PER_CHARACTER)
        val pool = (mine + allRecent()).distinct()
        return pool.any { old ->
            val ow = words(old)
            if (ow.isEmpty()) return@any false
            if (words.size >= 3 && ow.size >= 3 && ow.take(3).joinToString(" ") == opener && old in mine.takeLast(6)) return@any true
            similarity(words.toSet(), ow.toSet()) >= 0.6
        }
    }

    fun similarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.count { it in b }
        return inter.toDouble() / (a.size + b.size - inter)
    }

    private fun words(s: String): List<String> =
        s.lowercase(Locale.ROOT).replace(Regex("\\[[^\\]]*]"), " ").split(Regex("[^a-z0-9']+")).filter { it.length > 1 }

    // ------------------------------------------------------------------ creative directions

    private val DIRECTIONS = listOf(
        "Use a fresh, unexpected metaphor nobody in this chat has used.",
        "Make it a rhetorical question.",
        "Quote or twist ONE specific word someone actually said in the recent chat.",
        "Be brutally short: six words or fewer.",
        "Drop a clever gaming pun or reference.",
        "Call back to something said earlier in the chat.",
        "Deliver it like a quiet threat or a secret.",
        "Hype it up like a sports commentator.",
        "Speak to one person directly by name.",
        "Answer the last mob or person who spoke instead of announcing.",
        "Dry understatement, deadpan.",
        "Make a bold prediction about what happens next.",
        "Turn it into a tiny boast about yourself.",
        "Use a street-style phrase, but keep it in character.",
        "Give a surprising compliment wrapped in sarcasm."
    )

    /** One creative direction for the next line of [characterId] (shuffle-bag, so it rotates). */
    fun direction(characterId: String, rnd: Random = Random.Default): String = pick(DIRECTIONS, "dir:$characterId", rnd)

    /** Prompt block: the character's own last lines + this line's creative direction. */
    fun promptBlock(characterId: String): String = buildString {
        val mine = recentOf(characterId, 6)
        if (mine.isNotEmpty()) {
            append("Your last lines (NEVER reuse their words, opener or structure):\n")
            mine.forEach { append("- ").append(it.take(120)).append('\n') }
        }
        val others = allRecent().takeLast(6).filter { it !in mine }
        if (others.isNotEmpty()) {
            append("Other mobs just said (don't echo them):\n")
            others.forEach { append("- ").append(it.take(100)).append('\n') }
        }
        append("Creative direction for THIS line: ").append(direction(characterId))
    }

    // ------------------------------------------------------------------ voice delivery

    /** Acted Orpheus tags per character ("" = natural read). Unknown tags are ignored by Orpheus. */
    private val TAGS: Map<VoiceCharacter, List<String>> = mapOf(
        VoiceCharacter.MAGIN_X to listOf("[gasp]", "[chuckle]", "", "[smug]", "[dramatic]", "[whisper]"),
        VoiceCharacter.HEROBRINE to listOf("[sigh]", "[whisper]", "", "[menacing]", "[dark chuckle]", "[slowly]"),
        VoiceCharacter.ENTITY_303 to listOf("[laugh]", "[cackle]", "", "[glitchy]", "[excited]", "[fast]"),
        VoiceCharacter.TWIN to listOf("", "[excited]", "[confident]", "[cheering]", "[laugh]"),
        VoiceCharacter.WARDEN to listOf("[groan]", "[growl]", "[deep breath]", "[slowly]", ""),
        VoiceCharacter.DRAGON to listOf("[groan]", "[scoff]", "[regal]", "[sigh]", "[dramatic]", ""),
        VoiceCharacter.GOLEM to listOf("", "[calm]", "[gentle]", "[hmm]"),
        VoiceCharacter.CREEPER_S to listOf("[sarcastic]", "[chuckle]", "", "[smooth]", "[yawn]"),
        VoiceCharacter.SKELETON to listOf("[laugh]", "[scoff]", "[sarcastic]", "", "[chuckle]"),
        VoiceCharacter.CREEPER_W to listOf("[gasp]", "[excited]", "[giggle]", "[shout]", ""),
        VoiceCharacter.ALLAY to listOf("", "[giggle]", "[soft]", "[sing-song]", "[happy]"),
        VoiceCharacter.VILLAGER to listOf("[gasp]", "[hmm]", "", "[confused]", "[laugh]")
    )

    /** Next delivery tag for [ch] ("[tag] " or ""), rotating through its pool. */
    fun deliveryTag(ch: VoiceCharacter, rnd: Random = Random.Default): String {
        val pool = TAGS[ch] ?: return ch.groqTag
        val t = pick(pool, "tag:${ch.id}", rnd)
        return if (t.isBlank()) "" else "$t "
    }

    /** The delivery pool of [ch], as "[tag] " / "" strings. */
    fun deliveryPool(ch: VoiceCharacter): List<String> = TAGS[ch].orEmpty().map { if (it.isBlank()) "" else "$it " }

    /** ±4% playback-speed nudge per take (keeps the character, kills the copy-paste feel). */
    fun rateJitter(base: Float, rnd: Random = Random.Default): Float = base * (0.985f + rnd.nextFloat() * 0.03f)

    /** Test hook. */
    @Synchronized
    fun resetForTest() { bags.clear(); byCharacter.clear(); global.clear() }
}
