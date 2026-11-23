package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicTrimTest {
    @Test fun windowIsTheVideoLengthAtTheStartOfTheSong() {
        assertEquals(MusicTrim.Window(0f, 15f), MusicTrim.default(300f, 15f))
        // A song shorter than the video is used whole.
        assertEquals(MusicTrim.Window(0f, 10f), MusicTrim.default(10f, 30f))
    }

    @Test fun draggingMovesTheWindowInsideTheSong() {
        val w = MusicTrim.Window(10f, 30f)
        assertEquals(MusicTrim.Window(25f, 30f), MusicTrim.drag(w, 15f, 200f))
        assertEquals(MusicTrim.Window(0f, 30f), MusicTrim.drag(w, -50f, 200f))
        assertEquals(MusicTrim.Window(170f, 30f), MusicTrim.drag(w, 500f, 200f))
    }

    @Test fun aNewLengthKeepsTheStartWhenItFits() {
        assertEquals(MusicTrim.Window(40f, 60f), MusicTrim.resize(MusicTrim.Window(40f, 15f), 60f, 200f))
        assertEquals(MusicTrim.Window(140f, 60f), MusicTrim.resize(MusicTrim.Window(180f, 15f), 60f, 200f))
    }

    @Test fun beatsInsideTheWindowStartAtZero() {
        val beats = floatArrayOf(0.5f, 1f, 10.2f, 10.7f, 25f, 40.1f)
        assertArrayEquals(floatArrayOf(0.2f, 0.7f, 15f), MusicTrim.clip(beats, MusicTrim.Window(10f, 20f)), 1e-5f)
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
        assertEquals(1f, MusicPcm.fadeInGain(0, 0), 1e-6f)
    }
}
