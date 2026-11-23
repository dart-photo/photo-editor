package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicPcmTest {
    @Test fun downmixAveragesChannels() {
        val stereo = shortArrayOf(1000, 3000, -2000, 0, 32767, 32767)
        assertArrayEquals(floatArrayOf(2000f / 32768f, -1000f / 32768f, 32767f / 32768f), MusicPcm.toMono(stereo, 6, 2), 1e-6f)
        assertArrayEquals(floatArrayOf(0.5f), MusicPcm.toMono(shortArrayOf(16384), 1, 1), 1e-6f)
    }

    @Test fun fadeOutIsFullThenRampsToSilence() {
        // 10 frames, the last 4 fade: gains 1,1,1,1,1,1, then 4/4.. falling to 1/4 at the last frame.
        val total = 10L
        val fade = 4L
        assertEquals(1f, MusicPcm.fadeGain(0, total, fade), 1e-6f)
        assertEquals(1f, MusicPcm.fadeGain(5, total, fade), 1e-6f)
        assertEquals(1f, MusicPcm.fadeGain(6, total, fade), 1e-6f)
        assertEquals(0.25f, MusicPcm.fadeGain(9, total, fade), 1e-6f)
        assertEquals(0f, MusicPcm.fadeGain(10, total, fade), 1e-6f)
        // A fade longer than the clip fades over the whole clip.
        assertEquals(0.5f, MusicPcm.fadeGain(1, 2, 8), 1e-6f)
    }
}
