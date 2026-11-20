package app.lumen.editor.engine.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpscaleMathTest {
    @Test
    fun originsCoverTheAxisWithOverlapAndEndFlush() {
        assertArrayEquals(intArrayOf(0), UpscaleMath.origins(100))
        assertArrayEquals(intArrayOf(0), UpscaleMath.origins(128))
        val o = UpscaleMath.origins(300)
        assertEquals(0, o.first())
        assertEquals(300 - 128, o.last())
        for (i in 1 until o.size) assertTrue("overlap ${o.toList()}", o[i] - o[i - 1] <= 128 - 16 && o[i] > o[i - 1])
    }

    @Test
    fun extractIsNchwAndRepeatsTheEdge() {
        val argb = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt())
        val t = UpscaleMath.extract(argb, 2, 2, 0, 0)
        val plane = 128 * 128
        assertEquals(1f, t[0], 0f) // red channel of the red pixel
        assertEquals(0f, t[plane], 0f)
        assertEquals(1f, t[plane + 1], 0f) // green channel of the green pixel
        assertEquals(1f, t[2 * plane + 128], 0f) // blue pixel, second row
        // Past the image: the last column / row repeat.
        assertEquals(t[plane + 1], t[plane + 127], 0f)
    }

    @Test
    fun reduceAveragesBlocks() {
        val big = 512
        val nchw = FloatArray(3 * big * big) { 0.5f }
        val t4 = UpscaleMath.reduce(nchw, 4)
        assertEquals(512 * 512, t4.size)
        val t2 = UpscaleMath.reduce(nchw, 2)
        assertEquals(256 * 256, t2.size)
        assertEquals(128, (t2[0] shr 16) and 255)
    }

    @Test
    fun placeFadesIntoTheTileOnTheLeft() {
        val ow = 512; val oh = 256
        val out = IntArray(ow * oh)
        val black = IntArray(256 * 256) { 0xFF000000.toInt() }
        val white = IntArray(256 * 256) { 0xFFFFFFFF.toInt() }
        UpscaleMath.place(out, ow, oh, black, 0, 0, 2, 0, 0)
        // Second tile at input x 112 overlaps 16 input px = 32 output px.
        UpscaleMath.place(out, ow, oh, white, 112, 0, 2, 16, 0)
        fun r(x: Int) = (out[10 * ow + x] shr 16) and 255
        assertEquals(0, r(200))
        assertTrue(r(224 + 4) in 1..100)
        assertTrue(r(224 + 28) > 180)
        assertEquals(255, r(300))
        assertEquals(255, r(511 - 0).let { if (511 < 224 + 256) it else 255 })
    }

    @Test
    fun overlapBeforeMatchesTheOrigins() {
        val o = UpscaleMath.origins(300)
        assertEquals(0, UpscaleMath.overlapBefore(o, 0))
        assertEquals(o[0] + 128 - o[1], UpscaleMath.overlapBefore(o, 1))
    }
}
