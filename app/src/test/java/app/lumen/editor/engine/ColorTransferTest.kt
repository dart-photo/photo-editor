package app.lumen.editor.engine

import app.lumen.editor.data.CubeLut
import app.lumen.editor.model.ColorMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorTransferTest {
    private fun pack(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun labRoundTrip() {
        for (c in listOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), floatArrayOf(0.8f, 0.3f, 0.1f), floatArrayOf(0.2f, 0.5f, 0.9f))) {
            val lab = ColorTransfer.rgbToLab(c[0], c[1], c[2])
            val back = ColorTransfer.labToRgb(lab[0], lab[1], lab[2])
            for (i in 0..2) assertEquals(c[i], back[i], 2e-3f)
        }
        val white = ColorTransfer.rgbToLab(1f, 1f, 1f)
        assertEquals(100f, white[0], 0.1f)
        assertEquals(0f, white[1], 0.1f)
    }

    @Test fun statsOfAFlatColour() {
        val px = IntArray(50 * 40) { pack(200, 100, 50) }
        val s = ColorTransfer.stats(px, 50, 40)
        val lab = ColorTransfer.rgbToLab(200 / 255f, 100 / 255f, 50 / 255f)
        for (i in 0..2) assertEquals(lab[i], s[i], 0.05f)
        for (i in 3..5) assertEquals(0f, s[i], 0.05f)
    }

    private val blueish = listOf(50f, -2f, -15f, 20f, 5f, 8f)
    private val warm = listOf(60f, 8f, 25f, 18f, 7f, 10f)

    @Test fun sameStatsOrZeroStrengthIsIdentity() {
        val c = floatArrayOf(0.3f, 0.6f, 0.2f)
        val same = ColorTransfer.apply(c.copyOf(), ColorMatch(blueish, blueish, 1f))
        val none = ColorTransfer.apply(c.copyOf(), ColorMatch(blueish, warm, 0f))
        for (i in 0..2) {
            assertEquals(c[i], same[i], 3e-3f)
            assertEquals(c[i], none[i], 1e-6f)
        }
    }

    @Test fun blueishPhotoMatchedToWarmReferenceGetsWarmer() {
        val c = floatArrayOf(0.35f, 0.45f, 0.6f)
        val before = ColorTransfer.rgbToLab(c[0], c[1], c[2])
        val out = ColorTransfer.apply(c.copyOf(), ColorMatch(blueish, warm, 1f))
        val after = ColorTransfer.rgbToLab(out[0], out[1], out[2])
        assertTrue("${before[2]} -> ${after[2]}", after[2] > before[2] + 10f)
        val half = ColorTransfer.apply(c.copyOf(), ColorMatch(blueish, warm, 0.5f))
        val mid = ColorTransfer.rgbToLab(half[0], half[1], half[2])
        assertTrue(mid[2] > before[2] && mid[2] < after[2])
    }

    @Test fun stdRatioIsClamped() {
        // Reference 10x more spread in L: clamped to 2x, so a pixel 10 above the mean lands 20 above the new mean.
        val src = listOf(50f, 0f, 0f, 2f, 2f, 2f)
        val ref = listOf(50f, 0f, 0f, 20f, 2f, 2f)
        val lab = ColorTransfer.labToRgb(60f, 0f, 0f)
        val out = ColorTransfer.apply(lab.copyOf(), ColorMatch(src, ref, 1f))
        assertEquals(70f, ColorTransfer.rgbToLab(out[0], out[1], out[2])[0], 0.5f)
    }

    @Test fun activeOnlyWithBothStatsAndStrength() {
        assertFalse(ColorTransfer.isActive(null))
        assertFalse(ColorTransfer.isActive(ColorMatch()))
        assertFalse(ColorTransfer.isActive(ColorMatch(blueish, warm, 0f)))
        assertFalse(ColorTransfer.isActive(ColorMatch(blueish, listOf(Float.NaN, 0f, 0f, 1f, 1f, 1f), 1f)))
        assertTrue(ColorTransfer.isActive(ColorMatch(blueish, warm, 0.4f)))
    }

    @Test fun cubeFileParsesAndMatchesTheTransfer() {
        val m = ColorMatch(blueish, warm, 0.8f)
        val lut = CubeLut.parse(ColorTransfer.toCube(m, "Match")).getOrThrow()
        assertEquals(Looks.N, lut.size)
        val c = floatArrayOf(0.25f, 0.5f, 0.75f)
        val want = ColorTransfer.apply(c.copyOf(), m)
        val got = lut.sample(c[0], c[1], c[2])
        for (i in 0..2) assertEquals(want[i], got[i], 0.02f)
    }

    @Test fun bakeHoldsTheTransferOnTheGrid() {
        val m = ColorMatch(blueish, warm, 1f)
        val buf = ColorTransfer.bake(m)
        val n = Looks.N
        val r = 10; val g = 20; val b = 30
        val want = ColorTransfer.apply(floatArrayOf(r / (n - 1f), g / (n - 1f), b / (n - 1f)), m)
        for (ch in 0..2) {
            val v = (buf.get(((g * n + b) * n + r) * 4 + ch).toInt() and 255) / 255f
            assertEquals(want[ch], v, 1f / 255f + 1e-4f)
        }
    }
}
