package com.example

import com.example.data.backdropForTheme
import com.example.data.themeForBackdrop
import com.example.model.AppThemeMode
import com.example.model.BackdropMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Wallpaper presets must show what they say (CapCut Sky used to be swapped for the Deluxe glow). */
class BackdropPairingTest {

    @Test
    fun `capcut sky is the white absolution look`() {
        assertEquals(AppThemeMode.CLEAN_LIGHT, themeForBackdrop(BackdropMode.CAPCUT_SKY, AppThemeMode.DELUXE))
        assertEquals(AppThemeMode.CLEAN_LIGHT, themeForBackdrop(BackdropMode.CAPCUT_SKY, AppThemeMode.AMOLED_BLACK))
        assertNull(themeForBackdrop(BackdropMode.CAPCUT_SKY, AppThemeMode.CLEAN_LIGHT))
    }

    @Test
    fun `deluxe glow brings back the deluxe theme`() {
        assertEquals(AppThemeMode.DELUXE, themeForBackdrop(BackdropMode.DELUXE_GLOW, AppThemeMode.CLEAN_LIGHT))
        assertNull(themeForBackdrop(BackdropMode.DELUXE_GLOW, AppThemeMode.DELUXE))
    }

    @Test
    fun `other wallpapers keep the theme`() {
        for (b in listOf(BackdropMode.CLEAN_SURFACE, BackdropMode.ICHIGO_ARTWORK, BackdropMode.CUSTOM_PHOTO)) {
            for (t in AppThemeMode.entries) assertNull(themeForBackdrop(b, t))
        }
    }

    @Test
    fun `theme changes fix a wallpaper that no longer fits`() {
        assertEquals(BackdropMode.DELUXE_GLOW, backdropForTheme(AppThemeMode.DELUXE, BackdropMode.CAPCUT_SKY))
        assertEquals(BackdropMode.CAPCUT_SKY, backdropForTheme(AppThemeMode.CLEAN_LIGHT, BackdropMode.DELUXE_GLOW))
        assertEquals(BackdropMode.CLEAN_SURFACE, backdropForTheme(AppThemeMode.AMOLED_BLACK, BackdropMode.DELUXE_GLOW))
        assertEquals(BackdropMode.CUSTOM_PHOTO, backdropForTheme(AppThemeMode.DELUXE, BackdropMode.CUSTOM_PHOTO))
        assertEquals(BackdropMode.CLEAN_SURFACE, backdropForTheme(AppThemeMode.DELUXE, BackdropMode.CLEAN_SURFACE))
    }

    @Test
    fun `picking then switching round-trips cleanly`() {
        // Deluxe user taps CapCut Sky -> Clean Light + sky; taps the home toggle back to Deluxe -> glow.
        val theme = themeForBackdrop(BackdropMode.CAPCUT_SKY, AppThemeMode.DELUXE)!!
        assertEquals(BackdropMode.CAPCUT_SKY, backdropForTheme(theme, BackdropMode.CAPCUT_SKY))
        assertEquals(BackdropMode.DELUXE_GLOW, backdropForTheme(AppThemeMode.DELUXE, BackdropMode.CAPCUT_SKY))
    }
}
