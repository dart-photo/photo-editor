package app.lumen.editor.engine

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorWheelTest {
    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    @Test fun midWeightShape() {
        assertEquals(0f, ColorWheel.midWeight(0f), 1e-6f)
        assertEquals(0f, ColorWheel.midWeight(1f), 1e-6f)
        assertEquals(1f, ColorWheel.midWeight(0.5f), 1e-6f)
        for (i in 0..10) {
            val l = i / 20f
            assertEquals(ColorWheel.midWeight(l), ColorWheel.midWeight(1f - l), 1e-5f)
        }
    }

    @Test fun applyMidKeepsLuma() {
        val rnd = Random(7)
        repeat(20) {
            // Channels kept away from 0/1 so clamping cannot alter the luma.
            val r = 0.25f + rnd.nextFloat() * 0.5f
            val g = 0.25f + rnd.nextFloat() * 0.5f
            val b = 0.25f + rnd.nextFloat() * 0.5f
            val out = ColorWheel.applyMid(r, g, b, rnd.nextFloat(), 0.5f)
            assertEquals(luma(floatArrayOf(r, g, b)), luma(out), 1e-3f)
        }
    }

    @Test fun blackWhiteAndZeroAmountUnchanged() {
        val black = ColorWheel.applyMid(0f, 0f, 0f, 0.3f, 1f)
        val white = ColorWheel.applyMid(1f, 1f, 1f, 0.3f, 1f)
        assertTrue(black.all { it == 0f })
        assertTrue(white.all { abs(it - 1f) < 1e-6f })
        val same = ColorWheel.applyMid(0.4f, 0.5f, 0.6f, 0.3f, 0f)
        assertEquals(0.4f, same[0], 1e-6f)
        assertEquals(0.5f, same[1], 1e-6f)
        assertEquals(0.6f, same[2], 1e-6f)
    }

    @Test fun applyMidActuallyTints() {
        val out = ColorWheel.applyMid(0.5f, 0.5f, 0.5f, 0f, 1f) // red hue
        assertTrue(out[0] > out[1])
    }

    @Test fun wheelRoundTrip() {
        for (h in listOf(0.05f, 0.3f, 0.6f, 0.95f)) for (a in listOf(0.2f, 0.7f, 1f)) {
            val (x, y) = ColorWheel.toWheel(h, a)
            val (h2, a2) = ColorWheel.fromWheel(x, y)
            assertEquals(h, h2, 1e-4f)
            assertEquals(a, a2, 1e-4f)
        }
    }

    @Test fun outsideRingClampsAmount() {
        val (_, a) = ColorWheel.fromWheel(3f * cos(1.0).toFloat(), 3f * sin(1.0).toFloat())
        assertEquals(1f, a, 1e-6f)
        val (h, a0) = ColorWheel.fromWheel(0f, 0f)
        assertEquals(0f, a0, 1e-6f)
        assertTrue(h in 0f..1f)
    }
}
