package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalToneTest {
    @Test fun zeroAmountIsIdentity() {
        for (b in listOf(0f, 0.05f, 0.3f, 1f)) assertEquals(1f, LocalTone.gain(b, 0f), 1e-6f)
    }

    @Test fun whiteIsLeftAlone() {
        for (a in listOf(0.2f, 0.6f, 1f)) assertEquals(1f, LocalTone.gain(1f, a), 1e-5f)
    }

    @Test fun neverDarkensDecreasesWithBaseAndIsCapped() {
        for (a in listOf(0.3f, 1f)) {
            var last = Float.MAX_VALUE
            for (i in 0..20) {
                val g = LocalTone.gain(i / 20f, a)
                assertTrue("a=$a b=${i / 20f} g=$g", g >= 1f && g <= last + 1e-6f && g <= 1f + 3f * a + 1e-6f)
                last = g
            }
        }
        // Dark areas get a real lift at full strength.
        assertTrue(LocalTone.gain(0.1f, 1f) > 2f)
    }

    @Test fun bilateralBaseIgnoresTheOtherSideOfAnEdge() {
        // Dark centre with three bright taps (an edge) and six dark ones.
        val taps = floatArrayOf(0.1f, 0.12f, 0.9f, 0.1f, 0.11f, 0.9f, 0.09f, 0.1f, 0.9f)
        val base = LocalTone.bilateral(0.1f, taps)
        assertTrue("$base", base < 0.15f)
        // Plain mean would be ~0.37.
        val flat = LocalTone.bilateral(0.5f, FloatArray(9) { 0.5f })
        assertEquals(0.5f, flat, 1e-6f)
    }
}
