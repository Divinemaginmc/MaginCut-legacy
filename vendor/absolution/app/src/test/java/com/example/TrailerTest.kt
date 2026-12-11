package com.example

import com.example.ui.chat.ChatImpact
import com.example.ui.cinema.Trailer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerTest {

    @Test fun trailerAutoPlaysOnlyOnFirstLaunch() {
        assertTrue(Trailer.shouldAutoPlay(watched = false, alreadyCheckedThisSession = false, currentlyShowing = false))
        assertFalse(Trailer.shouldAutoPlay(watched = true, alreadyCheckedThisSession = false, currentlyShowing = false))
        assertFalse(Trailer.shouldAutoPlay(watched = false, alreadyCheckedThisSession = true, currentlyShowing = false))
        assertFalse(Trailer.shouldAutoPlay(watched = false, alreadyCheckedThisSession = false, currentlyShowing = true))
    }

    @Test fun trailerUrlsAndKey() {
        assertEquals("abs_trailer_watched", Trailer.KEY_WATCHED)
        assertEquals("file:///android_asset/trailer/index.html", Trailer.url(Trailer.Mode.FIRST_LAUNCH))
        assertTrue(Trailer.url(Trailer.Mode.REPLAY).endsWith("?mode=replay"))
    }

    @Test fun filmHapticCuesParseSortAndSeek() {
        val cues = Trailer.parseHapticCues("# cues\n1500 boom\n\n  200 tap \nbad line\n900\n")
        assertEquals(listOf(200L to "tap", 900L to "hit", 1500L to "boom"), cues)
        assertEquals(0, Trailer.firstCueAtOrAfter(cues, 0))
        assertEquals(1, Trailer.firstCueAtOrAfter(cues, 201))
        assertEquals(1, Trailer.firstCueAtOrAfter(cues, 900))
        assertEquals(3, Trailer.firstCueAtOrAfter(cues, 99_000))
        assertEquals("absolution_film", Trailer.FILM_RES)
    }

    @Test fun bridgeHapticsMapToPalette() {
        assertEquals(ChatImpact.Haptic.BOOM, Trailer.hapticFor("boom"))
        assertEquals(ChatImpact.Haptic.SONIC, Trailer.hapticFor("SONIC"))
        assertEquals(ChatImpact.Haptic.PULSE, Trailer.hapticFor("pulse"))
        assertEquals(ChatImpact.Haptic.RUMBLE, Trailer.hapticFor("rumble"))
        assertEquals(ChatImpact.Haptic.TICK, Trailer.hapticFor("tick"))
        assertEquals(ChatImpact.Haptic.TAP, Trailer.hapticFor("tap"))
        assertEquals(ChatImpact.Haptic.HIT, Trailer.hapticFor("whatever"))
        assertArrayEquals(longArrayOf(0, 100, 40, 180), ChatImpact.Haptic.SONIC.timings)
    }
}
