package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HairLookTest {
    private fun lum(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
    private val platinum = floatArrayOf(0.92f, 0.9f, 0.85f)
    private val brown = floatArrayOf(0.2f, 0.12f, 0.08f)
    private fun grey(v: Float) = floatArrayOf(v, v, v)

    @Test fun `amount 0 and gloss 0 leave the colour unchanged`() {
        val c = floatArrayOf(0.3f, 0.2f, 0.1f)
        assertArrayEquals(c, HairLook.recolour(c, platinum, 0.3f, 0f), 0f)
        assertArrayEquals(c, HairLook.gloss(c, floatArrayOf(0.5f, 0.5f, 0.5f), 0f), 0f)
    }

    @Test fun `dark hair dyed platinum gets clearly lighter and keeps strand order`() {
        val dark = HairLook.recolour(grey(0.08f), platinum, 0.1f, 1f)
        val darker = HairLook.recolour(grey(0.05f), platinum, 0.1f, 1f)
        val lighter = HairLook.recolour(grey(0.14f), platinum, 0.1f, 1f)
        assertTrue("lum ${lum(dark)}", lum(dark) > 0.2f)
        assertTrue(lum(darker) < lum(dark))
        assertTrue(lum(dark) < lum(lighter))
    }

    @Test fun `blonde hair dyed dark brown gets darker`() {
        val out = HairLook.recolour(grey(0.6f), brown, 0.6f, 1f)
        assertTrue("lum ${lum(out)}", lum(out) < 0.35f)
        val strandHi = HairLook.recolour(grey(0.7f), brown, 0.6f, 1f)
        assertTrue(lum(strandHi) > lum(out))
    }

    @Test fun `result stays in range`() {
        val out = HairLook.recolour(grey(1f), floatArrayOf(1f, 0f, 0f), 0.1f, 1f)
        assertTrue(out.all { it in -1e-4f..1.0001f })
    }

    @Test fun `gradient endpoints`() {
        val a = floatArrayOf(0.1f, 0.1f, 0.1f)
        val b = floatArrayOf(1f, 0.4f, 0.7f)
        assertArrayEquals(a, HairLook.target(1, a, b, 0f), 1e-6f)
        assertArrayEquals(b, HairLook.target(1, a, b, 1f), 1e-6f)
        assertArrayEquals(a, HairLook.target(0, a, b, 1f), 1e-6f)
    }

    private fun hue(c: FloatArray): Float {
        val mx = maxOf(c[0], c[1], c[2])
        val mn = minOf(c[0], c[1], c[2])
        val d = mx - mn
        val h = when (mx) {
            c[0] -> ((c[1] - c[2]) / d + 6f) % 6f
            c[1] -> (c[2] - c[0]) / d + 2f
            else -> (c[0] - c[1]) / d + 4f
        }
        return h / 6f
    }

    @Test fun `rainbow hue rises with t from red to violet`() {
        val col = grey(0.5f)
        val hs = listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { hue(HairLook.target(2, col, col, it)) }
        assertEquals(0f, hs[0], 0.01f)
        for (i in 1 until hs.size) assertTrue(hs[i] > hs[i - 1])
        assertEquals(0.85f, hs.last(), 0.01f)
        val t = HairLook.target(2, col, col, 0.4f)
        assertTrue(maxOf(t[0], t[1], t[2]) >= 0.5f - 1e-5f)
    }

    @Test fun `gloss raises contrast around the blurred value`() {
        val blurred = grey(0.4f)
        val hi = HairLook.gloss(grey(0.5f), blurred, 1f)
        val lo = HairLook.gloss(grey(0.3f), blurred, 1f)
        assertTrue(lum(hi) > 0.5f)
        assertTrue(lum(lo) < 0.3f)
        assertTrue(lum(hi) - 0.5f > 0.3f - lum(lo))
    }
}
