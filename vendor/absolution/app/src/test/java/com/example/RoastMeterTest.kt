package com.example

import com.example.ui.chat.RoastMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The vibe reader must see crafted roasts as heat (they used to read as 😎 Chill), and never a roast in kind words. */
class RoastMeterTest {
    private fun s(t: String) = RoastMeter.score(t)

    @Test fun craftedRoastsScoreHigh() {
        listOf(
            "you're so ugly even your mirror filed a complaint 💀",
            "your haircut looks like a windows update that never finished",
            "you have zero rizz and negative aura lmao",
            "you look like you got dressed in the dark by a blind raccoon and you still think you're the main character, sit down"
        ).forEach { assertTrue(it, s(it) >= 0.65f) }
        listOf("bro looks like a failed captcha", "imagine being this broke and this loud", "nobody asked bro 😭")
            .forEach { assertTrue(it, s(it) >= 0.4f) }
    }

    @Test fun roastingTheAiIsDetected() {
        val r = RoastMeter.read("MAGIN you're just a calculator with anxiety")
        assertTrue(r.atAi)
        assertTrue(r.score >= 0.65f)
        assertTrue(s("stupid bot") >= 0.45f)
    }

    @Test fun calmSupportiveAndSadMessagesStayZero() {
        listOf(
            "chill bro 😎", "you got this, proud of you", "what time is the meeting tomorrow?",
            "my grandma passed away last night", "haha that's so funny", "can you help me with my homework",
            "where is my calculator", "you are just a sweetheart"
        ).forEach { assertTrue(it, s(it) < 0.25f) }
        assertTrue(s("I'm so dumb lol") < 0.2f)
    }

    @Test fun meterRewardsSavageryAndDrainsOnChill() {
        assertEquals(48f, RoastMeter.meterGain(0.9f, argue = false, laugh = false))
        assertTrue(RoastMeter.meterGain(0.7f, false, false) > RoastMeter.meterGain(0.3f, false, false))
        assertTrue(RoastMeter.meterGain(0f, false, false) < 0f)
        // three savage roasts in a row fill the meter → instant ambush
        assertTrue(RoastMeter.meterGain(0.7f, false, false) * 3 >= 100f)
    }
}
