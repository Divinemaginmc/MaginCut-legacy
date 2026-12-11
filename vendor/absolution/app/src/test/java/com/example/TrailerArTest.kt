package com.example

import com.example.ui.chat.ArBattle
import com.example.ui.chat.ChatImpact
import com.example.ui.cinema.Trailer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerArTest {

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

    @Test fun cropToFillKeepsAspectAndCentres() {
        // 4:3 landscape camera into a 9:16 portrait snap → crop the sides.
        val r = ArBattle.cropToFill(1600, 1200, 1080, 1920)
        val w = r[2] - r[0]; val h = r[3] - r[1]
        assertEquals(1200, h)
        assertEquals(1080.0 / 1920.0, w.toDouble() / h, 0.01)
        assertTrue(kotlin.math.abs((1600 - r[2]) - r[0]) <= 1) // centred (±1px for odd widths)
        // Tall source into a square → crop top/bottom.
        val t = ArBattle.cropToFill(1000, 3000, 500, 500)
        assertArrayEquals(intArrayOf(0, 1000, 1000, 2000), t)
        // Degenerate input never throws.
        assertArrayEquals(intArrayOf(0, 0, 0, 0), ArBattle.cropToFill(0, 0, 10, 10))
    }

    @Test fun auraIsOncePerBattleAndCaptionReadsRight() {
        assertEquals(ArBattle.auraKey(7L, 1), ArBattle.auraKey(7L, 1))
        assertNotEquals(ArBattle.auraKey(7L, 1), ArBattle.auraKey(7L, 2))
        assertNotEquals(ArBattle.auraKey(7L, 1), ArBattle.auraKey(8L, 1))
        val c = ArBattle.caption("Sonic Boom deleted that lamp", wasted = true, auraAwarded = true)
        assertTrue(c.startsWith("💀 WASTED"))
        assertTrue(c.contains("+50 Aura"))
        val d = ArBattle.caption("  ", wasted = false, auraAwarded = false)
        assertTrue(d.startsWith("📸 Snap & Roast"))
        assertFalse(d.contains("Aura"))
        assertTrue(ArBattle.caption("x".repeat(500), false, false).length < 200)
    }
}
