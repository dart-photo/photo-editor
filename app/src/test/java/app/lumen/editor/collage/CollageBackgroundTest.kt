package app.lumen.editor.collage

import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.LayoutNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollageBackgroundTest {
    private fun state(n: Int = 3, block: (CollageState) -> CollageState = { it }) =
        block(CollageState("t", LayoutNode.Leaf(0), List(n) { CellImage("s$it") }))

    @Test fun gradientAxes() {
        assertLine(floatArrayOf(0f, 0.5f, 1f, 0.5f), CollageBackground.gradientLine(0f))
        assertLine(floatArrayOf(0.5f, 0f, 0.5f, 1f), CollageBackground.gradientLine(90f))
    }

    @Test fun everyAngleStaysInsideAndSymmetric() {
        for (a in -720..720 step 7) {
            val l = CollageBackground.gradientLine(a.toFloat())
            assertEquals(4, l.size)
            for (v in l) assertTrue("angle $a: $v", v in -1e-4f..1.0001f)
            assertEquals(1f, l[0] + l[2], 1e-4f)
            assertEquals(1f, l[1] + l[3], 1e-4f)
        }
    }

    @Test fun nanAngleDoesNotCrash() {
        assertEquals(4, CollageBackground.gradientLine(Float.NaN).size)
    }

    @Test fun clampFixesKind() {
        assertEquals("color", CollageBackground.clamp(state { it.copy(backgroundKind = "bogus") }).backgroundKind)
        assertEquals("blur", CollageBackground.clamp(state { it.copy(backgroundKind = "blur") }).backgroundKind)
    }

    @Test fun clampBlurSlot() {
        assertEquals(0, CollageBackground.clamp(state { it.copy(blurSlot = -3) }).blurSlot)
        assertEquals(2, CollageBackground.clamp(state { it.copy(blurSlot = 99) }).blurSlot)
    }

    @Test fun clampSubtitleBand() {
        assertEquals(0.5f, CollageBackground.clamp(state { it.copy(subtitleBand = 0.9f) }).subtitleBand, 0f)
        assertEquals(0.08f, CollageBackground.clamp(state { it.copy(subtitleBand = 0.01f) }).subtitleBand, 0f)
        assertEquals(0f, CollageBackground.clamp(state { it.copy(subtitleBand = Float.NaN) }).subtitleBand, 0f)
        assertEquals(0f, CollageBackground.clamp(state { it.copy(subtitleBand = 0f) }).subtitleBand, 0f)
        assertEquals(0.2f, CollageBackground.clamp(state { it.copy(subtitleBand = 0.2f) }).subtitleBand, 0f)
    }

    @Test fun clampNanAngle() {
        assertEquals(90f, CollageBackground.clamp(state { it.copy(gradientAngle = Float.NaN) }).gradientAngle, 0f)
    }

    @Test fun eightPresets() { assertEquals(8, CollageBackground.GRADIENTS.size) }

    private fun assertLine(e: FloatArray, a: FloatArray) {
        assertEquals(4, a.size)
        for (i in 0..3) assertEquals(e[i], a[i], 1e-4f)
    }
}
