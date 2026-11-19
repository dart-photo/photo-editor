package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class HistogramTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test fun allBlack() {
        val h = Histogram.of(IntArray(10) { black })
        assertEquals(10, h.total)
        assertEquals(10, h.luma[0])
        assertEquals(10, h.r[0])
        assertEquals(1f, h.clippedShadows, 0f)
        assertEquals(0f, h.clippedHighlights, 0f)
    }

    @Test fun knownMix() {
        val red = 0xFFFF0000.toInt()
        val h = Histogram.of(intArrayOf(black, white, red, red))
        assertEquals(4, h.total)
        assertEquals(1, h.r[0]); assertEquals(3, h.r[255])
        assertEquals(3, h.g[0]); assertEquals(1, h.g[255])
        assertEquals(3, h.b[0]); assertEquals(1, h.b[255])
        assertEquals(2, h.luma[54]) // round(0.2126 * 255)
        assertEquals(1, h.luma[0]); assertEquals(1, h.luma[255])
        assertEquals(0.25f, h.clippedShadows, 1e-6f)
        assertEquals(0.25f, h.clippedHighlights, 1e-6f)
    }

    @Test fun emptyInputIsSafe() { // Review Focus 4
        val h = Histogram.of(IntArray(0))
        assertEquals(0, h.total)
        assertEquals(0f, h.clippedShadows, 0f)
        assertEquals(0f, h.clippedHighlights, 0f)
        assertEquals(256, h.luma.size)
    }

    @Test fun alphaIsIgnored() {
        val h = Histogram.of(intArrayOf(0x00FFFFFF))
        assertEquals(1, h.luma[255])
    }
}
