package com.example

import com.example.engine.studio.ColorMath
import com.example.engine.studio.ElementStyle
import com.example.engine.studio.PressFx
import com.example.engine.studio.StudioCodec
import com.example.engine.studio.StudioMotion
import com.example.engine.studio.StudioPack
import com.example.engine.studio.ThemeTweak
import com.example.engine.transition.TColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Absolution v-2:1 — Director phase 5: theme colours, glow, flips, touch feedback, text size. */
class StudioPhase5Test {

    @Test fun newStyleFieldsRoundTrip() {
        val s = ElementStyle(flipX = true, flipY = true, glow = 0.65f, glowColor = TColor.ACCENT, press = PressFx.TILT, textScale = 1.75f)
        assertEquals(s, StudioCodec.decodeStyle(StudioCodec.encodeStyle(s)))
        assertTrue(s.movesOrLooks)
        assertFalse(s.isDefault)
        assertTrue(ElementStyle(flipX = true).movesOrLooks)
    }

    @Test fun themeRoundTripsAndDefaultIsNotWritten() {
        val t = ThemeTweak(primary = 0xFF39FF88.toInt(), accent = null, accent2 = 0xFF2A2BFF.toInt(), bg = 0xFF120310.toInt())
        val p = StudioPack(elements = mapOf("chat.bubble.out" to ElementStyle(glow = 0.4f, press = PressFx.SQUISH)), theme = t)
        val back = StudioCodec.decode(StudioCodec.encode(p))!!
        assertEquals(p.elements, back.elements)
        assertEquals(t.primary!! and 0xFFFFFF, back.theme.primary!! and 0xFFFFFF)
        assertNull(back.theme.accent)
        assertEquals(t.bg!! and 0xFFFFFF, back.theme.bg!! and 0xFFFFFF)
        assertFalse(StudioCodec.encode(StudioPack()).contains("theme="))
        assertTrue(ThemeTweak().isDefault)
    }

    @Test fun oldPacksStillDecode() {
        // A v-2:0 pack (no theme line, no new style keys) loads with defaults for everything new.
        val old = StudioCodec.encode(StudioPack(elements = mapOf("home.dock" to ElementStyle(dy = 12f, scale = 1.1f))))
            .lines().filterNot { it.startsWith("theme=") }.joinToString("\n")
        val p = StudioCodec.decode(old)!!
        val s = p.style("home.dock")
        assertEquals(12.0, s.dy.toDouble(), 0.001)
        assertFalse(s.flipX); assertEquals(0.0, s.glow.toDouble(), 0.0); assertEquals(PressFx.NONE, s.press); assertEquals(1.0, s.textScale.toDouble(), 0.0)
        assertTrue(p.theme.isDefault)
    }

    @Test fun garbageFieldsAreClamped() {
        val s = StudioCodec.decodeStyle(StudioCodec.encodeStyle(ElementStyle(glow = 0.5f, textScale = 2f))
            .replace("gl=0.5", "gl=9").replace("ts=2.0", "ts=40"))
        assertTrue(s.glow in 0f..1f)
        assertTrue(s.textScale in 0.5f..2.5f)
    }

    @Test fun colorMathHsvRoundTrip() {
        for (c in ColorMath.SWATCHES + ColorMath.BG_SWATCHES) {
            val hsv = ColorMath.toHsv(c)
            assertEquals(ColorMath.hex(c), ColorMath.hex(ColorMath.hsv(hsv[0], hsv[1], hsv[2])))
        }
        assertEquals("#FF1F8F", ColorMath.hex(0xFFFF1F8F.toInt()))
        assertEquals(0xFF2A2BFF.toInt() and 0xFFFFFF, ColorMath.parse("#2A2BFF")!! and 0xFFFFFF)
        assertNull(ColorMath.parse("nope"))
        assertTrue(ColorMath.luminance(0xFFFFFFFF.toInt()) > 0.9f)
        assertTrue(ColorMath.luminance(0xFF07070B.toInt()) < 0.05f)
    }

    @Test fun pressFeedbackIsNeutralAtRest() {
        for (fx in PressFx.entries) {
            val x = StudioMotion.press(fx, 0f)
            assertEquals(1.0, x.scale.toDouble(), 0.0001); assertEquals(1.0, x.alpha.toDouble(), 0.0001); assertEquals(0.0, x.ty.toDouble(), 0.0001); assertEquals(0.0, x.rotX.toDouble(), 0.0001)
        }
        assertTrue(StudioMotion.press(PressFx.SQUISH, 1f).scale < 1f)
        assertTrue(StudioMotion.press(PressFx.POP, 1f).scale > 1f)
        assertTrue(StudioMotion.press(PressFx.TILT, 1f).rotX > 0f)
        assertTrue(StudioMotion.press(PressFx.SINK, 1f).ty > 0f)
    }
}
