package com.absolute.maginx

import com.absolute.maginx.ai.Pace
import org.junit.Assert.assertEquals
import org.junit.Test

class PaceTest {
    private fun of(t: String, file: Boolean = false, img: Boolean = false, deep: Boolean = false) = Pace.of(t, file, img, deep)

    @Test
    fun simpleMessagesAreQuick() {
        listOf("hi", "thanks!", "who are you?", "what's 12 x 9", "roast my ex", "good morning MAGIN X").forEach {
            assertEquals(it, Pace.Level.QUICK, of(it))
        }
    }

    @Test
    fun decisionsAndHardJobsThinkDeeper() {
        listOf(
            "Should I quit my job to start a business?",
            "Which is better for my startup, Kotlin or Flutter?",
            "Give me the pros and cons of renting vs buying",
            "Solve this equation: 3x + 7 = 2x - 5",
            "Help me debug why my app crashes on launch"
        ).forEach { assertEquals(it, Pace.Level.DEEP, of(it)) }
        assertEquals(Pace.Level.DEEP, of("hi", deep = true))
        assertEquals(Pace.Level.DEEP, of("a".repeat(950)))
    }

    @Test
    fun psychoroastTestPromptsAreNormalNotSlowed() {
        listOf(
            "My friend always acts superior but gets defensive whenever someone corrects him.",
            "Someone keeps making me feel guilty whenever I say no. Analyse what's happening.",
            "I spent three hours explaining something to someone who wasn't even listening. Roast the situation.",
            "Analyse someone who constantly brags about being intelligent but never demonstrates it. Give me a psychological breakdown and a savage roast."
        ).forEach { assertEquals(it, Pace.Level.NORMAL, of(it)) }
        assertEquals(Pace.Level.NORMAL, of("hi", file = true))
        assertEquals(Pace.Level.NORMAL, of("what is this", img = true))
    }

    @Test
    fun hedgeAndLabel() {
        assertEquals(1_100L, Pace.hedgeMs(Pace.Level.QUICK))
        assertEquals(6_000L, Pace.hedgeMs(Pace.Level.DEEP))
        assertEquals("thought 2s", Pace.label(1_800))
        assertEquals("thought 1s", Pace.label(120))
    }
}
