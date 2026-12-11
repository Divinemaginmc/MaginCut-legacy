package com.example.engine.text

import kotlin.math.exp
import kotlin.math.pow

/*
 * Text engine effects: pure timing maths (JVM unit-tested). The Compose renderer is AbsText.kt.
 * "Intro" effects play once (letters arrive), "loop" effects keep running while the text is on screen.
 */
enum class TextEffect(val label: String, val intro: Boolean, val loops: Boolean, val perLetter: Boolean) {
    NONE("None", false, false, false),
    SPLIT_RISE("Split rise", true, false, true),
    KINETIC_POP("Kinetic pop", true, false, true),
    TYPEWRITER("Typewriter", true, false, false),
    SCRAMBLE("Decode", true, false, false),
    CHROME("Liquid chrome", false, true, false),
    SHIMMER("Shimmer", false, true, false),
    NEON("Neon", false, true, false),
    GLITCH("Glitch", false, true, false),
    WAVE("Wave", false, true, true);

    companion object {
        fun parse(s: String?): TextEffect? = entries.firstOrNull { it.name == s }
        val INTROS = entries.filter { it.intro }
        val LOOPS = entries.filter { it.loops }
    }
}

object TextTiming {
    /** Gap between letters for per-letter intros. */
    const val STAGGER_MS = 38f
    /** Time one letter takes to land. */
    const val LETTER_MS = 520f

    /** Total length of an intro for [count] letters (ms), before global motion speed. */
    fun introMs(effect: TextEffect, count: Int): Float = when (effect) {
        TextEffect.SPLIT_RISE, TextEffect.KINETIC_POP -> LETTER_MS + STAGGER_MS * (count - 1).coerceAtLeast(0)
        TextEffect.TYPEWRITER -> 34f * count + 120f
        TextEffect.SCRAMBLE -> 26f * count + 420f
        else -> 0f
    }

    /** Raw 0–1 progress of letter [i] at [ms] into the intro. */
    fun letter(ms: Float, i: Int): Float = ((ms - i * STAGGER_MS) / LETTER_MS).coerceIn(0f, 1f)

    /** Exponential ease-out: the "crispy" settle used by the editor UI (fast attack, long soft tail). */
    fun expoOut(t: Float): Float = if (t >= 1f) 1f else 1f - 2f.pow(-10f * t)

    /** Back ease-out with overshoot [s] (≈1.7 = classic). */
    fun backOut(t: Float, s: Float = 1.9f): Float { val x = t - 1f; return 1f + (s + 1f) * x * x * x + s * x * x }

    /** Under-damped spring 0 → 1 over t ∈ 0–1 (used by Kinetic pop letters). */
    fun springOut(t: Float): Float = if (t >= 1f) 1f else (1f - exp(-6.5f * t) * kotlin.math.cos(11f * t)).toFloat()

    /** Letters shown by the typewriter. */
    fun typed(ms: Float, count: Int): Int = (ms / 34f).toInt().coerceIn(0, count)

    private const val GLYPHS = "ABCDEFGHJKLMNPQRSTUVWXYZ0123456789#%&@$*+=/<>"

    /**
     * Decode effect: each character resolves left → right; unresolved ones cycle through glyphs.
     * Deterministic for a given [seed] and [ms] so it can be tested and never flickers between recompositions.
     */
    fun scramble(target: String, ms: Float, seed: Int = 7): String {
        val sb = StringBuilder(target.length)
        val tick = (ms / 45f).toInt()
        target.forEachIndexed { i, c ->
            val resolveAt = 420f + i * 26f
            sb.append(
                when {
                    c == ' ' || ms >= resolveAt -> c
                    ms < i * 12f -> ' '
                    else -> GLYPHS[((i * 31 + tick * 17 + seed) and 0x7fffffff) % GLYPHS.length]
                },
            )
        }
        return sb.toString()
    }
}
