package com.example

import com.example.ai.magin.MaginAction
import com.example.ai.magin.MaginActions
import com.example.ai.magin.MaginConfirm
import com.example.ai.magin.MaginMsg
import com.example.ai.magin.MaginThink
import com.example.ai.magin.NvidiaBudget
import com.example.ai.NvidiaNimClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MobsAiCoreTest {

    @Test
    fun `nvidia budget caps ultra and protects the daily total`() {
        NvidiaBudget.resetForTest(NvidiaBudget.Level.SAVER)
        repeat(NvidiaBudget.Level.SAVER.dailyUltra) { assertTrue(NvidiaBudget.tryAcquire(ultra = true, background = false)) }
        assertFalse("ultra cap reached", NvidiaBudget.tryAcquire(ultra = true, background = false))
        assertFalse(NvidiaBudget.ultraAvailable())
        // normal calls still allowed
        assertTrue(NvidiaBudget.tryAcquire(ultra = false, background = false))
        NvidiaBudget.resetForTest()
    }

    @Test
    fun `background work stops using nvidia after its per-minute share`() {
        NvidiaBudget.resetForTest(NvidiaBudget.Level.GENEROUS)
        var granted = 0
        repeat(20) { if (NvidiaBudget.tryAcquire(ultra = false, background = true)) granted++ }
        assertTrue("background share is small", granted in 1..6)
        NvidiaBudget.resetForTest()
    }

    @Test
    fun `answer cache returns the same hard answer for free`() {
        NvidiaBudget.resetForTest()
        val msgs = listOf(MaginMsg("system", "x"), MaginMsg("user", "Explain quantum tunnelling step by step"))
        val key = NvidiaBudget.cacheKey(msgs)
        assertNotNull(key)
        assertNull(NvidiaBudget.cached(key))
        NvidiaBudget.remember(key, "A".repeat(80))
        assertEquals("A".repeat(80), NvidiaBudget.cached(key))
        NvidiaBudget.resetForTest()
    }

    @Test
    fun `ultra class models are recognised`() {
        assertTrue(NvidiaNimClient.isBigModel("nvidia/nemotron-3-ultra-550b-a55b"))
        assertTrue(NvidiaNimClient.isBigModel("mistralai/mistral-large-4-1t-a52b"))
        assertFalse(NvidiaNimClient.isBigModel("nvidia/nemotron-3.5-bolt-e4b"))
        assertFalse(NvidiaNimClient.isBigModel("nvidia/nemotron-3.5-super-vl-120b-a12b"))
    }

    @Test
    fun `hard task detection only fires on genuinely hard requests`() {
        assertFalse(MaginThink.isHard("yo what's up"))
        assertFalse(MaginThink.isHard("lol that's funny"))
        assertTrue(MaginThink.isHard("Can you debug this Kotlin crash? NullPointerException in onCreate"))
        assertTrue(MaginThink.isHard("solve 3x + 7 = 22 step by step"))
        assertTrue(MaginThink.isHard("pros and cons of moving to Berlin vs staying in Nairobi"))
    }

    @Test
    fun `admin tags parse and risky ones need confirmation`() {
        val p = MaginActions.parse("On it.\n[ACTION:OPEN_TAB:watch] [ACTION:MUSIC_NEXT] [ACTION:CLEAR_CHAT] [ACTION:REMIND:call mom at 7pm]")
        assertEquals("On it.", p.text)
        assertTrue(p.actions.contains(MaginAction.OpenTab(MaginAction.Tab.WATCH)))
        assertTrue(p.actions.contains(MaginAction.Music(MaginAction.MusicCmd.NEXT)))
        assertTrue(p.actions.contains(MaginAction.Reminder("call mom at 7pm")))
        val (safe, risky) = MaginConfirm.split("t", p.actions)
        assertEquals(listOf<MaginAction>(MaginAction.ClearChat), risky)
        assertEquals(3, safe.size)
        assertTrue(MaginConfirm.consume("t", "yes") is MaginConfirm.Outcome.Confirmed)
        MaginConfirm.split("t", listOf(MaginAction.SignOut))
        assertTrue(MaginConfirm.consume("t", "wait no") is MaginConfirm.Outcome.Cancelled)
        assertTrue(MaginConfirm.consume("t", "yes") is MaginConfirm.Outcome.None)
    }

    @Test
    fun `grader prefers the substantive on-topic answer`() {
        val q = "how do I reverse a linked list in kotlin code"
        val good = "Use three pointers.\n```kotlin\nfun reverse(h: Node?): Node? { var p: Node? = null; var c = h; while (c != null) { val n = c.next; c.next = p; p = c; c = n }; return p }\n```\nO(n) time, O(1) space — reverse a linked list in kotlin."
        val bad = "I'm sorry, but I can't help with that."
        assertTrue(MaginThink.heuristicScore(q, good) > MaginThink.heuristicScore(q, bad))
    }
}
