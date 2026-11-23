package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicTrimTest {
    @Test fun defaultIsTheStartUpToTwoMinutes() {
        assertEquals(MusicTrim.Window(0f, 120f), MusicTrim.default(300f))
        assertEquals(MusicTrim.Window(0f, 45f), MusicTrim.default(45f))
    }

    @Test fun windowStaysInsideTheSongAndWithinTheLengthLimits() {
        // Too long: cut to 2 minutes; past the end: moved back.
        assertEquals(MusicTrim.Window(50f, 120f), MusicTrim.clamp(50f, 200f, 300f))
        assertEquals(MusicTrim.Window(180f, 120f), MusicTrim.clamp(250f, 120f, 300f))
        // Too short: at least 5 s; negative start: 0.
        assertEquals(MusicTrim.Window(0f, 5f), MusicTrim.clamp(-3f, 1f, 300f))
        // A song shorter than 5 s is used whole.
        assertEquals(MusicTrim.Window(0f, 3f), MusicTrim.clamp(1f, 1f, 3f))
    }

    @Test fun rangeFromTheTwoHandlesKeepsTheMovedHandle() {
        // Dragging the end past 2 minutes from the start pulls the start along.
        assertEquals(MusicTrim.Window(30f, 120f), MusicTrim.fromRange(10f, 150f, 300f, movedEnd = true))
        // Dragging the start too close to the end pushes the end.
        assertEquals(MusicTrim.Window(98f, 5f), MusicTrim.fromRange(98f, 100f, 300f, movedEnd = false))
    }

    @Test fun barsAreGroupPeaksScaledToTheLoudest() {
        val peaks = floatArrayOf(0.1f, 0.2f, 0.4f, 0.1f, 0.8f, 0.2f)
        assertArrayEquals(floatArrayOf(0.25f, 0.5f, 1f), MusicTrim.bars(peaks, 3), 1e-6f)
        assertArrayEquals(FloatArray(4), MusicTrim.bars(FloatArray(0), 4), 1e-6f)
    }

    @Test fun timeLabel() {
        assertEquals("1:05", MusicTrim.label(65.4f))
        assertEquals("0:00", MusicTrim.label(0f))
    }

    @Test fun fadeInRampsUpOverTheFirstFrames() {
        assertEquals(0.25f, MusicPcm.fadeInGain(0, 4), 1e-6f)
        assertEquals(1f, MusicPcm.fadeInGain(3, 4), 1e-6f)
        assertEquals(1f, MusicPcm.fadeInGain(10, 4), 1e-6f)
        assertEquals(1f, MusicPcm.fadeInGain(0, 0), 1e-6f)
    }
}
