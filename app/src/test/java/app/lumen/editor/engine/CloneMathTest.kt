package app.lumen.editor.engine

import app.lumen.editor.model.CloneStroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class CloneMathTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val gray = 0xFF808080.toInt()

    private fun redBlue(n: Int = 64) = IntArray(n * n) { if (it % n < n / 2) red else blue }
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test fun cloneCopiesFromOffsetAndLeavesFarPixelsAlone() {
        val px = redBlue()
        CloneMath.apply(px, 64, 64, listOf(CloneStroke(width = 0.3f, hardness = 1f, dx = 0.5f, points = listOf(0.25f, 0.5f))))
        assertEquals(blue, px[32 * 64 + 16])
        assertEquals(red, px[2 * 64 + 2])
        assertEquals(red, px[60 * 64 + 5])
    }

    @Test fun zeroHardnessGivesSoftEdge() {
        val px = redBlue()
        CloneMath.apply(px, 64, 64, listOf(CloneStroke(width = 0.3f, hardness = 0f, dx = 0.5f, points = listOf(0.25f, 0.5f))))
        val mid = px[32 * 64 + 16 + 6]
        assertTrue(r(mid) in 10..245 && b(mid) in 10..245)
    }

    @Test fun sourceOutsideImageIsClampedWithoutCrashing() {
        val px = redBlue()
        CloneMath.apply(px, 64, 64, listOf(CloneStroke(width = 0.2f, hardness = 1f, dx = 2f, dy = -3f, points = listOf(0.1f, 0.1f, 0.9f, 0.9f))))
        // Source clamps to the top-right corner, which is blue.
        assertEquals(blue, px[16 * 64 + 16])
        val px2 = redBlue()
        // Source runs off the left edge and clamps to the red edge colour.
        CloneMath.apply(px2, 64, 64, listOf(CloneStroke(width = 0.2f, hardness = 1f, dx = -1f, points = listOf(0.9f, 0.5f))))
        assertEquals(red, px2[32 * 64 + 58])
    }

    @Test fun healKeepsTextureButMatchesDestinationLevel() {
        val n = 64
        val px = IntArray(n * n) { gray }
        // Source area (right half) is brighter with a dark dot; destination (left) is mid gray.
        for (y in 0 until n) for (x in n / 2 until n) px[y * n + x] = 0xFFB0B0B0.toInt()
        px[20 * n + 48] = 0xFF000000.toInt()
        val stroke = CloneStroke(mode = "heal", width = 0.3f, hardness = 1f, dx = 0.5f, points = listOf(0.25f, 20.5f / 64f))
        CloneMath.apply(px, n, n, listOf(stroke))
        assertTrue("dot kept", r(px[20 * n + 16]) < 100)
        assertTrue("level matched", r(px[20 * n + 20]) in 118..138)
    }

    @Test fun emptyListLeavesPixelsUntouched() {
        val px = redBlue()
        val copy = px.copyOf()
        CloneMath.apply(px, 64, 64, emptyList())
        assertArrayEquals(copy, px)
    }

    @Test fun clampStrokeClampsAndRepairsMode() {
        val s = CloneMath.clampStroke(CloneStroke(mode = "bogus", width = 5f, hardness = -1f, dx = Float.NaN, points = listOf(0.1f, Float.NaN, 0.3f, 0.4f, 0.5f)))
        assertEquals("clone", s.mode)
        assertEquals(0.3f, s.width, 0f)
        assertEquals(0f, s.hardness, 0f)
        assertEquals(0f, s.dx, 0f)
        assertEquals(listOf(0.3f, 0.4f), s.points)
        assertEquals(0.005f, CloneMath.clampStroke(CloneStroke(width = 0f)).width, 0f)
    }

    @Test fun concealLightensDarkDotTowardsSurroundings() {
        val n = 64
        val px = IntArray(n * n) { gray }
        for (y in 0 until n) for (x in 0 until n) if (hypot(x + 0.5 - 32.0, y + 0.5 - 32.0) <= 3.0) px[y * n + x] = 0xFF000000.toInt()
        // dx / dy must be ignored: this offset would point at the edge of the image.
        CloneMath.apply(px, n, n, listOf(CloneStroke(mode = "conceal", width = 0.3f, hardness = 1f, dx = 0.9f, dy = -0.9f, points = listOf(0.5f, 0.5f))))
        assertTrue("dot lifted to skin tone: ${r(px[32 * n + 32])}", r(px[32 * n + 32]) in 110..135)
        assertEquals("far pixels untouched", gray, px[2 * n + 2])
    }

    @Test fun concealKeepsFineTextureAtReducedStrength() {
        val n = 64
        val px = IntArray(n * n) { val v = if ((it % n + it / n) % 2 == 0) 148 else 108; 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v }
        CloneMath.apply(px, n, n, listOf(CloneStroke(mode = "conceal", width = 0.4f, hardness = 1f, points = listOf(0.5f, 0.5f))))
        val a = r(px[32 * n + 32])
        val b = r(px[32 * n + 33])
        assertTrue("checker kept but softer: $a $b", abs(a - b) in 10..39)
    }

    @Test fun clampKeepsConcealMode() {
        assertEquals("conceal", CloneMath.clampStroke(CloneStroke(mode = "conceal", width = 0.05f)).mode)
    }

    @Test fun sameInputGivesIdenticalOutput() {
        val strokes = listOf(
            CloneStroke(width = 0.2f, hardness = 0.3f, dx = 0.4f, points = listOf(0.2f, 0.2f, 0.3f, 0.6f)),
            CloneStroke(mode = "heal", width = 0.15f, dx = -0.3f, dy = 0.2f, points = listOf(0.7f, 0.5f)),
        )
        val a = redBlue()
        val c = redBlue()
        CloneMath.apply(a, 64, 64, strokes)
        CloneMath.apply(c, 64, 64, strokes)
        assertArrayEquals(a, c)
    }
}
