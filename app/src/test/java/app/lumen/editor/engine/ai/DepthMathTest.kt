package app.lumen.editor.engine.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DepthMathTest {
    @Test fun inputSizeKeepsAspectOnMultiplesOf14() {
        assertEquals(518 to 392, DepthMath.inputSize(4000, 3000))
    }

    @Test fun inputSizeTallImage() {
        val (w, h) = DepthMath.inputSize(1000, 4000)
        assertEquals(518, h)
        assertEquals(0, w % 14)
        assertTrue(w >= 14)
    }

    @Test fun inputSizeTinyImage() {
        assertEquals(14 to 14, DepthMath.inputSize(1, 1))
        val (w, h) = DepthMath.inputSize(1, 4000)
        assertEquals(14, w)
        assertEquals(518, h)
    }

    @Test fun tensorIsNchwNormalised() {
        val t = DepthMath.toTensor(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()), 2, 1)
        assertEquals(6, t.size)
        assertEquals((1f - 0.485f) / 0.229f, t[0], 1e-5f)
        assertEquals((0f - 0.485f) / 0.229f, t[1], 1e-5f)
        assertEquals((1f - 0.456f) / 0.224f, t[2], 1e-5f)
        assertEquals((1f - 0.406f) / 0.225f, t[4], 1e-5f)
    }

    @Test fun normalizeSpansFullRange() {
        val out = FloatArray(100) { it.toFloat() }
        val n = DepthMath.normalize(out, 10, 10)
        assertEquals(0, n.first().toInt() and 255)
        assertEquals(255, n.last().toInt() and 255)
    }

    @Test fun normalizeFlatMapIsMidGrey() {
        val n = DepthMath.normalize(FloatArray(16) { 3f }, 4, 4)
        assertTrue(n.all { (it.toInt() and 255) == 128 })
    }

    @Test fun normalizeSurvivesNaN() {
        val n = DepthMath.normalize(FloatArray(16) { Float.NaN }, 4, 4)
        assertTrue(n.all { (it.toInt() and 255) == 128 })
        val mixed = FloatArray(16) { if (it == 3) Float.NaN else it.toFloat() }
        assertEquals(16, DepthMath.normalize(mixed, 4, 4).size)
    }

    @Test fun resizeKeepsCorners() {
        val src = byteArrayOf(0, 100, 200.toByte(), 255.toByte())
        val r = DepthMath.resize(src, 2, 2, 4, 4)
        assertEquals(16, r.size)
        assertEquals(0, r[0].toInt() and 255)
        assertEquals(100, r[3].toInt() and 255)
        assertEquals(200, r[12].toInt() and 255)
        assertEquals(255, r[15].toInt() and 255)
    }

    @Test fun resizeSameSizeIsIdentity() {
        val src = byteArrayOf(1, 2, 3, 4, 5, 6)
        assertArrayEquals(src, DepthMath.resize(src, 3, 2, 3, 2))
    }
}
