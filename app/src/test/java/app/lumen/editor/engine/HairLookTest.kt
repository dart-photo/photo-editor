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

    // --- 13 B10 curl shading, B11 strand smoothing ---

    @Test fun `curl shading follows the wave and is off at k 0`() {
        val c = grey(0.4f)
        assertArrayEquals(c, HairLook.curlShade(c, 0.5f, 0f), 0f)
        // Phase 0 (t = 2 / WAVES) is lit, phase pi (t = 2.5 / WAVES) is in shade.
        val lit = HairLook.curlShade(c, 2f / HairStyleWarp.WAVES, 1f)
        val shade = HairLook.curlShade(c, 2.5f / HairStyleWarp.WAVES, 1f)
        assertTrue(lum(lit) > 0.45f)
        assertTrue(lum(shade) < 0.33f)
        // Roots (t near 0) are left alone so the parting does not stripe.
        assertArrayEquals(c, HairLook.curlShade(c, 0f, 1f), 1e-6f)
    }

    @Test fun `strand direction is across the gradient`() {
        // Gradient along y (horizontal stripes): strands run along x.
        val d = HairLook.strandDir(0f, 0f, 4f)!!
        assertEquals(1f, kotlin.math.abs(d[0]), 1e-4f)
        assertEquals(0f, d[1], 1e-4f)
        val e = HairLook.strandDir(4f, 0f, 0f)!!
        assertEquals(1f, kotlin.math.abs(e[1]), 1e-4f)
        assertEquals(null, HairLook.strandDir(0f, 0f, 0f))
    }

    private fun stripes(vertical: Boolean, w: Int): FloatArray {
        val rnd = java.util.Random(3)
        return FloatArray(w * w) { i ->
            val x = i % w
            val y = i / w
            val a = if (vertical) x else y
            0.5f + 0.3f * kotlin.math.sin(2.0 * Math.PI * a / 8.0).toFloat() + (rnd.nextFloat() - 0.5f) * 0.12f
        }
    }

    @Test fun `soften smooths along strands and keeps them apart`() {
        val w = 48
        for (vertical in listOf(false, true)) {
            val l = stripes(vertical, w)
            val out = FloatArray(w * w)
            for (y in 0 until w) for (x in 0 until w) out[y * w + x] = HairLook.soften(l, w, w, x, y, 1f)
            fun at(a: FloatArray, along: Int, across: Int) = if (vertical) a[along * w + across] else a[across * w + along]
            // Noise along one crest line (across = 2: sin peak) drops by more than half.
            fun spread(a: FloatArray, across: Int): Float {
                val v = (10 until 38).map { at(a, it, across) }
                val m = v.average().toFloat()
                return v.map { (it - m) * (it - m) }.average().toFloat()
            }
            assertTrue("vertical=$vertical", spread(out, 18) < 0.5f * spread(l, 18))
            // Crest (across 18) vs trough (across 22) contrast is kept.
            fun mean(a: FloatArray, across: Int) = (10 until 38).map { at(a, it, across) }.average().toFloat()
            val before = mean(l, 18) - mean(l, 22)
            val after = mean(out, 18) - mean(out, 22)
            assertTrue("vertical=$vertical $before $after", after > 0.8f * before)
        }
        // Amount 0 is the identity.
        val l = stripes(false, w)
        assertEquals(l[20 * w + 20], HairLook.soften(l, w, w, 20, 20, 0f), 0f)
    }

    @Test fun `active with curls or soften`() {
        val base = app.lumen.editor.model.EditState(hair = app.lumen.editor.model.HairState(maskId = "m"))
        assertTrue(!HairLook.isActive(base))
        assertTrue(HairLook.isActive(base.copy(hair = base.hair.copy(soften = 0.3f))))
        assertTrue(HairLook.isActive(base.copy(hair = base.hair.copy(style = "curls"))))
        // Fluffy / straight are warp-only: no shader work in the hair block.
        assertTrue(!HairLook.isActive(base.copy(hair = base.hair.copy(style = "fluffy"))))
    }
}
