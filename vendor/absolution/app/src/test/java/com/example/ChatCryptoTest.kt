package com.example

import com.example.chat.ChatCrypto
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v-2:2 Chat privacy: ECDH DM keys agree, envelopes round-trip, forgery / tampering is rejected. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatCryptoTest {
    @Test
    fun dmRoundTripAndForgery() {
        val alice = ChatCrypto.newPair(); val bob = ChatCrypto.newPair(); val eve = ChatCrypto.newPair()
        val kA = ChatCrypto.dmKey(alice.private, bob.public, "alice", "bob")
        val kB = ChatCrypto.dmKey(bob.private, alice.public, "bob", "alice")
        assertTrue(kA.contentEquals(kB))
        val plain = """{"id":"m1","senderId":"alice","text":"hi bob"}"""
        val env = ChatCrypto.seal("dm", "alice", "bob", kA, alice.private, plain)
        assertFalse(env.contains("hi bob"))
        assertEquals(plain, ChatCrypto.openWith(JSONObject(env), kB, alice.public))
        // Eve signs with her own key while claiming to be Alice → dropped.
        val forged = ChatCrypto.seal("dm", "alice", "bob", kA, eve.private, plain)
        assertNull(ChatCrypto.openWith(JSONObject(forged), kB, alice.public))
        // Tampered ciphertext → dropped.
        val o = JSONObject(env); val c = o.getString("c"); o.put("c", (if (c[0] == 'A') "B" else "A") + c.substring(1))
        assertNull(ChatCrypto.openWith(o, kB, null))
        // Re-addressed (recipient changed) → AAD mismatch.
        val r = JSONObject(env).put("r", "carol")
        assertNull(ChatCrypto.openWith(r, kB, null))
    }

    @Test
    fun roomKeysAreStableAndDistinct() {
        assertTrue(ChatCrypto.roomKey("Lobby").contentEquals(ChatCrypto.roomKey("lobby")))
        assertFalse(ChatCrypto.roomKey("lobby").contentEquals(ChatCrypto.roomKey("memes")))
        assertEquals(32, ChatCrypto.hkdf(byteArrayOf(1), byteArrayOf(2), byteArrayOf(3)).size)
    }

    @Test
    fun plainPayloadsPassThrough() {
        val old = """{"id":"x","senderId":"bob","text":"old phone"}"""
        assertEquals(old, ChatCrypto.open("app_chat_v1/dm/alice_bob", old, "alice"))
    }
}
