package app.lumen.editor.engine

import app.lumen.editor.model.CloneStroke
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DustMathTest {
    private val n = 256

    private fun flat(v: Float = 0.5f, noise: Float = 0.01f): FloatArray {
        val r = Random(7)
        return FloatArray(n * n) { v + (r.nextFloat() - 0.5f) * 2f * noise }
    }

    private fun dot(l: FloatArray, cx: Int, cy: Int, v: Float, half: Int = 1) {
        for (y in cy - half..cy + half) for (x in cx - half..cx + half) l[y * n + x] = v
    }

    private fun line(l: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int, v: Float) {
        val steps = maxOf(abs(x1 - x0), abs(y1 - y0))
        for (s in 0..steps) {
            val x = x0 + (x1 - x0) * s / steps
            val y = y0 + (y1 - y0) * s / steps
            l[y * n + x] = v
        }
    }

    private val darks = listOf(40 to 40, 200 to 60, 90 to 150, 160 to 210, 30 to 220)
    private val brights = listOf(120 to 30, 230 to 140, 60 to 100)

    @Test fun specksFoundBothPolarities() {
        val l = flat()
        for ((x, y) in darks) dot(l, x, y, 0.15f)
        for ((x, y) in brights) dot(l, x, y, 0.95f)
        val r = DustMath.detect(l, n, n, emptyList())
        assertEquals(8, r.specks.size)
        for ((x, y) in darks + brights) {
            assertTrue("speck at $x,$y", r.specks.any { hypot(it.x - (x + 0.5f), it.y - (y + 0.5f)) < 2f })
        }
        assertNull(r.scratch)
    }

    @Test fun longThinBrightLineIsAScratch() {
        val l = flat()
        line(l, 30, 200, 220, 180, 0.95f)
        val r = DustMath.detect(l, n, n, emptyList())
        val hole = r.scratch!!
        assertEquals(255.toByte(), hole[200 * n + 30])
        assertEquals(255.toByte(), hole[190 * n + 125])
        assertTrue(r.specks.isEmpty())
    }

    @Test fun darkLongLinesAreLeftAlone() {
        // Hair, wires and twigs are dark thin lines too; only bright scratches are repaired.
        val l = flat()
        line(l, 30, 100, 220, 120, 0.1f)
        val r = DustMath.detect(l, n, n, emptyList())
        assertNull(r.scratch)
        assertTrue(r.specks.isEmpty())
    }

    @Test fun edgesAndBigShapesAreNotDust() {
        val l = FloatArray(n * n) { i -> if (i % n < n / 2) 0.2f else 0.8f }
        for (y in 100 until 140) for (x in 30 until 70) if (hypot(x - 50f, y - 120f) < 18f) l[y * n + x] = 0.95f
        val r = DustMath.detect(l, n, n, emptyList())
        assertTrue(r.specks.isEmpty())
        assertNull(r.scratch)
    }

    @Test fun catchLightsInTheEyesStay() {
        val face = SynthFaces.face()
        val l = flat()
        // Left eye centre (0.38, 0.42).
        dot(l, (0.38f * n).toInt(), (0.42f * n).toInt(), 0.98f)
        assertTrue(DustMath.detect(l, n, n, listOf(face)).specks.isEmpty())
        assertEquals(1, DustMath.detect(l, n, n, emptyList()).specks.size)
    }

    @Test fun allowMaskAndDarkOnly() {
        val l = flat()
        dot(l, 40, 40, 0.15f)
        dot(l, 200, 200, 0.15f)
        dot(l, 60, 60, 0.95f)
        val allow = ByteArray(n * n)
        for (y in 0 until 128) for (x in 0 until 128) allow[y * n + x] = 255.toByte()
        val r = DustMath.detect(l, n, n, emptyList(), allow = allow, darkOnly = true)
        assertEquals(1, r.specks.size)
        assertTrue(hypot(r.specks[0].x - 40.5f, r.specks[0].y - 40.5f) < 2f)
    }

    @Test fun healStrokesTakeCleanNearbySourcesAndSkipHealedSpots() {
        val l = flat()
        dot(l, 100, 100, 0.15f)
        dot(l, 100 + 8, 100, 0.15f) // a neighbour to the right: the source must not be there
        val r = DustMath.detect(l, n, n, emptyList())
        val strokes = DustMath.healStrokes(r.specks, n, n)
        assertEquals(2, strokes.size)
        for (s in strokes) {
            assertEquals("heal", s.mode)
            val sx = (s.points[0] + s.dx) * n
            val sy = (s.points[1] + s.dy) * n
            for (sp in r.specks) assertTrue(hypot(sx - sp.x, sy - sp.y) > sp.r)
            assertTrue(sx in 0f..n.toFloat() && sy in 0f..n.toFloat())
        }
        val existing = listOf(CloneStroke(mode = "heal", width = 0.02f, points = listOf(100.5f / n, 100.5f / n)))
        assertEquals(1, DustMath.healStrokes(r.specks, n, n, existing).size)
    }

    @Test fun texturedAreasAreNotDust() {
        val rnd = Random(11)
        val l = FloatArray(n * n) { 0.5f + (rnd.nextFloat() - 0.5f) * 0.5f }
        val r = DustMath.detect(l, n, n, emptyList())
        assertTrue("specks ${r.specks.size}", r.specks.size < 10)
    }
}
