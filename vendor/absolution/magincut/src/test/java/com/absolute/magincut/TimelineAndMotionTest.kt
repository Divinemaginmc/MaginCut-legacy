package com.absolute.magincut

import com.absolute.magincut.data.ClipEntity
import com.absolute.magincut.motion.MotionPreset
import com.absolute.magincut.motion.motionFrame
import com.absolute.magincut.timeline.AspectRatioPreset
import com.absolute.magincut.timeline.SourceRange
import com.absolute.magincut.timeline.StudioTemplates
import com.absolute.magincut.timeline.buildTimelineSpans
import com.absolute.magincut.timeline.effectiveDurationUs
import com.absolute.magincut.timeline.hitAtTimelineUs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineAndMotionTest {

    @Test
    fun sourceRangeSplitAndTrimMaintainBounds() {
        val range = SourceRange(1_000_000L, 7_000_000L)
        assertEquals(6_000_000L, range.durationUs)

        val (left, right) = range.splitAt(2_500_000L)
        assertEquals(SourceRange(1_000_000L, 3_500_000L), left)
        assertEquals(SourceRange(3_500_000L, 7_000_000L), right)

        val trimmed = right.trimStart(4_000_000L).trimEnd(6_000_000L)
        assertEquals(2_000_000L, trimmed.durationUs)
    }

    @Test
    fun timelineSpansRespectClipSpeedAndMapPlayhead() {
        val clip1 = ClipEntity(
            id = "c1", projectId = "p1", uri = "file:///a.mp4", name = "A",
            sourceDurationUs = 4_000_000L, inUs = 0L, outUs = 4_000_000L, position = 0, speed = 2.0f
        )
        val clip2 = ClipEntity(
            id = "c2", projectId = "p1", uri = "file:///b.mp4", name = "B",
            sourceDurationUs = 3_000_000L, inUs = 1_000_000L, outUs = 3_000_000L, position = 1, speed = 0.5f
        )

        assertEquals(2_000_000L, clip1.effectiveDurationUs())
        assertEquals(4_000_000L, clip2.effectiveDurationUs())

        val spans = buildTimelineSpans(listOf(clip1, clip2))
        assertEquals(0L, spans[0].startUs)
        assertEquals(2_000_000L, spans[0].endUs)
        assertEquals(2_000_000L, spans[1].startUs)
        assertEquals(6_000_000L, spans[1].endUs)

        val hitInSecond = hitAtTimelineUs(spans, 3_000_000L)
        assertNotNull(hitInSecond)
        assertEquals("c2", hitInSecond!!.clip.id)
        assertEquals(1_000_000L, hitInSecond.timelineOffsetInClipUs)
        // 1s on timeline at 0.5x speed corresponds to 0.5s inside source range
        assertEquals(500_000L, hitInSecond.sourceOffsetUs)
    }

    @Test
    fun aspectRatioTargetDimensionsAreEvenForHardwareEncoders() {
        AspectRatioPreset.entries.forEach { preset ->
            val dims = preset.targetSize(1080)
            if (preset == AspectRatioPreset.ORIGINAL) {
                assertEquals(null, dims)
            } else {
                assertNotNull(dims)
                assertEquals(0, dims!!.first % 2)
                assertEquals(0, dims.second % 2)
                assertTrue(dims.first >= 720 && dims.second >= 720)
            }
        }
    }

    @Test
    fun motionPresetsRespectHalfOpenWindowAndRevealCurve() {
        val outsideBefore = motionFrame(MotionPreset.POP, 1_000_000L, 4_000_000L, 999_999L)
        val outsideEnd = motionFrame(MotionPreset.POP, 1_000_000L, 4_000_000L, 4_000_000L)
        assertFalse(outsideBefore.visible)
        assertFalse(outsideEnd.visible)

        val midType = motionFrame(MotionPreset.TYPEWRITER, 0L, 2_000_000L, 275_000L)
        assertTrue(midType.visible)
        assertEquals(0.5f, midType.revealedFraction, 0.02f)

        val bounce = motionFrame(MotionPreset.BOUNCE, 0L, 2_000_000L, 250_000L)
        assertTrue(bounce.visible)
        assertTrue(bounce.scale > 1.0f)
    }

    @Test
    fun studioTemplatesAllHaveValidDefaults() {
        assertTrue(StudioTemplates.all.size >= 5)
        StudioTemplates.all.forEach { tpl ->
            assertTrue(tpl.title.isNotBlank())
            assertTrue(tpl.introTitle.isNotBlank())
            assertTrue(tpl.defaultSpeed in 0.25f..4.0f)
        }
    }
}
