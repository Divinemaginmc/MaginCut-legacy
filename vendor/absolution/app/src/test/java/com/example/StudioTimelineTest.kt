package com.example

import com.example.engine.studio.ElementStyle
import com.example.engine.studio.EnterFx
import com.example.engine.studio.IdleFx
import com.example.engine.studio.Keyframe
import com.example.engine.studio.StudioCodec
import com.example.engine.studio.StudioTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v-2:1 CapCut-style Director: timeline maths, keyframes, clip move/trim, codec round-trip. */
class StudioTimelineTest {
    private val rise = ElementStyle(enter = EnterFx.RISE, enterDelayMs = 200, enterMs = 400)

    @Test fun enterProgressFollowsTheClip() {
        assertEquals(0.0, StudioTimeline.enterProgress(rise, 100f).toDouble(), 1e-6)
        assertEquals(0.5, StudioTimeline.enterProgress(rise, 400f).toDouble(), 1e-6)
        assertEquals(1.0, StudioTimeline.enterProgress(rise, 900f).toDouble(), 1e-6)
        assertEquals(1.0, StudioTimeline.enterProgress(ElementStyle(), 0f).toDouble(), 1e-6)
        assertEquals("clip end", 600, StudioTimeline.clipEnd(rise))
    }

    @Test fun keyframesInterpolateAndHold() {
        val keys = listOf(Keyframe(0, dx = 0f), Keyframe(1000, dx = 100f, scale = 2f))
        assertEquals(0.0, StudioTimeline.keyAt(keys, -50f).tx.toDouble(), 1e-6)
        assertEquals(50.0, StudioTimeline.keyAt(keys, 500f).tx.toDouble(), 1e-4) // smoothstep midpoint
        assertEquals(1.5, StudioTimeline.keyAt(keys, 500f).scale.toDouble(), 1e-4)
        assertEquals(100.0, StudioTimeline.keyAt(keys, 5000f).tx.toDouble(), 1e-6)
        assertEquals(1.0, StudioTimeline.keyAt(emptyList(), 300f).scale.toDouble(), 1e-6)
    }

    @Test fun moveAndTrimSnapAndClamp() {
        assertEquals(350, StudioTimeline.moveClip(rise, 362f).enterDelayMs)
        assertEquals(0, StudioTimeline.moveClip(rise, -90f).enterDelayMs)
        assertEquals(80, StudioTimeline.trimEnd(rise, 10f).enterMs)
        val ts = StudioTimeline.trimStart(rise, 400f) // end stays at 600
        assertEquals(400, ts.enterDelayMs); assertEquals(200, ts.enterMs)
        val tooFar = StudioTimeline.trimStart(rise, 590f)
        assertEquals(600, tooFar.enterDelayMs + tooFar.enterMs)
        assertTrue(tooFar.enterMs >= StudioTimeline.MIN_ENTER_MS)
    }

    @Test fun toggleAddsThenRemovesAKey() {
        val a = StudioTimeline.toggleKey(rise, 300)
        assertEquals(1, a.keys.size)
        val b = StudioTimeline.toggleKey(a, 320)
        assertEquals(0, b.keys.size)
    }

    @Test fun editAtUsesBaseWithoutKeysAndKeyframeWithKeys() {
        val base = StudioTimeline.editAt(ElementStyle(), 500, { it.copy(dx = 10f) }) { it.copy(dx = 99f) }
        assertEquals(10.0, base.dx.toDouble(), 1e-6); assertTrue(base.keys.isEmpty())
        val keyed = StudioTimeline.addKey(ElementStyle(), 0)
        val moved = StudioTimeline.editAt(keyed, 800, { it.copy(dx = 10f) }) { it.copy(dx = it.dx + 40f) }
        assertEquals(0.0, moved.dx.toDouble(), 1e-6)
        assertEquals(2, moved.keys.size)
        assertEquals(40.0, StudioTimeline.keyAt(moved.keys, 800f).tx.toDouble(), 1e-6)
        val again = StudioTimeline.editAt(moved, 800, { it }) { it.copy(dx = it.dx + 5f) }
        assertEquals(2, again.keys.size)
        assertEquals(45.0, StudioTimeline.keyAt(again.keys, 800f).tx.toDouble(), 1e-6)
    }

    @Test fun moveKeyKeepsOrder() {
        val s = ElementStyle(keys = listOf(Keyframe(0), Keyframe(500, dx = 5f), Keyframe(1000)))
        val m = StudioTimeline.moveKey(s, 1, 1210f)
        assertEquals(listOf(0, 1000, 1200), m.keys.map { it.t })
    }

    @Test fun codecRoundTripsKeysAndSound() {
        val s = ElementStyle(enter = EnterFx.POP, idle = IdleFx.FLOAT, sfx = "LEVEL_UP",
            keys = listOf(Keyframe(0, 1f, 2f, 1.2f, 15f, 0.5f), Keyframe(900, -4f, 8f)))
        val back = StudioCodec.decodeStyle(StudioCodec.encodeStyle(s))
        assertEquals("round trip", s, back)
        assertEquals("junk sfx dropped", null, StudioCodec.decodeStyle("sfx=;;").sfx)
    }

    @Test fun lengthAndTimecode() {
        assertEquals(2000, StudioTimeline.length(listOf(ElementStyle())))
        assertEquals(3400, StudioTimeline.length(listOf(rise), extraMs = 2600))
        assertEquals("00:01.25", StudioTimeline.timecode(1250))
        assertEquals("01:05.00", StudioTimeline.timecode(65000))
        assertEquals(1, StudioTimeline.keyNear(listOf(Keyframe(0), Keyframe(500)), 520f))
        assertEquals(-1, StudioTimeline.keyNear(listOf(Keyframe(0)), 520f))
    }
}
