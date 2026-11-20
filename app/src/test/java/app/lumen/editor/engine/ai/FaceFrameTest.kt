package app.lumen.editor.engine.ai

import app.lumen.editor.engine.SynthFaces
import org.junit.Assert.assertEquals
import org.junit.Test

class FaceFrameTest {
    @Test
    fun uprightFrameHasOriginBetweenIrisesAndChinDown() {
        val face = SynthFaces.face()
        val f = FaceFrame(face, 1f)
        val (u, v) = f.toUv(0f, 0f)
        assertEquals(0.5f, u, 1e-5f)
        assertEquals(0.42f, v, 1e-5f)
        // One unit = inter-iris distance 0.24; +y points at the chin.
        val (cu, cv) = f.toUv(0f, 1f)
        assertEquals(0.5f, cu, 1e-5f)
        assertEquals(0.66f, cv, 1e-5f)
        val (ix, iy) = f.of(face, 473)
        assertEquals(0.5f, ix, 1e-5f)
        assertEquals(0f, iy, 1e-5f)
    }

    @Test
    fun frameCoordinatesOfLandmarksDoNotChangeWithTiltScaleOrAspect() {
        val a = FaceFrame(SynthFaces.face(), 1f).of(SynthFaces.face(), 152)
        val tilted = SynthFaces.face(cx = 0.4f, cy = 0.55f, scale = 0.5f, angleDeg = 30f)
        val b = FaceFrame(tilted, 1f).of(tilted, 152)
        assertEquals(a.first, b.first, 1e-4f)
        assertEquals(a.second, b.second, 1e-4f)
        // A 2:1 source: squeezing the uv x by 2 describes the same isotropic face.
        val src = SynthFaces.face(angleDeg = 20f)
        val wide = app.lumen.editor.engine.ai.Face(FloatArray(src.points.size) { if (it % 2 == 0) 0.25f + src.points[it] / 2f else src.points[it] }, 0f, 0f, 1f, 1f)
        val c = FaceFrame(wide, 2f).of(wide, 152)
        assertEquals(FaceFrame(src, 1f).of(src, 152).second, c.second, 1e-4f)
    }

    @Test
    fun toUvAndFromUvRoundTrip() {
        val face = SynthFaces.face(angleDeg = -25f, scale = 0.7f)
        val f = FaceFrame(face, 1.5f)
        val (u, v) = f.toUv(0.37f, -0.81f)
        val (x, y) = f.fromUv(u, v)
        assertEquals(0.37f, x, 1e-4f)
        assertEquals(-0.81f, y, 1e-4f)
    }
}
