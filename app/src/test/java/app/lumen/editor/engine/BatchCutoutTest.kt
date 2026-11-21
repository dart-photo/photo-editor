package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchCutoutTest {
    private val blue = 0xFF0000FF.toInt()

    @Test fun transparentKeepsColourWithMaskAlpha() {
        val px = IntArray(4) { blue }
        val m = Mask(2, 2, byteArrayOf(255.toByte(), 0, 128.toByte(), 255.toByte()))
        val out = BatchCutout.apply(px, 2, 2, m, 0)
        assertEquals(blue, out[0])
        assertEquals(0, out[1] ushr 24)
        assertEquals(128, out[2] ushr 24)
        assertEquals(0x0000FF, out[2] and 0xFFFFFF)
    }

    @Test fun colourBackgroundIsOpaqueAndBlends() {
        val px = IntArray(4) { blue }
        val m = Mask(2, 2, byteArrayOf(255.toByte(), 0, 128.toByte(), 255.toByte()))
        val out = BatchCutout.apply(px, 2, 2, m, 0xFFFFFFFF)
        assertEquals(blue, out[0])
        assertEquals(0xFFFFFFFF.toInt(), out[1])
        val half = out[2]
        assertEquals(255, half ushr 24)
        assertEquals(127f, ((half shr 16) and 255).toFloat(), 1f)
        assertEquals(255, half and 255)
    }

    @Test fun smallerMaskIsResampledToThePhoto() {
        val px = IntArray(16) { blue }
        // Left column subject, right column background, on a 2×2 grid for a 4×4 photo.
        val m = Mask(2, 2, byteArrayOf(255.toByte(), 0, 255.toByte(), 0))
        val out = BatchCutout.apply(px, 4, 4, m, 0)
        assertEquals(255, out[0] ushr 24)
        assertEquals(0, out[3] ushr 24)
        assertEquals(out.size, 16)
    }
}
