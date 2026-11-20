package app.lumen.editor.engine

import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MakeupCanvasTest {
    private fun px(layer: ByteArray, i: Int, ch: Int) = layer[i * 4 + ch].toInt() and 255

    @Test
    fun paintIsPremultipliedSourceOver() {
        val c = MakeupCanvas(0f, 0f, 1f, 1f, 4, 4, 1f)
        val m = c.mask().also { it.fill(1f) }
        c.paint(c.tint, m, 0xFFFF0000L, 0.5f)
        assertEquals(128, px(c.tint, 0, 0))
        assertEquals(0, px(c.tint, 0, 1))
        assertEquals(128, px(c.tint, 0, 3))
        c.paint(c.tint, m, 0xFF0000FFL, 0.5f)
        // Blue over half-covered red: red halves, alpha 0.75.
        assertEquals(64f, px(c.tint, 0, 0).toFloat(), 1f)
        assertEquals(128f, px(c.tint, 0, 2).toFloat(), 1f)
        assertEquals(191f, px(c.tint, 0, 3).toFloat(), 1f)
    }

    @Test
    fun eraseAndOverlay() {
        val a = MakeupCanvas(0f, 0f, 1f, 1f, 2, 2, 1f)
        val full = a.mask().also { it.fill(1f) }
        a.paint(a.over, full, 0xFFFFFFFFL, 1f)
        a.erase(a.over, full, 0.5f)
        assertEquals(128f, px(a.over, 0, 3).toFloat(), 1f)
        val b = MakeupCanvas(0f, 0f, 1f, 1f, 2, 2, 1f)
        b.overlay(a)
        assertEquals(128f, px(b.over, 3, 3).toFloat(), 1f)
        assertEquals(0, px(b.tint, 3, 3))
    }

    @Test
    fun ellipseAndSegmentFillTheirArea() {
        val c = MakeupCanvas(0f, 0f, 1f, 1f, 100, 100, 1f)
        val m = c.mask()
        c.fillEllipse(m, 0.5f, 0.5f, 20f, 10f)
        assertEquals(1f, m[50 * 100 + 50], 0f)
        assertEquals(1f, m[50 * 100 + 68], 0f)
        assertEquals(0f, m[62 * 100 + 50], 0f)
        val s = c.mask()
        c.fillSegment(s, 0.1f, 0.1f, 0.9f, 0.1f, 3f)
        assertEquals(1f, s[10 * 100 + 50], 0f)
        assertEquals(0f, s[20 * 100 + 50], 0f)
    }

    @Test
    fun boxCoversFacesWithMarginAndStrokes() {
        val face = SynthFaces.face(scale = 0.5f)
        val box = MakeupBake.box(listOf(face), emptyList(), 1000, 1000)!!
        assertTrue(box[0] < face.left && box[2] > face.right && box[1] < face.top && box[3] > face.bottom)
        val stroke = MakeupStroke(width = 0.02f, points = listOf(0.05f, 0.9f, 0.1f, 0.95f))
        val both = MakeupBake.box(listOf(face), listOf(stroke), 1000, 1000)!!
        assertEquals(0.03f, both[0], 1e-4f)
        assertEquals(0.97f, both[3], 1e-4f)
    }

    @Test
    fun bakeIsNullWithoutMakeupAndSizedByTheBox() {
        val face = SynthFaces.face(scale = 0.5f)
        assertNull(MakeupBake.bake(listOf(face), listOf(FaceEdit(index = 0)), emptyList(), 1000, 1000))
        assertNull(MakeupBake.bake(emptyList(), emptyList(), listOf(MakeupStroke(pen = "eraser", points = listOf(0.5f, 0.5f))), 1000, 1000))
        val lips = FaceEdit(index = 0, makeup = Makeup(lips = MakeupItem(amount = 0.8f)))
        val r = MakeupBake.bake(listOf(face), listOf(lips), emptyList(), 4000, 4000)
        assertNotNull(r!!)
        assertTrue(maxOf(r.width, r.height) <= MakeupBake.MAX_SIDE)
        assertEquals(r.width * r.height * 4, r.tint.size)
        // Grid pixels are square in source pixels.
        assertEquals((r.right - r.left) / r.width, (r.bottom - r.top) / r.height, 2e-3f)
    }
}
