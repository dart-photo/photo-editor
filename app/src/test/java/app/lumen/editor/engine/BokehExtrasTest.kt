package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BokehExtrasTest {
    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun dark(w: Int, h: Int) = IntArray(w * h) { gray(20) }

    @Test
    fun detectsIsolatedPointLightsAtTheirPosition() {
        val w = 100; val h = 80
        val px = dark(w, h)
        for (dy in -1..1) for (dx in -1..1) px[(20 + dy) * w + 30 + dx] = gray(250)
        px[60 * w + 70] = (0xFF shl 24) or (255 shl 16) or (200 shl 8) or 120
        val lights = BokehExtras.detectLights(px, w, h)
        assertEquals(2, lights.size / BokehExtras.STRIDE)
        val us = (0 until 2).map { lights[it * BokehExtras.STRIDE] to lights[it * BokehExtras.STRIDE + 1] }
        assertTrue(us.any { kotlin.math.abs(it.first - 30.5f / w) < 0.02f && kotlin.math.abs(it.second - 20.5f / h) < 0.02f })
        assertTrue(us.any { kotlin.math.abs(it.first - 70.5f / w) < 0.02f && kotlin.math.abs(it.second - 60.5f / h) < 0.02f })
    }

    @Test
    fun ignoresBrightAreasThatAreNotPoints() {
        val w = 100; val h = 80
        // A bright sky band: bright but no brighter than its surroundings.
        val px = IntArray(w * h) { if (it / w < 40) gray(240) else gray(30) }
        assertEquals(0, BokehExtras.detectLights(px, w, h).size)
    }

    @Test
    fun keepsAtMostMaxLightsAndSeparatesNeighbours() {
        val w = 200; val h = 200
        val px = dark(w, h)
        for (y in 5 until h step 10) for (x in 5 until w step 10) px[y * w + x] = gray(255)
        val lights = BokehExtras.detectLights(px, w, h, max = 16)
        assertEquals(16, lights.size / BokehExtras.STRIDE)
        // A two-pixel blob is one light, not two.
        val px2 = dark(50, 50); px2[25 * 50 + 25] = gray(255); px2[25 * 50 + 26] = gray(255)
        assertEquals(1, BokehExtras.detectLights(px2, 50, 50).size / BokehExtras.STRIDE)
    }

    @Test
    fun pullPushFillsTheSubjectFromItsSurroundings() {
        val w = 64; val h = 64
        // Left half red, right half blue; a white subject square in the middle.
        val px = IntArray(w * h) { val x = it % w; if (x < 32) (0xFF shl 24) or (255 shl 16) else (0xFF shl 24) or 255 }
        val subject = ByteArray(w * h)
        for (y in 20 until 44) for (x in 20 until 44) { px[y * w + x] = gray(255); subject[y * w + x] = 255.toByte() }
        val fill = BokehExtras.pullPushFill(px, w, h, subject)!!
        val left = fill[32 * w + 22]
        val right = fill[32 * w + 41]
        // No white left inside; each side takes the colour around it.
        assertTrue((left shr 16 and 255) > 150 && (left and 255) < 100)
        assertTrue((right and 255) > 150 && (right shr 16 and 255) < 100)
        // Known pixels far from the subject are unchanged.
        assertEquals(px[2 * w + 2], fill[2 * w + 2])
    }

    @Test
    fun pullPushWithoutSubjectIsNull() {
        assertNull(BokehExtras.pullPushFill(dark(8, 8), 8, 8, null))
        assertNull(BokehExtras.pullPushFill(dark(8, 8), 8, 8, ByteArray(64)))
    }

    @Test
    fun attachDepthReadsTheFieldRedChannel() {
        val w = 4; val h = 4
        val rgba = ByteArray(w * h * 4)
        for (i in 0 until w * h) rgba[i * 4] = (if (i % w >= 2) 200 else 50).toByte()
        val field = BokehField(w, h, rgba, 0.5f)
        val lights = floatArrayOf(0.9f, 0.5f, 1f, 1f, 1f, 1f, 0.1f, 0.5f, 1f, 1f, 1f, 1f)
        val out = BokehExtras.attachDepth(lights, field)
        assertEquals(200f / 255f, out[5], 0.02f)
        assertEquals(50f / 255f, out[BokehExtras.STRIDE + 5], 0.02f)
    }
}
