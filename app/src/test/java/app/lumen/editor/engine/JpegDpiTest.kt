package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class JpegDpiTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    // SOI, APP0 JFIF 1.01 with aspect-only density (units 0, 1 × 1), then an EOI standing in for the rest.
    private val jfif = b(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0xFF, 0xD9)

    @Test
    fun patchesTheJfifDensity() {
        val out = JpegDpi.withDpi(jfif, 300)
        assertEquals(jfif.size, out.size)
        assertEquals(1, out[13].toInt())
        assertEquals(300, ((out[14].toInt() and 255) shl 8) or (out[15].toInt() and 255))
        assertEquals(300, ((out[16].toInt() and 255) shl 8) or (out[17].toInt() and 255))
        // The input is not modified.
        assertEquals(0, jfif[13].toInt())
    }

    @Test
    fun insertsAJfifSegmentWhenThereIsNone() {
        // SOI straight into an EXIF APP1 header stub.
        val exif = b(0xFF, 0xD8, 0xFF, 0xE1, 0x00, 0x02, 0xFF, 0xD9)
        val out = JpegDpi.withDpi(exif, 300)
        assertEquals(exif.size + 18, out.size)
        assertEquals(0xE0, out[3].toInt() and 255)
        assertEquals(1, out[13].toInt())
        assertEquals(300, ((out[14].toInt() and 255) shl 8) or (out[15].toInt() and 255))
        assertArrayEquals(exif.copyOfRange(2, exif.size), out.copyOfRange(20, out.size))
    }

    @Test
    fun notAJpegIsReturnedUnchanged() {
        val png = b(0x89, 0x50, 0x4E, 0x47)
        assertArrayEquals(png, JpegDpi.withDpi(png, 300))
    }
}
