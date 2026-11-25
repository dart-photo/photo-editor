package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.MaskedRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyMaskTest {
    private val w = 100
    private val h = 80

    /** Depth (255 = near): far sky in the top 30 rows, a near tree poking into it, ground below, and a far lake at the bottom. */
    private fun scene(): Mask {
        val a = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val sky = y < 30 && !(x in 40..49 && y >= 10)
            val lake = y >= 70 && x in 20..60
            a[y * w + x] = (if (sky || lake) 3 else 140 + y).toByte()
        }
        return Mask(w, h, a)
    }

    private fun at(m: Mask, x: Int, y: Int) = m.alpha[y * m.width + x].toInt() and 255

    @Test fun skyIsTheFarAreaTouchingTheTop() {
        val m = SkyMask.fromDepth(scene())!!
        assertEquals(w, m.width); assertEquals(h, m.height)
        assertTrue(at(m, 10, 5) > 200)
        assertTrue(at(m, 90, 25) > 200)
        // The tree is not sky, nor the ground, nor the far lake that does not touch the top.
        assertTrue(at(m, 45, 22) < 60)
        assertEquals(0, at(m, 50, 50))
        assertEquals(0, at(m, 40, 75))
    }

    @Test fun noSkyGivesNull() {
        val near = Mask(w, h, ByteArray(w * h) { 200.toByte() })
        assertNull(SkyMask.fromDepth(near))
        // A sliver under 2 % of the photo is not a sky.
        val sliver = Mask(w, h, ByteArray(w * h) { i -> if (i < w) 0 else 200.toByte() })
        assertNull(SkyMask.fromDepth(sliver))
    }

    @Test fun skyRegionReadsItsMaskThroughItsBrushChannel() {
        val sky = SkyMask.fromDepth(scene())!!
        val regions = listOf(MaskedRegion(kind = "radial"), MaskedRegion(kind = "sky", maskId = "s1"))
        val tex = RegionMask.rasterize(regions, w.toFloat() / h) { id -> if (id == "s1") sky else null }
        fun ch(u: Float, v: Float, c: Int): Int {
            val x = (u * RegionMask.TEX).toInt(); val y = (v * RegionMask.TEX).toInt()
            return tex[(y * RegionMask.TEX + x) * 4 + c].toInt() and 255
        }
        assertTrue(ch(0.1f, 0.05f, 1) > 200)
        assertEquals(0, ch(0.5f, 0.6f, 1))
        assertEquals(0, ch(0.1f, 0.05f, 0))
        // A sky region whose mask is missing weighs nothing.
        assertEquals(0f, RegionMask.weight(MaskedRegion(kind = "sky", maskId = "gone"), 0.1f, 0.05f, 1f, brushMask = null), 0f)
        assertEquals("sky", RegionMask.clamp(MaskedRegion(kind = "sky")).kind)
    }

    @Test fun starsOnlyInTheSky() {
        val sky = SkyMask.fromDepth(scene())!!
        val px = SkyMask.stars(sky, 400, 320, seed = 3)
        assertEquals(400 * 320, px.size)
        val lit = px.indices.filter { (px[it] ushr 24) > 40 }
        assertTrue(lit.size > 50)
        // Nothing below the sky line (row 30 of 80 → y 120 of 320), with a little blur margin.
        assertTrue(lit.all { it / 400 < 130 })
    }
}
