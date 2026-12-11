package com.example

import com.example.voice.GroqTts
import com.example.voice.VoiceCharacter
import com.example.voice.VoiceFx
import com.example.voice.VoiceQueueManager
import com.example.voice.VoiceSamples
import com.example.voice.VoiceText
import com.example.voice.Wav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqVoiceTest {

    private val orpheusVoices = setOf("autumn", "diana", "hannah", "austin", "daniel", "troy")

    @Test
    fun `every voice has a valid Orpheus voice and sane speed`() {
        VoiceCharacter.entries.forEach { ch ->
            assertTrue("${ch.id} voice", ch.groqVoice in orpheusVoices)
            assertTrue("${ch.id} rate (gentle: big playbackRate = slur / chipmunk)", ch.groqRate in 0.9f..1.08f)
            assertTrue(ch.groqTag.isEmpty() || Regex("^\\[[a-z ]+] $").matches(ch.groqTag))
        }
        assertEquals("daniel", VoiceCharacter.WARDEN.groqVoice)
        assertEquals(0.92f, VoiceCharacter.WARDEN.groqRate)
        assertEquals("[groan] ", VoiceCharacter.WARDEN.groqTag)
        assertEquals(VoiceFx.METAL, VoiceCharacter.ENTITY_303.groqFx)
        assertEquals(VoiceFx.DRAMA, VoiceCharacter.MAGIN_X.fx) // no more −1 octave cavern layer on MAGIN
    }

    @Test
    fun `player twin stays female in every engine`() {
        val t = VoiceCharacter.TWIN
        assertEquals("autumn", t.groqVoice)
        assertTrue(t.edgeVoice in setOf("en-US-AvaNeural", "en-US-AriaNeural", "en-US-JennyNeural", "en-US-EmmaNeural"))
        assertTrue("kokoro female pack", t.kokoroVoice.startsWith("af_") || t.kokoroVoice.startsWith("bf_"))
        assertTrue(t.pollyVoice in setOf("Joanna", "Salli", "Kendra", "Kimberly", "Ivy", "Amy", "Emma"))
    }

    @Test
    fun `emotion tag comes from the brain first, then mood, then the signature tag`() {
        assertEquals("[whisper] " to "come closer", GroqTts.performance(VoiceCharacter.WARDEN, "[whisper] come closer"))
        assertEquals("[laugh] ", GroqTts.performance(VoiceCharacter.WARDEN, "hahaha you fell").first)
        // Neutral lines rotate through the character's acted delivery pool (anti-repetition).
        assertTrue(GroqTts.performance(VoiceCharacter.WARDEN, "You dare enter.").first in com.example.ai.brains.Variety.deliveryPool(VoiceCharacter.WARDEN))
        assertTrue(GroqTts.performance(VoiceCharacter.TWIN, "Range mode ready.").first in com.example.ai.brains.Variety.deliveryPool(VoiceCharacter.TWIN))
        assertEquals("hello there", GroqTts.stripTags("[sigh] hello [dark chuckle] there"))
    }

    @Test
    fun `tags survive VoiceText clean so Orpheus can act them`() {
        val out = VoiceText.clean("[dark chuckle] **MAGIN** sees you 💀")
        assertTrue(out, out.startsWith("[dark chuckle]"))
        assertTrue(out.contains("Mayjin"))
    }

    @Test
    fun `long lines split under the 200 char Orpheus limit at sentence boundaries`() {
        val s = "This is the first sentence and it is fairly long, it keeps going for a while. " +
            "Here comes a second one that also rambles on about creepers and diamonds and caves! " +
            "And a third short one?"
        val parts = GroqTts.chunk(s, 120)
        assertTrue(parts.all { it.length <= 120 })
        assertEquals(2, parts.size)
        assertEquals(s.replace(" ", ""), parts.joinToString("").replace(" ", ""))
        assertTrue(parts.first().endsWith("."))
        assertEquals(listOf("short"), GroqTts.chunk("short", 190))
        VoiceCharacter.entries.forEach { ch ->
            val (tag, body) = GroqTts.performance(ch, VoiceText.clean(VoiceSamples.line(ch)))
            assertEquals("${ch.id} sample should be one request", 1, GroqTts.chunk(body, 198 - tag.length).size)
        }
    }

    @Test
    fun `streamed WAVs with unknown data size are parsed and stitched with a gap`() {
        val a = Wav.build(24000, 1, 16, ByteArray(4800) { 1 })
        val b = Wav.build(24000, 1, 16, ByteArray(2400) { 2 })
        // Orpheus streams 0xFFFFFFFF as the data size.
        for (i in 40..43) a[i] = 0xFF.toByte()
        val pa = Wav.parse(a)
        assertNotNull(pa)
        assertEquals(4800, pa!!.data.size)
        val joined = Wav.concat(listOf(a, b), gapMs = 90)!!
        val pj = Wav.parse(joined)!!
        assertEquals(24000, pj.rate)
        assertEquals(4800 + 2400 + 24000 * 90 / 1000 * 2, pj.data.size)
    }

    @Test
    fun `rate limit durations and budget rationing`() {
        assertEquals(2_592_000L, GroqTts.parseDuration("43m12s"))
        assertEquals(2_150L, GroqTts.parseDuration("2.15s"))
        assertEquals(3_723_000L, GroqTts.parseDuration("1h2m3s"))
        assertEquals(850L, GroqTts.parseDuration("850ms"))
        // Fresh install = full budget → everything may use Groq.
        assertTrue(GroqTts.allows(VoiceQueueManager.Priority.CHEER, 2))
        assertTrue(GroqTts.allows(VoiceQueueManager.Priority.CINEMATIC, 1))
        assertFalse(GroqTts.allows(VoiceQueueManager.Priority.BANTER, 80))
    }
}
