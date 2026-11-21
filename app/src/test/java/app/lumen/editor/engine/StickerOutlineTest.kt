package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerOutlineTest {
    private fun opaque(w: Int, h: Int) = ByteArray(w * h) { 255.toByte() }
    private fun at(o: StickerOutline.Outline, x: Int, y: Int) = o.alpha[y * o.width + x].toInt() and 255

    @Test fun zeroWidthIsNoOutline() {
        assertNull(StickerOutline.alpha(opaque(10, 10), 10, 10, 0f))
        assertNull(StickerOutline.alpha(opaque(10, 10), 10, 10, Float.NaN))
        assertNull(StickerOutline.alpha(ByteArray(0), 0, 0, 0.1f))
    }

    @Test fun padCoversTheWidth() {
        // 20 px long side × 0.25 = 5 px; pad = ceil(5.5) + 1.
        val o = StickerOutline.alpha(opaque(20, 10), 20, 10, 0.25f)!!
        assertEquals(7, o.pad)
        assertEquals(34, o.width)
        assertEquals(24, o.height)
    }

    @Test fun bandHasTheRightThicknessAndASoftOuterEdge() {
        val o = StickerOutline.alpha(opaque(20, 20), 20, 20, 0.25f)!!
        val y = o.height / 2
        val edge = o.pad // first column of the square
        assertEquals(255, at(o, edge, y))          // under the sticker
        assertEquals(255, at(o, edge - 3, y))      // inside the band
        assertEquals(255, at(o, edge - 4, y))
        assertTrue(at(o, edge - 5, y) in 100..160) // the ramp lies inside the nominal width
        assertEquals(0, at(o, edge - 6, y))        // nothing beyond it
        assertEquals(0, at(o, 0, y))
    }

    @Test fun softStickerEdgeIsCovered() {
        // A 10×10 opaque square with a 1 px ring at alpha 60 around it, in a 12×12 image.
        val w = 12
        val a = ByteArray(w * w) { i ->
            val x = i % w
            val y = i / w
            if (x in 1..10 && y in 1..10) 255.toByte() else 60.toByte()
        }
        val o = StickerOutline.alpha(a, w, w, 0.25f)!!
        assertEquals(255, at(o, o.pad, o.pad))     // the faint corner pixel
    }

    @Test fun emptyAlphaGivesEmptyOutline() {
        val o = StickerOutline.alpha(ByteArray(100), 10, 10, 0.2f)!!
        assertTrue(o.alpha.all { it.toInt() == 0 })
    }

    @Test fun gridScaleCapsTheLongSide() {
        assertEquals(1f, StickerOutline.gridScale(300, 200), 0f)
        assertEquals(0.5f, StickerOutline.gridScale(1024, 300), 1e-6f)
    }
}
