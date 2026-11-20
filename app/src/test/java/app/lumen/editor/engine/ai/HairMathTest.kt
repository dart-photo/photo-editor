package app.lumen.editor.engine.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class HairMathTest {
    private val w = 64
    private val h = 32

    @Test fun constantFieldStaysConstant() {
        val guide = FloatArray(w * h) { (it % w) / w.toFloat() }
        val p = FloatArray(w * h) { 0.7f }
        val q = HairMath.guidedFilter(guide, p, w, h, 3, 1e-3f)
        for (v in q) assertEquals(0.7f, v, 1e-3f)
    }

    @Test fun stepOnGuideStepStaysSharperThanBoxBlur() {
        val guide = FloatArray(w * h) { if ((it % w) < 32) 0.1f else 0.9f }
        val p = FloatArray(w * h) { if ((it % w) < 32) 0f else 1f }
        val r = 4
        val q = HairMath.guidedFilter(guide, p, w, h, r, 1e-3f)
        val box = SegmenterMath.boxMean(p, w, h, r)
        val y = 16
        // Two pixels off the edge, the box blur is still a ramp; the guided result already sits on the plateau.
        val x = 33
        assertTrue(abs(q[y * w + x] - 1f) < 0.05f)
        assertTrue(abs(box[y * w + x] - 1f) > 0.2f)
        val x2 = 30
        assertTrue(abs(q[y * w + x2]) < 0.05f)
    }

    @Test fun smoothsNoiseWhereGuideIsFlat() {
        val rnd = Random(7)
        val guide = FloatArray(w * h) { 0.5f }
        val p = FloatArray(w * h) { 0.5f + (rnd.nextFloat() - 0.5f) * 0.6f }
        val q = HairMath.guidedFilter(guide, p, w, h, 3, 1e-3f)
        fun variance(a: FloatArray): Float {
            val m = a.average().toFloat()
            return a.sumOf { ((it - m) * (it - m)).toDouble() }.toFloat() / a.size
        }
        assertTrue(variance(q) < variance(p) * 0.2f)
    }

    @Test fun downscaleAveragesAreas() {
        val src = floatArrayOf(
            0f, 0f, 1f, 1f,
            0f, 0f, 1f, 1f,
            2f, 2f, 4f, 4f,
            2f, 2f, 4f, 4f,
        )
        val (out, nw, nh) = HairMath.downscale(src, 4, 4, 2)
        assertEquals(2, nw)
        assertEquals(2, nh)
        assertEquals(listOf(0f, 1f, 2f, 4f), out.toList())
        // Mixed blocks average.
        val mixed = floatArrayOf(0f, 1f, 1f, 0f)
        assertEquals(0.5f, HairMath.downscale(mixed, 2, 2, 1).first[0], 1e-6f)
    }

    @Test fun downscaleNeverUpscales() {
        val src = FloatArray(6) { it.toFloat() }
        val (out, nw, nh) = HairMath.downscale(src, 3, 2, 1024)
        assertSame(src, out)
        assertEquals(3, nw)
        assertEquals(2, nh)
    }

    @Test fun downscaleKeepsAspect() {
        val (out, nw, nh) = HairMath.downscale(FloatArray(2000 * 1000), 2000, 1000, 1000)
        assertEquals(1000, nw)
        assertEquals(500, nh)
        assertEquals(nw * nh, out.size)
    }

    @Test fun refineGivesBytes() {
        val guide = FloatArray(w * h) { if ((it % w) < 32) 0.1f else 0.9f }
        val conf = FloatArray(w * h) { if ((it % w) < 32) 0f else 1f }
        val m = HairMath.refine(conf, guide, w, h)
        assertEquals(0, m[16 * w + 5].toInt() and 255)
        assertEquals(255, m[16 * w + 60].toInt() and 255)
    }
}
