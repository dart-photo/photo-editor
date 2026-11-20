package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class CutoutDistanceTest {
    private fun disc(size: Int, r: Float): Mask {
        val a = ByteArray(size * size)
        val c = (size - 1) / 2f
        for (y in 0 until size) for (x in 0 until size) if (hypot(x - c, y - c) <= r) a[y * size + x] = 255.toByte()
        return Mask(size, size, a)
    }

    private fun at(d: ByteArray, size: Int, x: Int, y: Int) = d[y * size + x].toInt() and 0xFF

    @Test fun zeroInsideAndLinearOutside() {
        val size = 200
        val m = disc(size, 30f)
        val d = CutoutDistance.outside(m, 0.25f) // 255 = 50 px
        val cy = 99
        assertEquals(0, at(d, size, 99, cy))
        assertEquals(0, at(d, size, 120, cy)) // inside the disc
        // Along the row the distance to the last subject pixel (x = 129) grows by one pixel per pixel.
        val step = 255f / 50f
        for (x in listOf(135, 145, 160)) {
            assertEquals((x - 129) * step, at(d, size, x, cy).toFloat(), 1.5f)
        }
    }

    @Test fun clampsAtMaxAndEmptyMask() {
        val size = 100
        val d = CutoutDistance.outside(disc(size, 5f), 0.1f) // 10 px
        assertEquals(255, at(d, size, 95, 95))
        val empty = CutoutDistance.outside(Mask(8, 8, ByteArray(64)), 0.1f)
        assertTrue(empty.all { (it.toInt() and 0xFF) == 255 })
    }

    @Test fun thresholdIs128() {
        val a = ByteArray(25)
        a[0] = 255.toByte() // a subject elsewhere so the outside distance is finite
        a[12] = 127.toByte()
        val soft = CutoutDistance.outside(Mask(5, 5, a), 0.5f)
        assertTrue(at(soft, 5, 2, 2) > 0) // 127 is outside
        a[12] = 128.toByte()
        val hard = CutoutDistance.outside(Mask(5, 5, a), 0.5f)
        assertEquals(0, at(hard, 5, 2, 2))
    }

    @Test fun shapeOfDisc() {
        val size = 300
        val s = CutoutDistance.shape(disc(size, 80f))!!
        assertEquals(0.5f, s.cx, 0.01f)
        assertEquals(0.5f, s.cy, 0.01f)
        assertEquals(80f / size, s.radius, 0.05f * 80f / size)
        assertNull(CutoutDistance.shape(Mask(4, 4, ByteArray(16))))
    }

    @Test fun fastEnoughFor1024() {
        val m = disc(1024, 300f)
        val t = System.nanoTime()
        CutoutDistance.outside(m)
        assertTrue((System.nanoTime() - t) / 1_000_000 < 3000)
    }
}
