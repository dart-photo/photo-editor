package app.lumen.editor.engine

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BodySkinMathTest {
    private fun argb(v: Int) = (0xFF shl 24) or (v.coerceIn(0, 255) shl 16) or (v.coerceIn(0, 255) shl 8) or v.coerceIn(0, 255)

    private fun square(w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): ByteArray {
        val m = ByteArray(w * h)
        for (y in y0 until y1) for (x in x0 until x1) m[y * w + x] = 255.toByte()
        return m
    }

    @Test fun weightStaysInsideTheMask() {
        val w = 60
        val m = square(w, w, 10, 10, 50, 50)
        val wt = BodySkinMath.weight(m, w, w, feather = 4)
        assertEquals(0f, wt[5 * w + 30], 0f)
        assertEquals(0f, wt[30 * w + 9], 0f)
        assertEquals(1f, wt[30 * w + 30], 1e-5f)
        assertTrue(wt[30 * w + 10] < 0.2f)
        for (y in 0 until w) for (x in 0 until w) if (m[y * w + x].toInt() == 0) assertEquals(0f, wt[y * w + x], 0f)
    }

    @Test fun smoothReducesNoiseOnSkinOnlyAndKeepsEdges() {
        val w = 64
        val rnd = Random(3)
        val px = IntArray(w * w) { argb(150 + rnd.nextInt(-12, 13)) }
        // A strong dark line across the skin: an edge, not a blemish.
        for (x in 0 until w) px[32 * w + x] = argb(40)
        val before = px.copyOf()
        val m = square(w, w, 0, 0, 40, w)
        val wt = BodySkinMath.weight(m, w, w, feather = 3)
        val n = BodySkinMath.smooth(px, w, w, wt, amount = 1f, radius = 3)
        assertTrue(n > 0)
        fun variance(a: IntArray, x0: Int, x1: Int): Double {
            val v = ArrayList<Int>()
            for (y in 5 until 25) for (x in x0 until x1) v += a[y * w + x] and 255
            val mean = v.average()
            return v.sumOf { (it - mean) * (it - mean) } / v.size
        }
        assertTrue(variance(px, 10, 30) < 0.5 * variance(before, 10, 30))
        // Outside the mask nothing changes.
        for (y in 0 until w) for (x in 44 until w) assertEquals(before[y * w + x], px[y * w + x])
        // The line stays dark.
        assertTrue((px[32 * w + 20] and 255) < 70)
    }
}
