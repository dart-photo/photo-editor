package app.lumen.editor.engine

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabMathTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 255
    private fun g(p: Int) = (p shr 8) and 255
    private fun b(p: Int) = p and 255

    @Test fun knownValues() {
        val lab = FloatArray(3)
        LabMath.rgbToLab(argb(255, 255, 255), lab)
        assertEquals(100f, lab[0], 0.05f)
        assertEquals(0f, lab[1], 0.05f)
        assertEquals(0f, lab[2], 0.05f)
        // OpenCV float Lab of pure red.
        LabMath.rgbToLab(argb(255, 0, 0), lab)
        assertEquals(53.24f, lab[0], 0.3f)
        assertEquals(80.09f, lab[1], 0.5f)
        assertEquals(67.20f, lab[2], 0.5f)
        LabMath.rgbToLab(argb(0, 0, 0), lab)
        assertEquals(0f, lab[0], 0.05f)
    }

    @Test fun roundTrip() {
        val lab = FloatArray(3)
        for (c in listOf(argb(12, 200, 99), argb(255, 128, 0), argb(3, 3, 3), argb(240, 230, 250), argb(77, 1, 160))) {
            LabMath.rgbToLab(c, lab)
            val back = LabMath.labToRgb(lab[0], lab[1], lab[2])
            assertTrue("$c → $back", abs(r(c) - r(back)) <= 1 && abs(g(c) - g(back)) <= 1 && abs(b(c) - b(back)) <= 1)
        }
    }

    @Test fun greyTensorKeepsLightnessOnly() {
        val px = intArrayOf(argb(200, 30, 30), argb(30, 30, 200))
        val t = LabMath.greyTensor(px, 2, 1)
        assertEquals(6, t.size)
        val lab = FloatArray(3)
        for (i in 0..1) {
            assertEquals(t[i], t[2 + i], 1e-4f)
            assertEquals(t[i], t[4 + i], 1e-4f)
            LabMath.rgbToLab(px[i], lab)
            val l = lab[0]
            val v = (t[i] * 255f).toInt().coerceIn(0, 255)
            LabMath.rgbToLab(argb(v, v, v), lab)
            assertEquals(l, lab[0], 0.6f)
        }
    }

    @Test fun abEncodesAroundMidGrey() {
        val ab = floatArrayOf(10f, -200f, -5.4f, 300f) // a plane (2 px), b plane (2 px)
        val px = LabMath.encodeAb(ab, 2, 1)
        assertEquals(138, r(px[0]))
        assertEquals(123, g(px[0]))
        assertEquals(0, r(px[1]))
        assertEquals(255, g(px[1]))
        assertEquals(10f, LabMath.decodeA(px[0]), 1e-6f)
        assertEquals(-5f, LabMath.decodeB(px[0]), 1e-6f)
    }

    @Test fun strengthZeroIsIdentityAndOneTakesTheMapColour() {
        val px = IntArray(16) { argb(120, 120, 120) }
        val before = px.copyOf()
        val map = IntArray(4) { LabMath.encodeAb(floatArrayOf(40f, 30f), 1, 1)[0] }
        LabMath.colorize(px, 4, 4, map, 2, 2, 0f)
        for (i in px.indices) assertTrue(abs(r(px[i]) - r(before[i])) <= 1 && abs(b(px[i]) - b(before[i])) <= 1)
        LabMath.colorize(px, 4, 4, map, 2, 2, 1f)
        val lab = FloatArray(3)
        LabMath.rgbToLab(px[5], lab)
        assertEquals(40f, lab[1], 1.5f)
        assertEquals(30f, lab[2], 1.5f)
        val grey = FloatArray(3).also { LabMath.rgbToLab(argb(120, 120, 120), it) }
        assertEquals(grey[0], lab[0], 1f)
    }

    @Test fun colorizeIsResolutionIndependent() {
        // A smooth photo and map, coloured at two sizes: the same uv gets the same colour (preview vs export).
        fun photo(n: Int) = IntArray(n * n) { i ->
            val u = (i % n + 0.5f) / n
            val v = (i / n + 0.5f) / n
            val g = (40 + 180 * (0.5f * u + 0.5f * v)).toInt()
            argb(g, g, g)
        }
        val mw = 8
        val ab = FloatArray(2 * mw * mw)
        for (i in 0 until mw * mw) { ab[i] = -30f + 60f * (i % mw) / (mw - 1); ab[mw * mw + i] = 50f - 80f * (i / mw) / (mw - 1) }
        val map = LabMath.encodeAb(ab, mw, mw)
        val small = photo(40).also { LabMath.colorize(it, 40, 40, map, mw, mw, 1f) }
        val big = photo(80).also { LabMath.colorize(it, 80, 80, map, mw, mw, 1f) }
        var worst = 0
        for (y in 0 until 40) for (x in 0 until 40) {
            val s = small[y * 40 + x]
            val quad = listOf(big[2 * y * 80 + 2 * x], big[2 * y * 80 + 2 * x + 1], big[(2 * y + 1) * 80 + 2 * x], big[(2 * y + 1) * 80 + 2 * x + 1])
            for (ch in listOf(16, 8, 0)) {
                val avg = quad.sumOf { (it shr ch) and 255 } / 4
                worst = maxOf(worst, abs(((s shr ch) and 255) - avg))
            }
        }
        assertTrue("worst $worst", worst <= 3)
    }

    @Test fun alphaIsKept() {
        val px = intArrayOf((0x80 shl 24) or 0x404040)
        LabMath.colorize(px, 1, 1, LabMath.encodeAb(floatArrayOf(20f, 20f), 1, 1), 1, 1, 1f)
        assertEquals(0x80, (px[0] ushr 24))
    }

    @Test fun bandsMatchTheWholeImage() {
        // Export colours a big photo in row bands; the result must equal one pass.
        val w = 13
        val h = 21
        val src = IntArray(w * h) { i -> argb((i * 7) % 256, (i * 3) % 256, (i * 11) % 256) }
        val map = LabMath.encodeAb(FloatArray(2 * 9) { it * 7f - 50f }, 3, 3)
        val whole = src.copyOf().also { LabMath.colorize(it, w, h, map, 3, 3, 0.8f) }
        val banded = src.copyOf()
        for (y0 in 0 until h step 5) {
            val rows = minOf(5, h - y0)
            val band = banded.copyOfRange(y0 * w, (y0 + rows) * w)
            LabMath.colorize(band, w, rows, map, 3, 3, 0.8f, y0 = y0, fullH = h)
            band.copyInto(banded, y0 * w)
        }
        assertTrue(whole.contentEquals(banded))
    }
}
