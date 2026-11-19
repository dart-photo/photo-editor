package app.lumen.editor.engine.ai

import app.lumen.editor.model.CutoutState
import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskRefineTest {
    private fun v(m: Mask, x: Int, y: Int) = m.alpha[y * m.width + x].toInt() and 255
    private fun sum(m: Mask) = m.alpha.sumOf { it.toInt() and 255 }

    /** Filled square in the middle of a size×size mask. */
    private fun square(size: Int, lo: Int, hi: Int): Mask {
        val a = ByteArray(size * size)
        for (y in lo until hi) for (x in lo until hi) a[y * size + x] = 255.toByte()
        return Mask(size, size, a)
    }

    private val noop = CutoutState(feather = 0f, shift = 0f, invert = false)

    @Test fun nothingToApplyReturnsBase() {
        val base = square(16, 4, 12)
        assertSame(base, MaskRefine.compose(base, noop, 1f))
    }

    @Test fun solidStrokePaintsItsCentre() {
        val base = Mask(64, 64, ByteArray(64 * 64))
        val s = Stroke(brush = "solid", width = 0.2f, points = listOf(0.5f, 0.5f, 0.6f, 0.5f))
        val out = MaskRefine.compose(base, noop.copy(strokes = listOf(s)), 1f)
        assertEquals(255, v(out, 32, 32))
        assertEquals(255, v(out, 36, 32))
        assertEquals(0, v(out, 2, 2))
    }

    @Test fun eraserStrokeClearsItsCentre() {
        val base = Mask(64, 64, ByteArray(64 * 64) { 255.toByte() })
        val s = Stroke(brush = "eraser", width = 0.2f, points = listOf(0.5f, 0.5f))
        val out = MaskRefine.compose(base, noop.copy(strokes = listOf(s)), 1f)
        assertEquals(0, v(out, 32, 32))
        assertEquals(255, v(out, 2, 2))
    }

    @Test fun laterStrokeWinsOverEarlier() {
        val base = Mask(64, 64, ByteArray(64 * 64))
        val add = Stroke(brush = "solid", width = 0.3f, points = listOf(0.5f, 0.5f))
        val del = Stroke(brush = "eraser", width = 0.1f, points = listOf(0.5f, 0.5f))
        val out = MaskRefine.compose(base, noop.copy(strokes = listOf(add, del)), 1f)
        assertEquals(0, v(out, 32, 32))
        assertEquals(255, v(out, 32 + 6, 32))
    }

    @Test fun strokeDoesNotMutateBase() {
        val base = Mask(16, 16, ByteArray(256))
        MaskRefine.compose(base, noop.copy(strokes = listOf(Stroke(width = 0.5f, points = listOf(0.5f, 0.5f)))), 1f)
        assertEquals(0, sum(base))
    }

    @Test fun outOfRangeAndNaNStrokePointsAreHarmless() {
        val base = Mask(16, 16, ByteArray(256))
        val s = Stroke(width = 0.1f, points = listOf(Float.NaN, 0.5f, 1e9f, -1e9f, 0.5f))
        MaskRefine.compose(base, noop.copy(strokes = listOf(s)), 1f)
    }

    @Test fun shiftGrowsAndShrinks() {
        val base = square(100, 40, 60)
        val grown = MaskRefine.compose(base, noop.copy(shift = 1f), 1f)
        val shrunk = MaskRefine.compose(base, noop.copy(shift = -1f), 1f)
        assertTrue(sum(grown) > sum(base))
        assertTrue(sum(shrunk) < sum(base))
        assertEquals(255, v(grown, 39, 50))
        assertEquals(0, v(shrunk, 40, 50))
    }

    @Test fun extremesOnTinyMaskStayInBounds() {
        val base = square(8, 2, 6)
        for (shift in listOf(-1f, 1f)) {
            val out = MaskRefine.compose(base, noop.copy(shift = shift, feather = 1f), 1f)
            assertEquals(64, out.alpha.size)
        }
        val one = MaskRefine.compose(Mask(1, 1, byteArrayOf(255.toByte())), noop.copy(shift = 1f, feather = 1f, invert = true), 1f)
        assertEquals(1, one.alpha.size)
    }

    @Test fun featherSoftensEdgeAndStaysInRange() {
        val base = square(100, 30, 70)
        val out = MaskRefine.compose(base, noop.copy(feather = 1f), 1f)
        val edge = v(out, 30, 50)
        assertTrue("edge $edge", edge in 1..254)
        assertEquals(255, v(out, 50, 50))
        assertEquals(0, v(out, 2, 2))
    }

    @Test fun invertFlips() {
        val base = square(16, 4, 12)
        val out = MaskRefine.compose(base, noop.copy(invert = true), 1f)
        assertEquals(0, v(out, 8, 8))
        assertEquals(255, v(out, 0, 0))
    }
}
