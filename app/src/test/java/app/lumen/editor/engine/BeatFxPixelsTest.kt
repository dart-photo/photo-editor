package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class BeatFxPixelsTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun noFxLeavesPixelsAlone() {
        val px = IntArray(8) { argb(it * 10, 50, 200 - it) }
        val copy = px.copyOf()
        BeatFxPixels.apply(px, 4, 2, BeatFx())
        assertArrayEquals(copy, px)
    }

    @Test fun rgbSplitMovesRedAndBlueApart() {
        // One row, 10 wide: a single bright column at x = 5.
        val w = 10
        val px = IntArray(w) { if (it == 5) argb(255, 255, 255) else argb(0, 0, 0) }
        BeatFxPixels.apply(px, w, 1, BeatFx(rgbSplit = 0.2f)) // 2 px
        // Red comes from x + 2 (so it shows at x = 3), blue from x - 2 (x = 7), green stays at 5.
        assertEquals(255, px[3] shr 16 and 0xFF)
        assertEquals(255, px[5] shr 8 and 0xFF)
        assertEquals(255, px[7] and 0xFF)
        assertEquals(0, px[5] shr 16 and 0xFF)
        assertEquals(0xFF, px[0] ushr 24)
    }

    @Test fun flashBlendsTowardWhite() {
        val px = intArrayOf(argb(0, 100, 200))
        BeatFxPixels.apply(px, 1, 1, BeatFx(flash = 0.5f))
        assertEquals(128, px[0] shr 16 and 0xFF)
        assertEquals(178, px[0] shr 8 and 0xFF)
        assertEquals(228, px[0] and 0xFF)
    }
}
