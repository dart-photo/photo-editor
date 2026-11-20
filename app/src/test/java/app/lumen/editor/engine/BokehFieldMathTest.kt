package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.BokehState
import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BokehFieldMathTest {
    private fun u(b: Byte) = b.toInt() and 255
    private fun mask(w: Int, h: Int, f: (Int, Int) -> Int) =
        Mask(w, h, ByteArray(w * h) { f(it % w, it / w).toByte() })
    private fun r(f: BokehField, i: Int) = u(f.rgba[i * 4])
    private fun g(f: BokehField, i: Int) = u(f.rgba[i * 4 + 1])
    private fun b(f: BokehField, i: Int) = u(f.rgba[i * 4 + 2])
    private fun a(f: BokehField, i: Int) = u(f.rgba[i * 4 + 3])

    private val noFeather = BokehState(feather = 0f)
    // 20x20, subject = the 10x10 block in the middle.
    private val subject = mask(20, 20) { x, y -> if (x in 5..14 && y in 5..14) 255 else 0 }
    private val depthRamp = mask(20, 20) { x, _ -> x * 12 }

    @Test fun nothingToBlurWithIsNull() {
        assertNull(BokehFieldMath.compose(null, null, BokehState(), 1f))
    }

    @Test fun classicUsesSubjectAsDepth() {
        val f = BokehFieldMath.compose(null, subject, noFeather.copy(mode = "classic"), 1f)!!
        assertEquals(20 * 20 * 4, f.rgba.size)
        for (i in 0 until 400) assertEquals(g(f, i), r(f, i))
        assertEquals(1f, f.focusDepth, 1e-6f)
    }

    @Test fun dslrFlattensSubjectToMedianDepth() {
        val f = BokehFieldMath.compose(depthRamp, subject, noFeather, 1f)!!
        // Subject columns 5..14 -> depths 60..168, median over equal rows = 108 or 120 (columns 9/10).
        val inside = r(f, 10 * 20 + 7)
        assertEquals(inside, r(f, 10 * 20 + 12))
        assertTrue(inside in 108..120)
        assertEquals(inside / 255f, f.focusDepth, 1e-6f)
        // Outside keeps its own depth.
        assertEquals(2 * 12, r(f, 10 * 20 + 2))
    }

    @Test fun focusPointSamplesDepth() {
        val f = BokehFieldMath.compose(depthRamp, null, noFeather.copy(focusX = 0.9f, focusY = 0.1f), 1f)!!
        assertTrue(f.focusDepth in 0.8f..0.95f)
    }

    @Test fun badFocusActsAsNull() {
        val none = BokehFieldMath.compose(depthRamp, subject, noFeather, 1f)!!
        for ((x, y) in listOf(Float.NaN to 0.5f, -1f to 2f, 0.5f to Float.NaN)) {
            val f = BokehFieldMath.compose(depthRamp, subject, noFeather.copy(focusX = x, focusY = y), 1f)!!
            assertEquals(none.focusDepth, f.focusDepth, 1e-6f)
        }
    }

    @Test fun noSubjectNoFocusUsesNearPercentile() {
        val f = BokehFieldMath.compose(depthRamp, null, noFeather, 1f)!!
        assertTrue(f.focusDepth > 0.85f)
        for (i in 0 until 400) assertEquals(0, g(f, i))
    }

    @Test fun featherZeroKeepsMaskAndFeatherSoftens() {
        val hard = BokehFieldMath.compose(null, subject, noFeather.copy(mode = "classic"), 1f)!!
        for (i in 0 until 400) assertEquals(u(subject.alpha[i]), g(hard, i))
        val soft = BokehFieldMath.compose(null, subject, BokehState(mode = "classic", feather = 1f), 1f)!!
        val edge = g(soft, 10 * 20 + 5)
        assertTrue(edge in 1..254)
    }

    @Test fun differentSizedSubjectIsResizedToDepthGrid() {
        val small = mask(10, 10) { _, _ -> 255 }
        val f = BokehFieldMath.compose(depthRamp, small, noFeather, 1f)!!
        assertEquals(20, f.width)
        assertEquals(255, g(f, 0))
    }

    @Test fun brushStrokesKeepAndForceBlur() {
        val pts = listOf(0.5f, 0.5f)
        val solid = Stroke(brush = "solid", width = 0.2f, points = pts)
        val eraser = Stroke(brush = "eraser", width = 0.2f, points = pts)
        val c = 10 * 20 + 10
        val keep = BokehFieldMath.compose(depthRamp, null, noFeather.copy(strokes = listOf(solid)), 1f)!!
        assertEquals(255, b(keep, c))
        assertEquals(0, a(keep, c))
        val both = BokehFieldMath.compose(depthRamp, null, noFeather.copy(strokes = listOf(solid, eraser)), 1f)!!
        assertEquals(255, a(both, c))
        assertEquals(0, b(both, c))
        assertEquals(0, b(both, 0))
    }

    @Test fun resultIsAlwaysAField() {
        assertNotNull(BokehFieldMath.compose(depthRamp, null, BokehState(), 1f))
    }
}
