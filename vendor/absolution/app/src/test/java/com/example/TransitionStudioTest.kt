package com.example

import com.example.engine.transition.CurvePreset
import com.example.engine.transition.Downgrade
import com.example.engine.transition.EasingMode
import com.example.engine.transition.Easings
import com.example.engine.transition.Moment
import com.example.engine.transition.Presets
import com.example.engine.transition.TColor
import com.example.engine.transition.TDirection
import com.example.engine.transition.TOrigin
import com.example.engine.transition.TransitionCodec
import com.example.engine.transition.TransitionKind
import com.example.engine.transition.TransitionPreset
import com.example.engine.transition.TransitionRules
import com.example.engine.transition.TransitionSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Transition Studio model: prefs codec, presets, system/battery rules and the curve maths the preview uses. */
class TransitionStudioTest {

    @Test fun specRoundTrips() {
        val s = TransitionSpec(
            TransitionKind.SHURIKEN_WIPE, 777, EasingMode.SPRING, 0.1f, 1.3f, 0.7f, 0.9f,
            stiffness = 640f, bounce = 0.33f, direction = TDirection.FROM_TOP, origin = TOrigin.CORNER,
            intensity = 0.42f, color = TColor.WHITE, reverse = true,
        )
        assertEquals(s, TransitionCodec.decode(TransitionCodec.encode(s)))
    }

    @Test fun garbageFallsBackAndClamps() {
        val fb = Presets.DELUXE.spec(Moment.TAB)
        assertEquals(fb, TransitionCodec.decode(null, fb))
        assertEquals(fb, TransitionCodec.decode("total nonsense", fb))
        val s = TransitionCodec.decode("kind=NOPE;ms=99999;int=7;b=-3;bz=0:9:2:-9", fb)
        assertEquals(fb.kind, s.kind)
        assertEquals(TransitionSpec.MAX_MS, s.durationMs)
        assertEquals(1f, s.intensity)
        assertEquals(0f, s.bounce)
        assertEquals(1f, s.x2)
        assertEquals(1.6f, s.y1)
        assertEquals(-0.6f, s.y2)
    }

    @Test fun presetsCoverEveryMomentAndRoundTrip() {
        for (p in Presets.BUILT_IN) for (m in Moment.entries) assertTrue("${p.name} $m", p.specs.containsKey(m))
        val mine = TransitionPreset("My | weird;name=", Presets.CINEMATIC.specs)
        val back = TransitionCodec.decodePresets(TransitionCodec.encodePresets(listOf(mine, Presets.SNAPPY)))
        assertEquals(2, back.size)
        assertEquals("My   weird name", back[0].name)
        for (m in Moment.entries) assertEquals(Presets.CINEMATIC.spec(m), back[0].spec(m))
        assertEquals(Presets.SNAPPY.spec(Moment.BACK), back[1].spec(Moment.BACK))
        assertNull(TransitionCodec.decodePreset("   "))
    }

    @Test fun libraryHasSixteenEffectsPlusCut() {
        assertEquals(17, TransitionKind.entries.size)
        assertTrue(TransitionKind.entries.filter { it.experimental }.all { it.heavy })
    }

    @Test fun systemAndReducedMotionWin() {
        val s = Presets.CINEMATIC.spec(Moment.TAB)
        val (off, why) = TransitionRules.resolve(s, systemScale = 0f, reducedMotion = false, battery = false, experimental3d = true)
        assertEquals(TransitionKind.CUT, off.kind); assertEquals(Downgrade.SYSTEM_OFF, why)
        val (red, why2) = TransitionRules.resolve(s, 1f, reducedMotion = true, battery = false, experimental3d = true)
        assertEquals(TransitionKind.CROSS_DISSOLVE, red.kind); assertEquals(160, red.durationMs); assertEquals(Downgrade.REDUCED, why2)
        val (same, why3) = TransitionRules.resolve(s, 1f, false, false, false)
        assertEquals(s, same); assertEquals(Downgrade.NONE, why3)
    }

    @Test fun batteryAndExperimentalSwapHeavyEffects() {
        for (k in TransitionKind.entries.filter { it.heavy }) {
            val (r, why) = TransitionRules.resolve(TransitionSpec(k), 1f, false, battery = true, experimental3d = true)
            assertFalse("$k still heavy", r.kind.heavy)
            assertEquals(Downgrade.BATTERY, why)
        }
        val (cube, why) = TransitionRules.resolve(TransitionSpec(TransitionKind.CUBE), 1f, false, battery = false, experimental3d = false)
        assertEquals(TransitionKind.PUSH, cube.kind); assertEquals(Downgrade.EXPERIMENTAL_OFF, why)
        val (cubeOn, _) = TransitionRules.resolve(TransitionSpec(TransitionKind.CUBE), 1f, false, battery = false, experimental3d = true)
        assertEquals(TransitionKind.CUBE, cubeOn.kind)
    }

    @Test fun bezierHitsEndpointsAndMatchesKnownValues() {
        for (c in CurvePreset.entries) {
            assertEquals(0.0, Easings.cubicBezier(0f, c.x1, c.y1, c.x2, c.y2).toDouble(), 1e-6)
            assertEquals(1.0, Easings.cubicBezier(1f, c.x1, c.y1, c.x2, c.y2).toDouble(), 1e-6)
        }
        assertEquals(0.5, Easings.cubicBezier(0.5f, 0f, 0f, 1f, 1f).toDouble(), 1e-3)            // linear
        assertEquals(0.8024, Easings.cubicBezier(0.5f, 0.25f, 0.1f, 0.25f, 1f).toDouble(), 2e-3) // CSS "ease"
        val o = CurvePreset.OVERSHOOT
        assertTrue((0..100).any { Easings.cubicBezier(it / 100f, o.x1, o.y1, o.x2, o.y2) > 1.02f })
    }

    @Test fun springSettlesAndBounces() {
        val stiff = Easings.springSettleMs(1500f, 1f)
        val soft = Easings.springSettleMs(200f, 1f)
        assertTrue("stiffer settles sooner ($stiff < $soft)", stiff < soft)
        val s = TransitionSpec(easing = EasingMode.SPRING, stiffness = 400f, bounce = 0.5f)
        assertTrue(abs(1f - s.eased(1f)) < 0.002f)
        assertTrue("bouncy spring overshoots", (1..100).any { s.eased(it / 100f) > 1.05f })
        val crit = TransitionSpec(easing = EasingMode.SPRING, stiffness = 400f, bounce = 0f)
        assertTrue("no bounce never overshoots", (1..100).all { crit.eased(it / 100f) <= 1.0001f })
        assertEquals(0, TransitionSpec(TransitionKind.CUT).lengthMs)
    }
}
