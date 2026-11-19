package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerspectiveTest {
    private val c = Geometry.Size(400f, 300f)
    @Test fun identityWhenZero() { val p = Geometry.perspective(123f, 45f, c, 0f, 0f); assertEquals(123f, p.first, 1e-4f); assertEquals(45f, p.second, 1e-4f) }
    @Test fun centreIsFixed() { val p = Geometry.perspective(200f, 150f, c, 1f, -1f); assertEquals(200f, p.first, 1e-4f); assertEquals(150f, p.second, 1e-4f) }
    @Test fun inverseRoundTripsAtExtremes() {          // Review Focus 2
        for (h in listOf(-1f, 0.3f, 1f)) for (v in listOf(-1f, 0f, 1f)) for ((x, y) in listOf(0f to 0f, 400f to 300f, 37f to 280f)) {
            val p = Geometry.perspective(x, y, c, h, v); val q = Geometry.perspectiveInverse(p.first, p.second, c, h, v)
            assertTrue(p.first.isFinite() && p.second.isFinite()); assertEquals(x, q.first, 0.05f); assertEquals(y, q.second, 0.05f)
        }
    }
    @Test fun outputSourceRoundTripWithPerspective() {
        val crop = CropState(0.1f, 0.1f, 0.9f, 0.9f, quarterTurns = 1, flipH = true, straighten = 7f, perspectiveH = 0.6f, perspectiveV = -0.4f)
        val s = Geometry.outputToSource(0.3f, 0.7f, 400, 300, crop); val o = Geometry.sourceToOutput(s.first, s.second, 400, 300, crop)
        assertEquals(0.3f, o.first, 1e-3f); assertEquals(0.7f, o.second, 1e-3f)
    }
}
