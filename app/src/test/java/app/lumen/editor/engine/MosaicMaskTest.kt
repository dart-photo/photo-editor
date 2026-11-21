package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import app.lumen.editor.model.MosaicState
import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MosaicMaskTest {
    private val n = MosaicMask.SIZE
    private fun at(m: ByteArray, x: Float, y: Float) = m[(y * n).toInt().coerceIn(0, n - 1) * n + (x * n).toInt().coerceIn(0, n - 1)].toInt() and 0xFF

    @Test fun emptyIsZero() {
        assertTrue(MosaicMask.rasterize(emptyList(), 1f).all { it.toInt() == 0 })
    }

    @Test fun horizontalStrokeCoversMiddleOnly() {
        val m = MosaicMask.rasterize(listOf(Stroke(width = 0.1f, points = listOf(0.1f, 0.5f, 0.9f, 0.5f))), 1.5f)
        assertEquals(255, at(m, 0.5f, 0.5f)); assertEquals(0, at(m, 0.02f, 0.02f))
    }

    @Test fun eraserClearsIntersection() {
        val add = Stroke(width = 0.1f, points = listOf(0.1f, 0.5f, 0.9f, 0.5f))
        val erase = Stroke(brush = "eraser", width = 0.1f, points = listOf(0.5f, 0.1f, 0.5f, 0.9f))
        val m = MosaicMask.rasterize(listOf(add, erase), 1f)
        assertEquals(0, at(m, 0.5f, 0.5f)); assertEquals(255, at(m, 0.2f, 0.5f))
    }

    @Test fun singlePointIsDisc() {
        val m = MosaicMask.rasterize(listOf(Stroke(width = 0.2f, points = listOf(0.5f, 0.5f))), 1f)
        assertEquals(255, at(m, 0.5f, 0.5f)); assertEquals(255, at(m, 0.55f, 0.5f)); assertEquals(0, at(m, 0.5f, 0.65f))
        assertEquals(0, at(m, 0.59f, 0.59f)) // corner of the bounding square stays empty
    }

    @Test fun outOfRangeAndNanDoNotThrow() {
        val m = MosaicMask.rasterize(
            listOf(Stroke(width = 0.2f, points = listOf(-3f, 5f, 2f, Float.NaN, 0.5f, 0.5f, 9e9f, 0f))), 1f,
        )
        assertEquals(n * n, m.size)
        assertEquals(255, at(m, 0.5f, 0.5f))
    }

    @Test fun dotStaysRoundInImageSpace() {
        val m = MosaicMask.rasterize(listOf(Stroke(width = 0.2f, points = listOf(0.5f, 0.5f))), 2f)
        // Wide source: x radius in texels is half the y radius.
        var minX = n; var maxX = 0; var minY = n; var maxY = 0
        for (y in 0 until n) for (x in 0 until n) if (m[y * n + x].toInt() != 0) {
            minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
        }
        val rx = (maxX - minX + 1) / 2f; val ry = (maxY - minY + 1) / 2f
        assertEquals(0.5f, rx / ry, 0.03f)
    }

    @Test fun clampFixesSizeAndStyle() {
        assertEquals(0.1f, MosaicMask.clamp(MosaicState(size = 5f)).size, 0f)
        assertEquals(0.005f, MosaicMask.clamp(MosaicState(size = -1f)).size, 0f)
        assertTrue(MosaicMask.clamp(MosaicState(size = Float.NaN)).size.isFinite())
        assertEquals("pixel", MosaicMask.clamp(MosaicState(style = "bogus")).style)
        assertEquals("blur", MosaicMask.clamp(MosaicState(style = "blur")).style)
    }

    @Test fun toSourceDefaultCropKeepsPoints() { // Review Focus 3
        val s = MosaicMask.toSource(Stroke(width = 0.05f, points = listOf(0.25f, 0.75f)), 400, 300, CropState())
        assertEquals(0.25f, s.points[0], 1e-5f); assertEquals(0.75f, s.points[1], 1e-5f); assertEquals(0.05f, s.width, 1e-5f)
    }

    @Test fun toSourceFlipH() {
        val s = MosaicMask.toSource(Stroke(points = listOf(0.25f, 0.75f)), 400, 300, CropState(flipH = true))
        assertEquals(0.75f, s.points[0], 1e-5f); assertEquals(0.75f, s.points[1], 1e-5f)
    }

    @Test fun toSourceQuarterTurnMatchesGeometry() {
        val crop = CropState(quarterTurns = 1)
        val s = MosaicMask.toSource(Stroke(width = 0.05f, points = listOf(0.2f, 0.7f)), 400, 300, crop)
        val (ex, ey) = Geometry.outputToSource(0.2f, 0.7f, 400, 300, crop)
        assertEquals(ex, s.points[0], 1e-6f); assertEquals(ey, s.points[1], 1e-6f)
        assertEquals(0.05f, s.width, 1e-5f) // short side is the same after a quarter turn
    }

    @Test fun toSourceCropScalesWidth() {
        val crop = CropState(left = 0f, top = 0f, right = 0.5f, bottom = 0.5f)
        // Output is 200x150, short side 150 px; 0.1 of that is 15 px = 0.05 of the 300 px source short side.
        val s = MosaicMask.toSource(Stroke(width = 0.1f, points = listOf(1f, 1f)), 400, 300, crop)
        assertEquals(0.05f, s.width, 1e-5f)
        assertEquals(0.5f, s.points[0], 1e-5f)
    }

    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float) = Stroke(brush = "rect", points = listOf(x0, y0, x1, y0, x1, y1, x0, y1))

    @Test fun rectFillsItsQuadOnly() {
        val m = MosaicMask.rasterize(listOf(rect(0.2f, 0.3f, 0.6f, 0.5f)), 1.5f)
        assertEquals(255, at(m, 0.21f, 0.31f))
        assertEquals(255, at(m, 0.59f, 0.49f))
        assertEquals(0, at(m, 0.19f, 0.4f))
        assertEquals(0, at(m, 0.4f, 0.52f))
        // Exactly the area of the quad (within a row / column of pixels).
        val count = m.count { it.toInt() != 0 }
        assertTrue(count in (0.4f * 0.2f * n * n * 0.97f).toInt()..(0.4f * 0.2f * n * n * 1.03f).toInt())
    }

    @Test fun rotatedQuadIsFilled() {
        val diamond = Stroke(brush = "rect", points = listOf(0.5f, 0.2f, 0.8f, 0.5f, 0.5f, 0.8f, 0.2f, 0.5f))
        val m = MosaicMask.rasterize(listOf(diamond), 1f)
        assertEquals(255, at(m, 0.5f, 0.5f))
        assertEquals(0, at(m, 0.25f, 0.25f))
    }

    @Test fun eraserAfterRectClears() {
        val erase = Stroke(brush = "eraser", width = 0.1f, points = listOf(0.4f, 0.4f))
        val m = MosaicMask.rasterize(listOf(rect(0.2f, 0.2f, 0.6f, 0.6f), erase), 1f)
        assertEquals(0, at(m, 0.4f, 0.4f))
        assertEquals(255, at(m, 0.25f, 0.25f))
    }

    @Test fun rectStrokeMapsCornersToSource() {
        val s = MosaicMask.rectStroke(0.6f, 0.2f, 0.1f, 0.4f, 400, 300, CropState())!!
        assertEquals("rect", s.brush)
        val expected = listOf(0.1f, 0.2f, 0.6f, 0.2f, 0.6f, 0.4f, 0.1f, 0.4f)
        for (k in expected.indices) assertEquals(expected[k], s.points[k], 1e-4f)
        // Through a quarter turn the output top-left lands on the source bottom-left.
        val q = MosaicMask.rectStroke(0f, 0f, 0.5f, 0.5f, 400, 400, CropState(quarterTurns = 1))!!
        assertEquals(0f, q.points[0], 1e-4f)
        assertEquals(1f, q.points[1], 1e-4f)
    }

    @Test fun tinyRectIsIgnored() {
        assertEquals(null, MosaicMask.rectStroke(0.5f, 0.5f, 0.501f, 0.7f, 400, 300, CropState()))
    }

    @Test fun faceStrokesPadAndSkipTheLargest() {
        val small = floatArrayOf(0.1f, 0.1f, 0.2f, 0.2f)
        val big = floatArrayOf(0.5f, 0.5f, 0.8f, 0.8f)
        val all = MosaicMask.faceStrokes(listOf(small, big), skipLargest = false)
        assertEquals(2, all.size)
        // 20 % of the box size added on every side.
        assertEquals(0.08f, all[0].points[0], 1e-5f)
        assertEquals(0.22f, all[0].points[4], 1e-5f)
        val rest = MosaicMask.faceStrokes(listOf(small, big), skipLargest = true)
        assertEquals(1, rest.size)
        assertEquals(0.08f, rest[0].points[0], 1e-5f)
        assertTrue(MosaicMask.faceStrokes(emptyList(), skipLargest = true).isEmpty())
        assertTrue(MosaicMask.faceStrokes(listOf(big), skipLargest = true).isEmpty())
    }
}
