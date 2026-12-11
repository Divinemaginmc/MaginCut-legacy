package com.example

import com.example.auth.YouTubeSyncStep
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeSyncTest {
    @Test fun stepsFollowTheFlow() {
        assertEquals("fresh", YouTubeSyncStep.ACCOUNT, YouTubeSyncStep.of(false, false, false))
        assertEquals("app signed in", YouTubeSyncStep.ACCESS, YouTubeSyncStep.of(true, false, false))
        assertEquals("token", YouTubeSyncStep.PLAYER, YouTubeSyncStep.of(true, true, false))
        assertEquals("all", YouTubeSyncStep.DONE, YouTubeSyncStep.of(true, true, true))
        // Web OAuth can grant access without an app sign-in: don't send them back to step 1.
        assertEquals("oauth only", YouTubeSyncStep.PLAYER, YouTubeSyncStep.of(false, true, false))
    }

    @Test fun shortNameAndPlaylistUrl() {
        assertEquals("name", "Jevi", YouTubeSyncStep.shortName("jevi.apexer@gmail.com"))
        assertEquals("null", null, YouTubeSyncStep.shortName(null))
        assertEquals("url", "https://m.youtube.com/playlist?list=PL_ab-12", YouTubeSyncStep.playlistUrl("PL_ab-12"))
        assertEquals("junk", null, YouTubeSyncStep.playlistUrl("x&y=1"))
        assertEquals("empty", null, YouTubeSyncStep.playlistUrl(" "))
    }
}
