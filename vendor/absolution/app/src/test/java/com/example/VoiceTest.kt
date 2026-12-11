package com.example

import com.example.voice.EdgeTtsDrm
import com.example.voice.VoiceText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTest {

    @Test
    fun `Sec-MS-GEC token matches the edge-tts reference vectors`() {
        assertEquals(
            "4B0D0DCCC7F35A12-7CF1CEE4534773072A530083E501181682833222D1A9AF9224FA5108619CB75E",
            EdgeTtsDrm.token(1764600000.0)
        )
        assertEquals(
            "2D62557F1142BC5D-FD9C30C68FF194A5EE6B45FEFC5E2BA1D1239F88A90569AB55CFFFAA7799F40E",
            EdgeTtsDrm.token(2000000000.0)
        )
        assertEquals(
            "0919602B5750900A-EC9DD394F23CB5635CF62A0E8E24136DCD32B26D10C543B10082E482D7516397",
            EdgeTtsDrm.token(1700000123.0)
        )
    }

    @Test
    fun `voice text strips emoji markdown and actions and says MAGIN as May-jin`() {
        val out = VoiceText.clean("**MAGIN** fr 💀🔥 [ACTION: dance] idk")
        assertFalse(out.contains("💀"))
        assertFalse(out.contains("*"))
        assertFalse(out.contains("ACTION"))
        assertTrue(out.contains("for real"))
        assertTrue(out.contains("I don't know"))
        assertFalse(out.contains("MAGIN"))
    }
}
