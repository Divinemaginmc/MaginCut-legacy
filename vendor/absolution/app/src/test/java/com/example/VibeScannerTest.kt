package com.example

import com.example.chat.ChatMessage
import com.example.chat.MessageStatus
import com.example.ui.chat.MediaSanitizer
import com.example.ui.chat.VibeScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibeScannerTest {

    private var now = 1_800_000_000_000L
    private var n = 0
    private val all = ArrayList<ChatMessage>()

    private fun say(sender: String, text: String, gapMs: Long = 4_000L): ChatMessage {
        now += gapMs
        val m = ChatMessage(
            id = "m${n++}", conversationId = "c", senderId = sender, senderName = sender, text = text,
            timestampMillis = now, status = MessageStatus.SENT, outgoing = false
        )
        all.add(m)
        return m
    }

    private fun scanner() = VibeScanner { now }

    @Test
    fun `normal chat never gets a peak and no single message is a popup`() {
        val s = scanner()
        s.prime(emptyList())
        val lines = listOf(
            "a" to "hey what are you up to", "b" to "just got home from work", "a" to "nice, dinner plans?",
            "b" to "probably pasta", "a" to "that's so cool 😎", "b" to "I'm cool", "a" to "same here honestly"
        )
        lines.forEach { (who, t) ->
            say(who, t)
            val beat = s.feed(all)
            assertNull("no peak on normal messages: $t", beat?.peak)
            assertNull(beat?.tier)
        }
        assertEquals(0, s.stars())
    }

    @Test
    fun `history is primed and never replayed`() {
        val s = scanner()
        repeat(6) { i -> say(if (i % 2 == 0) "a" else "b", "ratio, skill issue, cope 🤡") }
        s.prime(all)
        assertNull(s.feed(all))
    }

    @Test
    fun `roast exchange raises wanted level and ends in a knockout`() {
        val s = scanner()
        s.prime(emptyList())
        val peaks = ArrayList<VibeScanner.PeakKind>()
        val tiers = ArrayList<VibeScanner.Tier>()
        val script = listOf(
            "a" to "bro you look like an npc 🤡",
            "b" to "cope harder, skill issue",
            "a" to "ratio + you fell off",
            "b" to "who asked bozo",
            "a" to "touch grass, you're cooked",
            "b" to "shut up you're wrong",
            "a" to "your mom said you're mid",
            "c" to "LMAOOO 💀💀 I'm dead"
        )
        script.forEach { (who, t) ->
            say(who, t, gapMs = 9_000L)
            s.feed(all)?.let { b -> b.peak?.let { peaks.add(it.kind) }; b.tier?.let { tiers.add(it) } }
        }
        assertTrue("stars rose with the beef: ${s.wanted}", peaks.contains(VibeScanner.PeakKind.KNOCKOUT) || s.stars() >= 2)
        assertTrue("a roast exchange or knockout was detected: $peaks", peaks.any { it == VibeScanner.PeakKind.ROAST_EXCHANGE || it == VibeScanner.PeakKind.KNOCKOUT })
        // Never two interventions back-to-back inside the global cooldown.
        assertTrue(peaks.size <= 3)
    }

    @Test
    fun `knockout names the winner and the loser`() {
        val s = scanner()
        s.prime(emptyList())
        var ko: VibeScanner.Peak? = null
        listOf(
            "a" to "you look like an npc 🤡", "b" to "cope, skill issue", "a" to "ratio bozo",
            "b" to "shut up, liar", "a" to "you fell off so hard, touch grass", "c" to "LMAO 😂😂"
        ).forEach { (who, t) ->
            say(who, t, gapMs = 30_000L)
            s.feed(all)?.peak?.let { if (it.kind == VibeScanner.PeakKind.KNOCKOUT) ko = it }
        }
        val k = ko
        assertNotNull("knockout expected", k)
        assertEquals("a", k!!.winnerSender)
        assertEquals("b", k.loserSender)
        assertTrue(k.auraDelta > 0)
    }

    @Test
    fun `wanted level cools down slowly in chill chat`() {
        val s = scanner()
        s.restore(3.5f, 100L)
        now += 60_000L
        s.tick()
        now += 120_000L
        s.tick()
        assertTrue(s.wanted < 3.5f)
        assertTrue(s.wanted > 1.5f)
    }

    @Test
    fun `media sanitizer decodes entities and fixes gifv`() {
        assertEquals("https://i.imgur.com/abc.gif", MediaSanitizer.clean("https://i.imgur.com/abc.gifv"))
        assertEquals("https://preview.redd.it/x.png?width=640&format=png", MediaSanitizer.clean("https://preview.redd.it/x.png?width=640&amp;format=png"))
        assertEquals("https://a.b/c.jpg?x=1&y=2", MediaSanitizer.clean("https://a.b/c.jpg?x=1&amp;amp;y=2"))
        assertTrue(MediaSanitizer.isVideo("https://v.redd.it/x/DASH_720.mp4?source=fallback"))
        assertFalse(MediaSanitizer.isVideo("https://i.imgur.com/abc.gifv"))
        assertEquals("https://imgflip.com", MediaSanitizer.FALLBACK)
    }
}
