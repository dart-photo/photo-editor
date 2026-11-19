package app.lumen.editor.engine

import app.lumen.editor.model.Reshape
import app.lumen.editor.model.WarpState
import app.lumen.editor.model.WarpStroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarpFieldTest {
    private val n = WarpField.SIZE
    private fun ox(f: FloatArray, x: Float, y: Float) = f[((y * n).toInt().coerceIn(0, n - 1) * n + (x * n).toInt().coerceIn(0, n - 1)) * 2]
    private fun oy(f: FloatArray, x: Float, y: Float) = f[((y * n).toInt().coerceIn(0, n - 1) * n + (x * n).toInt().coerceIn(0, n - 1)) * 2 + 1]
    private fun horizontal(mode: String = "push", strength: Float = 1f) =
        WarpStroke(mode = mode, radius = 0.2f, strength = strength, points = listOf(0.3f, 0.5f, 0.7f, 0.5f))

    @Test fun emptyIsZeroWithFullSize() {
        val f = WarpField.build(WarpState(), 1.5f)
        assertEquals(n * n * 2, f.size)
        assertTrue(f.all { it == 0f })
    }

    @Test fun pushOffsetOpposesDragAndStaysLocal() {
        val f = WarpField.build(WarpState(strokes = listOf(horizontal())), 1f)
        assertTrue("content follows the finger, so the sample comes from the left", ox(f, 0.5f, 0.5f) < -0.05f)
        assertEquals(0f, ox(f, 0.02f, 0.02f), 0f)
        assertEquals(0f, oy(f, 0.98f, 0.98f), 0f)
    }

    @Test fun longPushCarriesContentAlongTheDrag() {
        val s = WarpStroke(radius = 0.1f, strength = 1f, points = listOf(0.3f, 0.5f, 0.7f, 0.5f))
        val f = WarpField.build(WarpState(strokes = listOf(s)), 1f)
        // The pixel where the finger stopped shows content from far back along the drag.
        assertTrue(ox(f, 0.7f, 0.5f) < -0.25f)
        assertEquals(0f, oy(f, 0.7f, 0.5f), 1e-3f)
    }

    @Test fun restoreWithFullStrengthClearsOffsets() {
        val push = horizontal()
        val f = WarpField.build(WarpState(strokes = listOf(push, push.copy(mode = "restore"))), 1f)
        assertEquals(0f, ox(f, 0.5f, 0.5f), 1e-3f)
    }

    @Test fun bloatSamplesTowardCentreAndPinchAway() {
        val tap = WarpStroke(mode = "bloat", radius = 0.3f, strength = 1f, points = listOf(0.5f, 0.5f))
        val bloat = WarpField.build(WarpState(strokes = listOf(tap)), 1f)
        assertTrue(ox(bloat, 0.6f, 0.5f) < 0f)
        assertTrue(ox(bloat, 0.4f, 0.5f) > 0f)
        val pinch = WarpField.build(WarpState(strokes = listOf(tap.copy(mode = "pinch"))), 1f)
        assertTrue(ox(pinch, 0.6f, 0.5f) > 0f)
    }

    @Test fun manyOverlappingPushesStayBoundedAndFinite() {
        val strokes = List(50) { WarpStroke(radius = 0.4f, strength = 1f, points = listOf(0.1f, 0.5f, 0.9f, 0.5f, 0.1f, 0.5f)) }
        val f = WarpField.build(WarpState(strokes = strokes), 1.33f)
        for (i in 0 until n * n) {
            val x = f[i * 2]
            val y = f[i * 2 + 1]
            assertTrue(x.isFinite() && y.isFinite())
            assertTrue(Math.hypot(x.toDouble(), y.toDouble()) <= WarpField.MAX_OFFSET + 1e-4)
        }
    }

    @Test fun reshapeEnlargeSamplesTowardCentreInsideOnly() {
        val r = Reshape(cx = 0.5f, cy = 0.5f, rx = 0.2f, ry = 0.2f, amount = 1f)
        val f = WarpField.build(WarpState(reshapes = listOf(r)), 1f)
        assertTrue(ox(f, 0.6f, 0.5f) < 0f)
        assertTrue(ox(f, 0.4f, 0.5f) > 0f)
        assertEquals(0f, ox(f, 0.9f, 0.5f), 0f)
        val shrink = WarpField.build(WarpState(reshapes = listOf(r.copy(amount = -1f))), 1f)
        assertTrue(ox(shrink, 0.6f, 0.5f) > 0f)
    }

    @Test fun buildIsDeterministic() {
        val w = WarpState(strokes = listOf(horizontal(), horizontal("bloat", 0.4f)), reshapes = listOf(Reshape(0.4f, 0.4f, amount = 0.5f)))
        assertArrayEquals(WarpField.build(w, 1.2f), WarpField.build(w, 1.2f), 0f)
    }

    @Test fun nanPointsAreIgnored() {
        val s = WarpStroke(points = listOf(Float.NaN, 0.5f, 0.2f, 0.5f, 0.8f, 0.5f))
        val f = WarpField.build(WarpState(strokes = listOf(s)), 1f)
        assertTrue(f.all { it.isFinite() })
    }

    @Test fun clampStrokeClampsAndRepairsMode() {
        val c = WarpField.clampStroke(WarpStroke(mode = "bogus", radius = 5f, strength = -1f, points = listOf(0.1f, 0.2f, Float.NaN, 0.3f, 0.4f, 0.5f)))
        assertEquals("push", c.mode)
        assertEquals(0.4f, c.radius, 0f)
        assertEquals(0f, c.strength, 0f)
        assertEquals(listOf(0.1f, 0.2f, 0.4f, 0.5f), c.points)
        assertEquals(0.01f, WarpField.clampStroke(WarpStroke(radius = 0f)).radius, 0f)
        assertEquals(0.5f, WarpField.clampStroke(WarpStroke(strength = Float.NaN)).strength, 0f)
    }

    @Test fun ellipseValueIsOneOnRim() {
        val r = Reshape(0.5f, 0.5f, rx = 0.2f, ry = 0.1f, rotation = 30f)
        for (t in listOf(0f, 1f, 2.5f, 4f)) {
            val (u, v) = WarpField.ellipsePoint(r, t, 1.5f)
            assertEquals(1f, WarpField.ellipseValue(r, u, v, 1.5f), 1e-3f)
        }
        assertTrue(WarpField.ellipseValue(r, 0.5f, 0.5f, 1.5f) < 1e-4f)
    }
}
