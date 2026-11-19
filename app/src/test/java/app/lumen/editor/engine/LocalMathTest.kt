package app.lumen.editor.engine

import app.lumen.editor.model.LocalPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalMathTest {
    @Test fun clampRepairsValues() { // Review Focus 4
        val p = LocalMath.clamp(LocalPoint(x = -2f, y = Float.NaN, radius = 0f, exposure = 9f))
        assertEquals(0f, p.x)
        assertEquals(0.5f, p.y)
        assertEquals(0.05f, p.radius)
        assertEquals(1f, p.exposure)
    }

    @Test fun addStopsAtMax() {
        var pts = emptyList<LocalPoint>()
        repeat(12) { pts = LocalMath.add(pts, 0.5f, 0.5f) }
        assertEquals(LocalPoint.MAX, pts.size)
    }

    @Test fun nearestWithinDistance() {
        val pts = listOf(LocalPoint(0.2f, 0.2f), LocalPoint(0.8f, 0.8f))
        assertEquals(1, LocalMath.nearest(pts, 0.78f, 0.8f, 0.05f))
        assertNull(LocalMath.nearest(pts, 0.5f, 0.5f, 0.05f))
    }

    @Test fun hueOfPrimaries() {
        assertEquals(0f, LocalMath.hueOf(0xFFFF0000.toInt()), 1e-3f)
        assertEquals(1f / 3f, LocalMath.hueOf(0xFF00FF00.toInt()), 1e-3f)
        assertEquals(2f / 3f, LocalMath.hueOf(0xFF0000FF.toInt()), 1e-3f)
    }
}
