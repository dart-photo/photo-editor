package app.lumen.editor.engine.ai

import app.lumen.editor.model.CutoutState
import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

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

    // ---- quick brush, edge smoothing, hair refine ----

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Red square [lo, hi) on a blue size×size photo. */
    private fun redOnBlue(size: Int, lo: Int, hi: Int) = IntArray(size * size) { i ->
        val x = i % size
        val y = i / size
        if (x in lo until hi && y in lo until hi) rgb(220, 30, 30) else rgb(30, 30, 220)
    }

    private val quickOnSquare = Stroke(brush = "quick", width = 0.08f, points = listOf(0.5f, 0.5f))

    @Test fun quickStrokeFillsTheSquareAndStopsAtItsEdge() {
        val photo = redOnBlue(100, 30, 70)
        val out = MaskRefine.compose(Mask(100, 100, ByteArray(10000)), noop.copy(strokes = listOf(quickOnSquare.copy(width = 0.3f))), 1f, photo)
        assertEquals(255, v(out, 50, 50))
        assertEquals(255, v(out, 31, 31))
        assertEquals(255, v(out, 68, 50))
        assertTrue("1px outside ${v(out, 70, 50)}", v(out, 70, 50) < 128)
        assertEquals(0, v(out, 72, 50))
        assertEquals(0, v(out, 50, 72))
        assertEquals(0, v(out, 5, 5))
    }

    @Test fun quickStrokeSmallBrushStillFillsWholeSquare() {
        val photo = redOnBlue(100, 30, 70)
        val out = MaskRefine.compose(Mask(100, 100, ByteArray(10000)), noop.copy(strokes = listOf(quickOnSquare.copy(width = 0.2f))), 1f, photo)
        assertEquals(255, v(out, 32, 32))
        assertEquals(255, v(out, 67, 67))
        assertEquals(0, v(out, 75, 75))
    }

    @Test fun quickStrokeWithoutPhotoActsLikeSolid() {
        val base = Mask(64, 64, ByteArray(64 * 64))
        val quick = MaskRefine.compose(base, noop.copy(strokes = listOf(Stroke(brush = "quick", width = 0.2f, points = listOf(0.5f, 0.5f)))), 1f)
        val solid = MaskRefine.compose(base, noop.copy(strokes = listOf(Stroke(brush = "solid", width = 0.2f, points = listOf(0.5f, 0.5f)))), 1f)
        assertTrue(quick.alpha.contentEquals(solid.alpha))
    }

    @Test fun quickStrokeGrowthIsBounded() {
        val size = 200
        val flat = IntArray(size * size) { rgb(120, 120, 120) }
        val stroke = Stroke(brush = "quick", width = 0.04f, points = listOf(0.5f, 0.5f))
        val out = MaskRefine.compose(Mask(size, size, ByteArray(size * size)), noop.copy(strokes = listOf(stroke)), 1f, flat)
        assertEquals(255, v(out, 100, 100))
        // 3 widths = 24 px reach from the stroke edge (r = 4): nothing beyond ~30 px from the centre.
        assertEquals(0, v(out, 100 + 32, 100))
        assertEquals(0, v(out, 5, 5))
        assertTrue(sum(out) < 255 * size * size / 4)
    }

    @Test fun quickStrokeDoesNotCrossAGradualButStrongEdge() {
        // Left half dark grey, right half light grey: colour distance is below the tolerance but the step is a strong gradient.
        val size = 100
        val photo = IntArray(size * size) { if (it % size < 50) rgb(100, 100, 100) else rgb(140, 140, 140) }
        val s = Stroke(brush = "quick", width = 0.2f, points = listOf(0.3f, 0.5f))
        val out = MaskRefine.compose(Mask(size, size, ByteArray(size * size)), noop.copy(strokes = listOf(s)), 1f, photo)
        assertEquals(255, v(out, 30, 50))
        assertEquals(0, v(out, 55, 50))
    }

    private fun speck(): Mask {
        val a = ByteArray(64 * 64)
        for (y in 20 until 50) for (x in 20 until 50) a[y * 64 + x] = 255.toByte()
        a[5 * 64 + 5] = 255.toByte()
        return Mask(64, 64, a)
    }

    @Test fun edgeSmoothRemovesASpeckAndKeepsTheBody() {
        val out = MaskRefine.compose(speck(), noop.copy(edgeSmooth = 1f), 1f)
        assertEquals(0, v(out, 5, 5))
        assertEquals(255, v(out, 35, 35))
        assertEquals(0, v(out, 2, 60))
    }

    @Test fun edgeSmoothRoundsAStaircaseEdge() {
        val w = 120
        val a = ByteArray(w * w)
        // Boundary column steps by 3 px every 6 rows.
        for (y in 0 until w) {
            val edge = 40 + (y / 6) % 2 * 3
            for (x in edge until w) a[y * w + x] = 255.toByte()
        }
        val base = Mask(w, w, a)
        fun roughness(m: Mask): Double {
            val pos = (0 until w).map { y -> (0 until w).sumOf { x -> v(m, x, y) } / 255.0 }
            return (1 until w - 1).sumOf { abs(pos[it - 1] - 2 * pos[it] + pos[it + 1]) }
        }
        val out = MaskRefine.compose(base, noop.copy(edgeSmooth = 1f), 1f)
        assertTrue("before ${roughness(base)} after ${roughness(out)}", roughness(out) < roughness(base) * 0.6)
    }

    @Test fun edgeSmoothZeroChangesNothing() {
        val base = speck()
        assertSame(base, MaskRefine.compose(base, noop.copy(edgeSmooth = 0f), 1f))
    }

    /** White left half / black right half photo with a sharp step at x = 64, plus a blurry mask of the same. */
    private fun stepPhoto(w: Int) = IntArray(w * w) { if (it % w < 64) rgb(255, 255, 255) else rgb(0, 0, 0) }

    private fun blurryStepMask(w: Int): Mask {
        val a = ByteArray(w * w)
        for (y in 0 until w) for (x in 0 until w) {
            val t = ((64f - x) / 12f + 0.5f).coerceIn(0f, 1f)
            a[y * w + x] = (t * 255f).toInt().toByte()
        }
        return Mask(w, w, a)
    }

    @Test fun hairRefineMovesABlurryEdgeTowardsThePhotoEdge() {
        val w = 128
        val base = blurryStepMask(w)
        val out = MaskRefine.compose(base, noop.copy(hairRefine = 1f), 1f, stepPhoto(w))
        assertTrue("inside edge ${v(base, 63, 60)} -> ${v(out, 63, 60)}", v(out, 63, 60) > v(base, 63, 60))
        assertTrue("outside edge ${v(base, 64, 60)} -> ${v(out, 64, 60)}", v(out, 64, 60) < v(base, 64, 60))
    }

    @Test fun hairRefineKeepsSolidInteriorAndOutside() {
        val w = 128
        val out = MaskRefine.compose(blurryStepMask(w), noop.copy(hairRefine = 1f), 1f, stepPhoto(w))
        assertEquals(255, v(out, 5, 60))
        assertEquals(0, v(out, 120, 60))
        // A solid square with a textured photo: its interior, away from the boundary band, is untouched.
        val sq = square(128, 30, 100)
        val noisy = IntArray(128 * 128) { if ((it % 128 + it / 128) % 2 == 0) rgb(255, 255, 255) else rgb(0, 0, 0) }
        val o2 = MaskRefine.compose(sq, noop.copy(hairRefine = 1f), 1f, noisy)
        assertEquals(255, v(o2, 65, 65))
        assertEquals(0, v(o2, 5, 5))
    }

    @Test fun hairRefineZeroOrNoPhotoChangesNothing() {
        val w = 128
        val base = blurryStepMask(w)
        assertSame(base, MaskRefine.compose(base, noop.copy(hairRefine = 0f), 1f, stepPhoto(w)))
        assertSame(base, MaskRefine.compose(base, noop.copy(hairRefine = 1f), 1f, null))
    }

    @Test fun composeOrderStrokesShiftFeatherInvertIsUnchanged() {
        val base = Mask(100, 100, ByteArray(10000))
        val s = Stroke(brush = "solid", width = 0.2f, points = listOf(0.5f, 0.5f))
        val st = noop.copy(strokes = listOf(s), shift = 0.5f, feather = 0.5f, invert = true)
        val a = MaskRefine.compose(base, st, 1f)
        val b = MaskRefine.compose(base, st.copy(edgeSmooth = 0f, hairRefine = 0f), 1f, redOnBlue(100, 30, 70))
        assertTrue(a.alpha.contentEquals(b.alpha))
        assertEquals(0, v(a, 50, 50))
        assertEquals(255, v(a, 2, 2))
    }
}
