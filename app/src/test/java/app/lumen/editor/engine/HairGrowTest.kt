package app.lumen.editor.engine

import app.lumen.editor.model.CloneStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

class HairGrowTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private val bg = argb(200, 200, 200)
    private val brown = 0xFF402818L
    private fun lum(p: Int) = ((p shr 16) and 255) * 0.2126f + ((p shr 8) and 255) * 0.7152f + (p and 255) * 0.0722f

    private fun stroke(points: List<Float>, width: Float = 0.1f, angle: Float = 0f, seed: Int = 1) =
        CloneStroke(mode = "hair", width = width, points = points, seed = seed, color = brown, angle = angle)

    private fun draw(w: Int, s: CloneStroke): IntArray = IntArray(w * w) { bg }.also { HairGrow.draw(it, w, w, s) }

    @Test fun drawsOnlyInsideTheStroke() {
        val w = 100
        val px = draw(w, stroke(listOf(0.3f, 0.5f, 0.7f, 0.5f)))
        var changed = 0
        for (y in 0 until w) for (x in 0 until w) {
            if (px[y * w + x] == bg) continue
            changed++
            // Distance to the segment (30..70, 50) in px; radius = 5 px plus a pixel of anti-aliasing.
            val cx = (x + 0.5f).coerceIn(30f, 70f)
            assertTrue("($x,$y)", hypot(x + 0.5f - cx, y + 0.5f - 50f) <= 6.5f)
        }
        assertTrue(changed > 60)
    }

    private fun energy(px: IntArray, w: Int): Pair<Float, Float> {
        var hx = 0f
        var vy = 0f
        for (y in 1 until w - 1) for (x in 1 until w - 1) {
            hx += abs(lum(px[y * w + x + 1]) - lum(px[y * w + x]))
            vy += abs(lum(px[(y + 1) * w + x]) - lum(px[y * w + x]))
        }
        return hx to vy
    }

    @Test fun strandsRunAlongTheAngle() {
        val w = 120
        val (h0, v0) = energy(draw(w, stroke(listOf(0.5f, 0.5f), width = 0.4f, angle = 0f)), w)
        assertTrue("h $h0 v $v0", v0 > 1.5f * h0) // horizontal strands: change happens across them, vertically
        val (h1, v1) = energy(draw(w, stroke(listOf(0.5f, 0.5f), width = 0.4f, angle = (PI / 2).toFloat())), w)
        assertTrue("h $h1 v $v1", h1 > 1.5f * v1)
    }

    @Test fun strandColourComesFromTheStroke() {
        val w = 120
        val px = draw(w, stroke(listOf(0.5f, 0.5f), width = 0.4f))
        val darkest = px.minByOrNull { lum(it) }!!
        assertEquals(64f, ((darkest shr 16) and 255).toFloat(), 24f)
        assertEquals(40f, ((darkest shr 8) and 255).toFloat(), 24f)
        assertEquals(24f, (darkest and 255).toFloat(), 24f)
    }

    @Test fun deterministicForSeed() {
        val s = stroke(listOf(0.3f, 0.4f, 0.6f, 0.6f))
        assertTrue(draw(100, s).contentEquals(draw(100, s)))
        assertTrue(!draw(100, s).contentEquals(draw(100, s.copy(seed = 2))))
    }

    @Test fun resolutionIndependent() {
        fun share(w: Int): Float {
            val px = draw(w, stroke(listOf(0.5f, 0.5f), width = 0.3f))
            var sum = 0f
            for (p in px) sum += (lum(bg) - lum(p)) / lum(bg)
            return sum / (w * w)
        }
        val a = share(600)
        val b = share(1200)
        assertTrue("$a $b", a > 0.005f && abs(a - b) < 0.25f * a)
    }

    @Test fun cloneMathDispatchesHairStrokes() {
        val w = 100
        val px = IntArray(w * w) { bg }
        CloneMath.apply(px, w, w, listOf(stroke(listOf(0.5f, 0.5f), width = 0.2f)))
        assertTrue(px.any { it != bg })
        assertEquals("hair", CloneMath.clampStroke(stroke(listOf(0.5f, 0.5f))).mode)
    }

    /** Top half hair: brown rows (3 px dark, 3 px light) or columns; bottom half grey. */
    private fun hairScene(w: Int, vertical: Boolean): Pair<IntArray, FloatArray> {
        val px = IntArray(w * w)
        val m = FloatArray(w * w)
        for (y in 0 until w) for (x in 0 until w) {
            val i = y * w + x
            if (y < w / 2) {
                val k = (if (vertical) x else y) / 3 % 2
                px[i] = if (k == 0) argb(0x40, 0x28, 0x18) else argb(0x70, 0x50, 0x38)
                m[i] = 1f
            } else px[i] = bg
        }
        return px to m
    }

    @Test fun analyseReadsDirectionAndColourOfNearbyHair() {
        val w = 120
        val (px, m) = hairScene(w, vertical = false)
        val g = HairGrow.analyse(px, w, w, m, listOf(0.4f, 0.55f, 0.6f, 0.55f), 0.1f)
        assertNotNull(g)
        val a = ((g!!.angle % PI.toFloat()) + PI.toFloat()) % PI.toFloat()
        assertTrue("angle $a", a < 0.2f || a > PI.toFloat() - 0.2f)
        val r = ((g.color shr 16) and 255).toInt()
        assertTrue("r $r", r in 0x3A..0x76)
        val (pv, mv) = hairScene(w, vertical = true)
        val gv = HairGrow.analyse(pv, w, w, mv, listOf(0.4f, 0.55f, 0.6f, 0.55f), 0.1f)!!
        val av = ((gv.angle % PI.toFloat()) + PI.toFloat()) % PI.toFloat()
        assertEquals((PI / 2).toFloat(), av, 0.2f)
    }

    @Test fun analyseNeedsHairNearby() {
        val w = 120
        val (px, m) = hairScene(w, vertical = false)
        assertNull(HairGrow.analyse(px, w, w, m, listOf(0.5f, 0.95f), 0.02f))
    }
}
