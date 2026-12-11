package com.example

import com.example.ui.chat.ChatFxPrefs
import com.example.ui.chat.MobContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MobContextTest {
    @Test fun ordinaryMessagesGetNoReaction() {
        // The Skeleton must NOT react (no arrow) to normal messages.
        listOf("hey whats up", "see you at 5", "ok", "I'll send it tomorrow", "nice", "where are you?").forEach {
            assertNull(it, MobContext.classify(it, outgoing = true))
            assertNull(it, MobContext.classify(it, outgoing = false))
        }
    }

    @Test fun typosOnlyOnMyMessages() {
        assertEquals("typo", MobContext.classify("i will definately come", outgoing = true))
        assertEquals("typo", MobContext.classify("teh game was fun", outgoing = true))
        assertEquals("typo", MobContext.classify("I went to the the shop", outgoing = true))
        assertNull(MobContext.classify("teh game was fun", outgoing = false))
        assertNull(MobContext.classify("no no no", outgoing = true))
    }

    @Test fun weakRoasts() {
        assertEquals("weak", MobContext.classify("ok and?", outgoing = true))
        assertEquals("weak", MobContext.classify("skill issue", outgoing = true))
        assertEquals("weak", MobContext.classify("ratio", outgoing = true))
    }

    @Test fun moods() {
        assertEquals("sad", MobContext.classify("I'm sad today 😢", outgoing = false))
        assertEquals("laugh", MobContext.classify("LMAO that's wild", outgoing = false))
        assertEquals("hype", MobContext.classify("LETS GO 🔥🔥", outgoing = true))
        assertEquals("argument", MobContext.classify("shut up you started it", outgoing = false))
        assertEquals("bluff", MobContext.classify("that's cap", outgoing = false))
        assertEquals("vault", MobContext.classify("shared to my Vault 🔐", outgoing = true))
        assertEquals("meme", MobContext.classify("https://i.imgur.com/x.gif", outgoing = false, isImage = true))
    }

    @Test fun suspiciousLinks() {
        assertEquals("link", MobContext.classify("claim here https://bit.ly/3abc", outgoing = false))
        assertEquals("link", MobContext.classify("free nitro https://discord-gift.example", outgoing = false))
        assertEquals("link", MobContext.classify("install https://x.example/app.apk", outgoing = false))
        assertNull(MobContext.classify("https://github.com/jevibeapexer/Manux", outgoing = false))
    }

    @Test fun chaosLabels() {
        assertEquals("Chill", ChatFxPrefs.chaosLabel(0))
        assertEquals("Alive", ChatFxPrefs.chaosLabel(1))
        assertEquals("Full GTA Madness", ChatFxPrefs.chaosLabel(2))
        assertEquals("Full GTA Madness", ChatFxPrefs.chaosLabel(9))
    }
}
