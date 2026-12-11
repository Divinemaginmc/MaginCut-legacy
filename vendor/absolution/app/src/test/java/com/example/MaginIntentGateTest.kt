package com.example

import com.example.ai.magin.MaginAction
import com.example.ai.magin.MaginIntentGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** MAGIN-X used to yank users out of Messages with unasked [ACTION:OPEN_TAB] tags. */
class MaginIntentGateTest {
    private fun ok(a: MaginAction, t: String) = MaginIntentGate.allowed(a, t)

    @Test fun unaskedNavigationIsDropped() {
        assertFalse(ok(MaginAction.OpenTab(MaginAction.Tab.PLUS), "how was your day bro"))
        assertFalse(ok(MaginAction.OpenTab(MaginAction.Tab.MEMORY), "i love you magin"))
        assertFalse(ok(MaginAction.SignOut, "lol you're so dumb"))
        assertFalse(ok(MaginAction.ClearChat, "that was funny"))
    }

    @Test fun askedNavigationRuns() {
        assertTrue(ok(MaginAction.OpenTab(MaginAction.Tab.WATCH), "open youtube"))
        assertTrue(ok(MaginAction.OpenTab(MaginAction.Tab.MEMORY), "take me to my memories"))
        assertTrue(ok(MaginAction.SignOut, "log me out"))
        assertTrue(ok(MaginAction.Remember("likes pizza"), "anything"))
    }
}
