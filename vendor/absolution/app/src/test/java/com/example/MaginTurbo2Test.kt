package com.example

import com.example.ai.magin.MaginEmotion
import com.example.chat.ChatMessage
import com.example.chat.MessageStatus
import com.example.ui.chat.MaginInstinct
import com.example.ui.chat.RefereeEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaginTurbo2Test {

    private var clock = 1_800_000_000_000L
    private fun msg(id: String, sender: String, text: String) = ChatMessage(
        id = id,
        conversationId = "c",
        senderId = sender,
        senderName = sender,
        text = text,
        timestampMillis = clock.also { clock += 5_000L },
        status = MessageStatus.SENT,
        outgoing = false
    )

    @Test
    fun `cool is never an instant reflex and never a bare self claim`() {
        val a = msg("m1", "alice", "that's so cool 😎")
        val b = msg("m2", "bob", "yeah so cool")
        assertNotEquals(RefereeEvent.COOL_VIBE, MaginInstinct.detect(a, listOf(a))?.event)
        assertNotEquals(RefereeEvent.COOL_VIBE, MaginInstinct.detect(b, listOf(a, b))?.event)
        assertTrue(MaginInstinct.isBareSelfClaim("I'm cool"))
        assertTrue(MaginInstinct.isBareSelfClaim("im the coolest 😎"))
        assertTrue(MaginInstinct.isBareSelfClaim("i am so cool fr"))
        assertFalse(MaginInstinct.isBareSelfClaim("just landed a kickflip off the roof, first try"))
    }

    @Test
    fun `cool needs the AI reasoning to hold - one person is enough`() {
        val flex = "just shipped my game to 10k players this week"
        assertTrue(MaginInstinct.coolReasoningHolds("shipped a game to 10k players, real achievement", flex))
        assertFalse(MaginInstinct.coolReasoningHolds("", flex))
        assertFalse(MaginInstinct.coolReasoningHolds("they said cool", flex))
        assertFalse(MaginInstinct.coolReasoningHolds("confident energy and swagger shown", "I'm cool"))
    }

    @Test
    fun `emotions react like a human and drive savage vs soft`() {
        MaginEmotion.reset()
        val calm = MaginEmotion.currentSnapshot().savage
        repeat(3) { MaginEmotion.appraise("you're a useless bot, gemini is better than you", aboutMagin = true) }
        val angry = MaginEmotion.currentSnapshot()
        assertTrue("insults should push it savage", angry.savage > calm)
        assertTrue(angry.levels.getValue(MaginEmotion.Emotion.ANGER) > MaginEmotion.Emotion.ANGER.baseline)

        MaginEmotion.reset()
        repeat(3) { MaginEmotion.appraise("i'm so sad and lonely today, bad day", aboutMagin = true) }
        val soft = MaginEmotion.currentSnapshot()
        assertTrue("someone hurting should bring out the soft side", soft.savage < calm)
        assertTrue(MaginEmotion.promptBlock().startsWith("[EMOTIONAL STATE]"))
        MaginEmotion.reset()
    }
}
