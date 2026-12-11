package com.example

import com.example.engine.studio.ElementStyle
import com.example.engine.studio.EnterFx
import com.example.engine.studio.History
import com.example.engine.studio.IdleFx
import com.example.engine.studio.MotionLab
import com.example.engine.studio.StudioCodec
import com.example.engine.studio.StudioMotion
import com.example.engine.studio.StudioPack
import com.example.engine.studio.WelcomeConfig
import com.example.engine.studio.WelcomeLength
import com.example.engine.studio.Xf
import com.example.engine.text.TextEffect
import com.example.engine.text.TextTiming
import com.example.engine.transition.CurvePreset
import com.example.engine.transition.TColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Absolution Director (Theme engine admin level) + Text engine timing. */
class DirectorStudioTest {

    private val busy = ElementStyle(
        dx = 12.5f, dy = -40f, scale = 1.3f, rotation = 15f, alpha = 0.8f, hidden = true, z = 3,
        tint = TColor.ACCENT, tintAmount = 0.5f, blur = 4f, enter = EnterFx.FLIP, enterDelayMs = 200, enterMs = 700,
        enterCurve = CurvePreset.OVERSHOOT, idle = IdleFx.SWAY, idleAmount = 0.7f, idlePeriodMs = 1800, textFx = TextEffect.GLITCH,
    )

    @Test fun packRoundTrips() {
        val p = StudioPack(
            elements = mapOf("nav.bar" to busy, "chat.input" to ElementStyle(dy = 8f)),
            motion = MotionLab(speed = 1.5f, idle = false, stageFps = 45, textFx = false),
            welcome = WelcomeConfig(TextEffect.KINETIC_POP, TextEffect.NEON, TextEffect.TYPEWRITER, WelcomeLength.LONG, editorIntro = false),
        )
        assertEquals(p, StudioCodec.decode(StudioCodec.encode(p)))
        assertEquals(StudioPack(), StudioCodec.decode(StudioCodec.encode(StudioPack())))
    }

    @Test fun rejectsForeignTextAndClampsValues() {
        assertNull(StudioCodec.decode("hello"))
        assertNull(StudioCodec.decode(null))
        val p = StudioCodec.decode(
            "absolution-studio-pack/1\nmotion=speed=99;fps=33\nel:Bad ID!!=sc=50;rot=270;a=-1;z=40;bl=nope\nel:empty=",
        )!!
        assertEquals(3f, p.motion.speed)
        assertEquals(0, p.motion.stageFps)
        val s = p.style("badid")
        assertEquals(4f, s.scale); assertEquals(-90f, s.rotation); assertEquals(0f, s.alpha); assertEquals(9, s.z); assertEquals(0f, s.blur)
        assertFalse("default styles aren't stored", p.elements.containsKey("empty"))
    }

    @Test fun resettingAnElementRemovesIt() {
        val p = StudioPack().with("nav.bar", busy)
        assertEquals(1, p.editedCount)
        assertEquals(0, p.with("nav.bar", ElementStyle()).editedCount)
    }

    @Test fun enterAndIdleEndAtIdentity() {
        for (fx in EnterFx.entries) assertEquals("$fx", Xf.ID, StudioMotion.enter(fx, 1f))
        for (fx in IdleFx.entries) assertEquals("$fx", Xf.ID, StudioMotion.idle(fx, 0.37f, 0f))
        assertTrue(StudioMotion.enter(EnterFx.POP, 0f).scale < 0.5f)
        assertEquals(0f, StudioMotion.enter(EnterFx.FADE, 0f).alpha)
    }

    @Test fun historyUndoRedo() {
        val h = History<Int>(limit = 3)
        var cur = 0
        for (n in 1..5) { h.record(cur); cur = n }
        assertEquals(4, h.undo(cur)); cur = 4
        assertEquals(3, h.undo(cur)); cur = 3
        assertEquals(4, h.redo(cur)); cur = 4
        h.undo(cur)?.let { cur = it }
        assertNull("limit 3 keeps only 3 undo steps", h.undo(cur).let { h.undo(cur) })
        h.record(cur); assertFalse("new edit clears redo", h.canRedo)
    }

    @Test fun motionSpeedMapsToDurationScale() {
        assertEquals(0.5, MotionLab(speed = 2f).durationScale.toDouble(), 1e-6)
        assertEquals(4.0, MotionLab(speed = 0.1f).durationScale.toDouble(), 1e-6)
    }

    @Test fun textTiming() {
        assertEquals(TextTiming.LETTER_MS + TextTiming.STAGGER_MS * 9, TextTiming.introMs(TextEffect.SPLIT_RISE, 10))
        assertEquals(0f, TextTiming.letter(0f, 3))
        assertEquals(1f, TextTiming.letter(TextTiming.introMs(TextEffect.SPLIT_RISE, 10), 9))
        assertEquals(1f, TextTiming.expoOut(1f)); assertTrue(TextTiming.expoOut(0.3f) > 0.85f)
        assertTrue("back-out overshoots", (1..99).any { TextTiming.backOut(it / 100f) > 1.05f })
        assertEquals(10, TextTiming.typed(99999f, 10))
        val target = "ABSOLUTION"
        assertEquals(target, TextTiming.scramble(target, TextTiming.introMs(TextEffect.SCRAMBLE, target.length)))
        val mid = TextTiming.scramble(target, 300f)
        assertEquals(target.length, mid.length)
        assertTrue(mid != target)
        assertEquals("deterministic", mid, TextTiming.scramble(target, 300f))
    }
}
