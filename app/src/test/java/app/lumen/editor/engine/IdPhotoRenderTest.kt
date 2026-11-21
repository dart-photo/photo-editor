package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdPhotoRenderTest {
    private val identity = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)
    private val bg = 0xFF2F6FC6.toInt()

    private fun disc(w: Int, h: Int, r: Float): ByteArray = ByteArray(w * h) { i ->
        val dx = i % w - w / 2f + 0.5f
        val dy = i / w - h / 2f + 0.5f
        if (dx * dx + dy * dy <= r * r) 255.toByte() else 0
    }

    @Test
    fun matteFeathersInward() {
        val w = 200
        val src = disc(w, w, 60f)
        // A soft edge too: the original ramp must never be exceeded.
        for (i in src.indices) if (src[i].toInt() == 0 && i % w in 30..40) src[i] = 120.toByte()
        val m = IdPhotoRender.insetMatte(src, w, w)
        for (i in src.indices) {
            val o = src[i].toInt() and 255
            val v = m[i].toInt() and 255
            assertTrue("pixel $i: $v > $o", v <= o)
        }
        // The middle stays solid.
        assertEquals(255, m[(w / 2) * w + w / 2].toInt() and 255)
        // Just inside the edge it is already softened.
        val edge = (w / 2) * w + (w / 2 + 59)
        assertTrue((m[edge].toInt() and 255) < 255)
    }

    @Test
    fun identityWithSolidMatteKeepsTheSource() {
        val src = IntArray(16) { 0xFF000000.toInt() or (it * 10) }
        val out = IdPhotoRender.compose(src, 4, 4, ByteArray(16) { 255.toByte() }, 4, 4, identity, 4, 4, bg)
        for (i in src.indices) assertEquals(src[i], out[i])
    }

    @Test
    fun emptyMatteGivesTheBackground() {
        val src = IntArray(16) { 0xFF102030.toInt() }
        val out = IdPhotoRender.compose(src, 4, 4, ByteArray(16), 4, 4, identity, 4, 4, bg)
        for (p in out) assertEquals(bg, p)
    }

    @Test
    fun outsideSourceIsBackground() {
        // Move the photo 10 px down: the top rows have no photo above them and must be filled with the background.
        val src = IntArray(20 * 20) { 0xFF000000.toInt() }
        val down = floatArrayOf(1f, 0f, 0f, 0f, 1f, 10f)
        val out = IdPhotoRender.compose(src, 20, 20, ByteArray(400) { 255.toByte() }, 20, 20, down, 20, 20, bg)
        for (x in 0 until 20) {
            assertEquals(bg, out[3 * 20 + x])
            assertEquals(0xFF000000.toInt(), out[15 * 20 + x])
        }
        for (p in out) assertEquals(0xFF, p ushr 24)
    }

    @Test
    fun matteOnACoarserGridIsSampledInSourceUv() {
        // Left half of the person, matte at half resolution.
        val src = IntArray(8 * 8) { 0xFF000000.toInt() }
        val matte = ByteArray(4 * 4) { if (it % 4 < 2) 255.toByte() else 0 }
        val out = IdPhotoRender.compose(src, 8, 8, matte, 4, 4, identity, 8, 8, bg)
        assertEquals(0xFF000000.toInt(), out[4 * 8 + 1])
        assertEquals(bg, out[4 * 8 + 6])
    }

    @Test
    fun scaleTwoSamplesTheMatchingSourcePixel() {
        // Source: left half red, right half green. Scale 2 about the origin: output x 0..7 shows source x 0..3 (red).
        val src = IntArray(8 * 8) { if (it % 8 < 4) 0xFFFF0000.toInt() else 0xFF00FF00.toInt() }
        val zoom = floatArrayOf(2f, 0f, 0f, 0f, 2f, 0f)
        val out = IdPhotoRender.compose(src, 8, 8, ByteArray(64) { 255.toByte() }, 8, 8, zoom, 8, 8, bg)
        assertEquals(0xFFFF0000.toInt(), out[2 * 8 + 3])
    }
}
