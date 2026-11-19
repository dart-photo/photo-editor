package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import org.junit.Assert.assertEquals
import org.junit.Test

class GeometryMappingTest {
    private fun eq(a: Pair<Float, Float>, x: Float, y: Float) {
        assertEquals(x, a.first, 1e-4f)
        assertEquals(y, a.second, 1e-4f)
    }

    @Test fun identity() = eq(Geometry.outputToSource(0.25f, 0.75f, 400, 300, CropState()), 0.25f, 0.75f)

    @Test fun cropOffsets() =
        eq(Geometry.outputToSource(0f, 0f, 400, 300, CropState(left = 0.5f, top = 0.5f)), 0.5f, 0.5f)

    @Test fun flips() {
        eq(Geometry.outputToSource(0.25f, 0.25f, 400, 300, CropState(flipH = true)), 0.75f, 0.25f)
        eq(Geometry.outputToSource(0.25f, 0.25f, 400, 300, CropState(flipV = true)), 0.25f, 0.75f)
    }

    @Test fun quarterTurn() = eq(Geometry.outputToSource(0f, 0f, 400, 300, CropState(quarterTurns = 1)), 0f, 1f)

    @Test fun roundTripWithEverything() {
        val c = CropState(0.1f, 0.2f, 0.9f, 0.8f, quarterTurns = 3, flipH = true, flipV = true, straighten = 12f)
        val s = Geometry.outputToSource(0.3f, 0.6f, 400, 300, c)
        eq(Geometry.sourceToOutput(s.first, s.second, 400, 300, c), 0.3f, 0.6f)
    }

    @Test fun roundTripEveryTurn() {
        for (t in 0..3) {
            val c = CropState(quarterTurns = t, straighten = -7f, flipH = t % 2 == 0)
            val s = Geometry.outputToSource(0.4f, 0.55f, 640, 480, c)
            eq(Geometry.sourceToOutput(s.first, s.second, 640, 480, c), 0.4f, 0.55f)
        }
    }
}
