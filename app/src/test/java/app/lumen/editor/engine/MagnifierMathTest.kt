package app.lumen.editor.engine

import app.lumen.editor.model.MagnifierLayer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class MagnifierMathTest {
    private val lens = MagnifierLayer(id = "m", sx = 0.25f, sy = 0.5f, zoom = 2f, cx = 0.75f, cy = 0.5f, scale = 0.1f)

    @Test fun sourceRadiusIsLensRadiusOverZoom() {
        assertEquals(100f, MagnifierMath.radiusPx(lens, 2000f, 1000f), 1e-4f)
        assertEquals(50f, MagnifierMath.sourceRadiusPx(lens, 2000f, 1000f), 1e-4f)
        assertEquals(25f, MagnifierMath.sourceRadiusPx(lens.copy(zoom = 4f), 2000f, 1000f), 1e-4f)
    }

    @Test fun sourceSquareInPhotoPixels() {
        // Photo at half the output size: source centre (250, 250), source radius 25 px.
        assertArrayEquals(intArrayOf(225, 225, 275, 275), MagnifierMath.sourceRect(lens, 1000, 500))
    }

    @Test fun sourceSquareMayReachPastTheEdge() {
        val r = MagnifierMath.sourceRect(lens.copy(sx = 0f, sy = 0f), 1000, 500)
        assertEquals(-25, r[0]); assertEquals(-25, r[1]); assertEquals(25, r[2])
    }

    @Test fun sourceSquareIsNeverEmpty() {
        val r = MagnifierMath.sourceRect(lens.copy(scale = 0.04f, zoom = 4f), 10, 10)
        assertTrue(r[2] > r[0] && r[3] > r[1])
    }

    @Test fun connectorJoinsTheTwoCircleEdges() {
        val c = MagnifierMath.connector(lens, 2000f, 1000f)
        assertNotNull(c)
        // Source at (500, 500) r 50, lens at (1500, 500) r 100.
        assertArrayEquals(floatArrayOf(550f, 500f, 1400f, 500f), c!!, 1e-3f)
    }

    @Test fun diagonalConnectorStartsOnTheSourceRing() {
        val l = lens.copy(sx = 0.2f, sy = 0.2f, cx = 0.7f, cy = 0.8f)
        val c = MagnifierMath.connector(l, 1000f, 1000f)!!
        assertEquals(50f, hypot(c[0] - 200f, c[1] - 200f), 1e-3f)
        assertEquals(100f, hypot(c[2] - 700f, c[3] - 800f), 1e-3f)
    }

    @Test fun noConnectorWhenCirclesOverlapOrTurnedOff() {
        assertNull(MagnifierMath.connector(lens.copy(cx = 0.3f), 2000f, 1000f))
        assertNull(MagnifierMath.connector(lens.copy(connector = false), 2000f, 1000f))
    }

    @Test fun sourceHitUsesTheOutputAspect() {
        // 2:1 output, source radius 50 px on a 1000 px tall output = 0.025 of the width, 0.05 of the height.
        assertTrue(MagnifierMath.hitSource(lens, 0.25f + 0.02f, 0.5f, 2f))
        assertFalse(MagnifierMath.hitSource(lens, 0.25f + 0.04f, 0.5f, 2f))
        assertTrue(MagnifierMath.hitSource(lens, 0.25f, 0.5f + 0.045f, 2f))
        // Tiny rings get a minimum touch radius.
        assertTrue(MagnifierMath.hitSource(lens.copy(scale = 0.04f, zoom = 4f), 0.25f + 0.03f, 0.5f, 1f))
    }

    @Test fun moveSourceKeepsItInsideAndLeavesTheLens() {
        val m = MagnifierMath.moveSource(lens, 0.1f, -0.7f)
        assertEquals(0.35f, m.sx, 1e-6f); assertEquals(0f, m.sy)
        assertEquals(lens.cx, m.cx); assertEquals(lens.cy, m.cy)
    }

    @Test fun newLensSitsAwayFromItsSource() {
        val l = MagnifierMath.create("id", 0.8f, 0.2f)
        assertEquals(0.8f, l.sx); assertEquals(0.2f, l.sy)
        assertNotNull(MagnifierMath.connector(l, 1000f, 1000f))
    }
}
