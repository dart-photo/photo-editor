package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CutoutStickerTest {
    private fun maskWithBox(w: Int, h: Int, x0: Int, y0: Int, x1: Int, y1: Int): ByteArray {
        val a = ByteArray(w * h)
        for (y in y0 until y1) for (x in x0 until x1) a[y * w + x] = 255.toByte()
        return a
    }

    @Test fun emptyMaskHasNoBounds() {
        assertNull(CutoutSticker.bounds(ByteArray(16), 4, 4))
    }

    @Test fun boundsOfSquare() {
        assertArrayEquals(intArrayOf(2, 3, 6, 7), CutoutSticker.bounds(maskWithBox(10, 10, 2, 3, 6, 7), 10, 10))
    }

    @Test fun cutSizeAlphaAndColor() {
        val w = 100
        val h = 100
        val photo = IntArray(w * h) { 0xFF336699.toInt() }
        val mask = Mask(w, h, maskWithBox(w, h, 20, 30, 60, 70))
        val (px, size) = CutoutSticker.cut(photo, w, h, mask)!!
        val sw = size[0]
        val sh = size[1]
        assertEquals(sw * sh, px.size)
        // 40x40 box plus a margin of 2 % of the box (round(0.8) = 1) on every side.
        assertEquals(42, sw)
        assertEquals(42, sh)
        assertEquals(0, px[0] ushr 24)
        val center = px[(sh / 2) * sw + sw / 2]
        assertEquals(255, center ushr 24)
        assertEquals(0x336699, center and 0xFFFFFF)
    }

    @Test fun smallerMaskKeepsBoxProportions() {
        val photo = IntArray(200 * 100) { 0xFFFFFFFF.toInt() }
        val mask = Mask(100, 50, maskWithBox(100, 50, 10, 10, 50, 30))
        val (_, size) = CutoutSticker.cut(photo, 200, 100, mask)!!
        // Box is 80x40 photo pixels, so the aspect stays 2:1 within the margin.
        assertEquals(2.0, size[0].toDouble() / size[1], 0.15)
    }

    @Test fun emptyMaskCutsNothing() {
        assertNull(CutoutSticker.cut(IntArray(16), 4, 4, Mask(4, 4, ByteArray(16))))
        assertNotNull(CutoutSticker.cut(IntArray(16), 4, 4, Mask(4, 4, maskWithBox(4, 4, 1, 1, 3, 3))))
    }
}
