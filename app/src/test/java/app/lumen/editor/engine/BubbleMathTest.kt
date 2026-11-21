package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class BubbleMathTest {
    private val boxHw = 120f
    private val boxHh = 30f
    private val ts = 40f

    /** Even-odd point-in-polygon. */
    private fun inside(poly: FloatArray, x: Float, y: Float): Boolean {
        var c = false
        val n = poly.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[i * 2]; val yi = poly[i * 2 + 1]; val xj = poly[j * 2]; val yj = poly[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) c = !c
            j = i
        }
        return c
    }

    @Test fun everyBodyContainsTheTextBox() {
        for (shape in BubbleMath.SHAPES) {
            val (hw, hh) = BubbleMath.body(shape, boxHw, boxHh, ts)
            val poly = BubbleMath.outline(shape, hw, hh, -0.5f, 1.6f)
            for ((x, y) in listOf(boxHw to boxHh, -boxHw to boxHh, boxHw to -boxHh, -boxHw to -boxHh, 0f to 0f)) {
                assertTrue("$shape ($x,$y)", inside(poly, x * 0.999f, y * 0.999f))
            }
        }
    }

    @Test fun roundedBoxesStillHoldTallMultiLineText() {
        for (shape in listOf("round", "callout")) {
            val (hw, hh) = BubbleMath.body(shape, 300f, 260f, 20f)
            val poly = BubbleMath.outline(shape, hw, hh, 0f, 0f)
            assertTrue(shape, inside(poly, 300f * 0.999f, 260f * 0.999f))
        }
    }

    @Test fun tailTipIsAVertexForTailedShapes() {
        for (shape in listOf("round", "oval", "rect", "cloud", "shout")) {
            val (hw, hh) = BubbleMath.body(shape, boxHw, boxHh, ts)
            val poly = BubbleMath.outline(shape, hw, hh, 0.8f, 2f)
            val tipX = 0.8f * hw
            val tipY = 2f * hh
            val found = (0 until poly.size / 2).any { abs(poly[it * 2] - tipX) < 1e-3f && abs(poly[it * 2 + 1] - tipY) < 1e-3f }
            assertTrue(shape, found)
            // The tip sticks out of the body bounds.
            assertTrue(shape, BubbleMath.bounds(shape, hw, hh, 0.8f, 2f)[3] >= tipY - 1e-3f)
        }
    }

    @Test fun tailWorksOnEverySide() {
        val (hw, hh) = BubbleMath.body("rect", boxHw, boxHh, ts)
        for ((tx, ty) in listOf(0f to -2f, 2f to 0f, -2f to 0f, 1.5f to 1.5f, -1.5f to -1.5f)) {
            val poly = BubbleMath.outline("rect", hw, hh, tx, ty)
            // The tail has a real base: two points besides the tip were added beyond the 4 corners.
            assertTrue(poly.size / 2 >= 6)
            assertTrue(inside(poly, 0f, 0f))
        }
    }

    @Test fun shoutAlternatesRadii() {
        val poly = BubbleMath.outline("shout", 100f, 100f, 0f, 0f)
        val r = (0 until poly.size / 2).map { hypot(poly[it * 2], poly[it * 2 + 1]) }
        assertTrue(r.max() > r.min() * 1.2f)
        // Neighbours differ: spikes, not a smooth curve.
        var flips = 0
        for (i in 1 until r.size - 1) if ((r[i] - r[i - 1]) * (r[i + 1] - r[i]) < 0) flips++
        assertTrue(flips >= 20)
    }

    @Test fun thoughtHasShrinkingDotsEndingAtTheTip() {
        val (hw, hh) = BubbleMath.body("thought", boxHw, boxHh, ts)
        val dots = BubbleMath.dots("thought", hw, hh, 1f, 2f)
        assertEquals(3, dots.size)
        assertEquals(1f * hw, dots.last()[0], 1e-3f)
        assertEquals(2f * hh, dots.last()[1], 1e-3f)
        assertTrue(dots[0][2] > dots[1][2] && dots[1][2] > dots[2][2])
        assertTrue(BubbleMath.dots("round", hw, hh, 1f, 2f).isEmpty())
    }

    @Test fun calloutArrowRunsFromTheBoxEdgeToTheTip() {
        val (hw, hh) = BubbleMath.body("callout", boxHw, boxHh, ts)
        val a = BubbleMath.arrow("callout", hw, hh, 2f, 3f)
        assertNotNull(a)
        a!!
        assertEquals(2f * hw, a[2], 1e-3f)
        assertEquals(3f * hh, a[3], 1e-3f)
        // Start on the box edge (right or bottom side for this direction).
        assertTrue(abs(a[0] - hw) < 1e-2f || abs(a[1] - hh) < 1e-2f)
        // Head triangle has the tip as its first point.
        assertEquals(a[2], a[4], 1e-3f); assertEquals(a[3], a[5], 1e-3f)
        assertEquals(10, a.size)
        assertNull(BubbleMath.arrow("round", hw, hh, 2f, 3f))
        // Tip inside the box: nothing to point at.
        assertNull(BubbleMath.arrow("callout", hw, hh, 0.2f, 0.2f))
    }

    @Test fun boundsCoverDotsAndArrow() {
        val (hw, hh) = BubbleMath.body("callout", boxHw, boxHh, ts)
        val b = BubbleMath.bounds("callout", hw, hh, -2.5f, -2f)
        assertTrue(b[0] <= -2.5f * hw && b[1] <= -2f * hh)
        val t = BubbleMath.bounds("thought", hw, hh, 2f, 2f)
        assertTrue(t[2] >= 2f * hw && t[3] >= 2f * hh)
    }

    @Test fun noneHasNoOutline() {
        assertEquals(0, BubbleMath.outline("none", 10f, 10f, 0f, 2f).size)
        assertEquals(0, BubbleMath.outline("weird", 10f, 10f, 0f, 2f).size)
    }

    private fun abs(v: Float) = kotlin.math.abs(v)
}
