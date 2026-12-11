package com.example

import com.example.ai.brains.Variety
import com.example.voice.VoiceCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The mob cast must not repeat itself: lines, creative angles and voice deliveries all rotate. */
class VarietyTest {
    @Before fun reset() = Variety.resetForTest()

    @Test fun bankNeverRepeatsBackToBackAndCoversEveryLine() {
        val bank = listOf("a", "b", "c", "d", "e")
        val seq = (1..50).map { Variety.pick(bank) }
        assertTrue(seq.zipWithNext().none { it.first == it.second })
        seq.chunked(5).forEach { assertEquals(5, it.toSet().size) }
    }

    @Test fun nearDuplicatesAreStaleFreshLinesPass() {
        Variety.remember("herobrine", "Mortals, your messages are weak and your aura is weaker.")
        assertTrue(Variety.isStale("herobrine", "Mortals your messages are weak and your aura is even weaker"))
        assertTrue(Variety.isStale("e303", "Mortals, your messages are weak and your aura is weaker!"))
        assertFalse(Variety.isStale("herobrine", "The storm remembers every word you typed tonight."))
    }

    @Test fun promptCarriesMemoryAndDirection() {
        Variety.remember("magin", "Bow before the referee.")
        val block = Variety.promptBlock("magin")
        assertTrue(block.contains("Bow before the referee."))
        assertTrue(block.contains("Creative direction"))
    }

    @Test fun deliveriesRotate() {
        val tags = (1..12).map { Variety.deliveryTag(VoiceCharacter.HEROBRINE) }
        assertTrue(tags.zipWithNext().none { it.first == it.second })
        assertTrue(tags.toSet().size >= 5)
        (1..500).map { Variety.rateJitter(1f) }.forEach { assertTrue(it in 0.985f..1.015f) }
    }
}
