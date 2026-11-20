package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.HairState
import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class HairFieldMathTest {
    private val n = 64
    private fun r(f: HairField, x: Int, y: Int) = f.rgba[(y * f.width + x) * 4].toInt() and 255
    private fun g(f: HairField, x: Int, y: Int) = f.rgba[(y * f.width + x) * 4 + 1].toInt() and 255
    private fun compose(m: Mask, s: HairState = HairState(), luma: FloatArray? = null, faces: List<app.lumen.editor.engine.ai.Face> = emptyList()) =
        HairFieldMath.compose(m, s, faces, luma, 1f)

    private fun full(): Mask = Mask(n, n, ByteArray(n * n) { 255.toByte() })

    /** Hair block x 16..48, y 8..56. */
    private fun block(): Mask {
        val a = ByteArray(n * n)
        for (y in 8 until 56) for (x in 16 until 48) a[y * n + x] = 255.toByte()
        return Mask(n, n, a)
    }

    @Test fun emptyMaskGivesNull() {
        assertNull(compose(Mask(n, n, ByteArray(n * n))))
    }

    @Test fun solidStrokeAddsCoverage() {
        val s = HairState(strokes = listOf(Stroke(brush = "solid", width = 0.2f, points = listOf(0.1f, 0.1f, 0.15f, 0.1f))))
        assertEquals(0, r(compose(block())!!, 6, 6))
        assertTrue(r(compose(block(), s)!!, 6, 6) > 200)
    }

    @Test fun eraserRemovesCoverage() {
        val s = HairState(strokes = listOf(Stroke(brush = "eraser", width = 0.3f, points = listOf(0.5f, 0.5f, 0.5f, 0.52f))))
        val f = compose(block(), s)!!
        assertEquals(0, r(f, 32, 32))
        assertEquals(255, r(f, 20, 12))
    }

    @Test fun fullyErasedMaskGivesNull() {
        val sweep = (0..12).map { i -> Stroke(brush = "eraser", width = 0.5f, points = listOf(0.1f, 0.1f + i * 0.07f, 0.9f, 0.1f + i * 0.07f)) }
        assertNull(compose(block(), HairState(strokes = sweep)))
    }

    @Test fun rootsToTipsRunsDownWithoutFace() {
        val f = compose(block())!!
        assertTrue(g(f, 32, 10) < 20)
        assertTrue(g(f, 32, 54) > 235)
        assertTrue(g(f, 32, 20) < g(f, 32, 30))
        assertTrue(g(f, 32, 30) < g(f, 32, 45))
    }

    @Test fun rootsToTipsFollowsTiltedFaceAxis() {
        val angle = Math.toRadians(30.0)
        val f = compose(full(), faces = listOf(SynthFaces.face(angleDeg = 30f)))!!
        // Forehead → chin direction of a face turned 30° clockwise on screen.
        val dx = -sin(angle).toFloat()
        val dy = cos(angle).toFloat()
        val ahead = g(f, (32 + dx * 14).toInt(), (32 + dy * 14).toInt())
        val behind = g(f, (32 - dx * 14).toInt(), (32 - dy * 14).toInt())
        assertTrue("ahead $ahead behind $behind", ahead > behind + 60)
        // Across the axis the value barely changes.
        val side1 = g(f, (32 + dy * 14).toInt(), (32 - dx * 14).toInt())
        val side2 = g(f, (32 - dy * 14).toInt(), (32 + dx * 14).toInt())
        assertTrue(abs(side1 - side2) < 20)
    }

    @Test fun meanLumaIsCoverageWeighted() {
        val luma = FloatArray(n * n) { i -> if ((i % n) < 32) 0.2f else 0.8f }
        // Block x 16..48 splits evenly between the two luma halves.
        assertEquals(0.5f, compose(block(), luma = luma)!!.meanLuma, 0.01f)
        // Luma outside the hair does not count.
        val outside = FloatArray(n * n) { i -> if ((i % n) in 16 until 48) 0.4f else 1f }
        assertEquals(0.4f, compose(block(), luma = outside)!!.meanLuma, 0.01f)
    }

    @Test fun meanLumaFallsBackWithoutLuma() {
        assertEquals(0.3f, compose(block())!!.meanLuma, 1e-6f)
    }
}
