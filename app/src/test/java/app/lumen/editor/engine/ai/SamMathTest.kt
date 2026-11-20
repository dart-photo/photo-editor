package app.lumen.editor.engine.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SamMathTest {
    @Test fun scaleLandscapePortraitSmall() {
        assertEquals(1024f / 4000f, SamMath.resizeScale(4000, 3000), 1e-6f)
        assertEquals(1024f / 4000f, SamMath.resizeScale(3000, 4000), 1e-6f)
        assertEquals(4f, SamMath.resizeScale(256, 100), 1e-6f)
        assertEquals(1f, SamMath.resizeScale(1024, 500), 1e-6f)
    }

    @Test fun resizedSizeKeepsAspectAndLongSide1024() {
        assertEquals(1024 to 768, SamMath.resizedSize(4000, 3000))
        assertEquals(768 to 1024, SamMath.resizedSize(3000, 4000))
        assertEquals(1024 to 400, SamMath.resizedSize(256, 100))
        assertEquals(1024 to 1024, SamMath.resizedSize(1024, 1024))
    }

    @Test fun inputImageIsHwcRgb0to255() {
        // 2x1 image: left red, right blue; enlarged to 1024x512 -> first pixel red, last blue
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val (data, w, h) = SamMath.inputImage(intArrayOf(red, blue), 2, 1)
        assertEquals(1024, w)
        assertEquals(512, h)
        assertEquals(w * h * 3, data.size)
        assertArrayEquals(floatArrayOf(255f, 0f, 0f), data.copyOfRange(0, 3), 1e-3f)
        val last = (w * h - 1) * 3
        assertArrayEquals(floatArrayOf(0f, 0f, 255f), data.copyOfRange(last, last + 3), 1e-3f)
    }

    @Test fun inputImageChannelIndexAtPixel() {
        // 1024x2 (long side already 1024): one pixel at x=5,y=1 with distinct channels
        val px = IntArray(1024 * 2) { 0xFF000000.toInt() }
        px[1 * 1024 + 5] = (0xFF shl 24) or (10 shl 16) or (20 shl 8) or 30
        val (data, w, h) = SamMath.inputImage(px, 1024, 2)
        assertEquals(1024, w)
        assertEquals(2, h)
        val i = (1 * w + 5) * 3
        assertArrayEquals(floatArrayOf(10f, 20f, 30f), data.copyOfRange(i, i + 3), 1e-3f)
    }

    @Test fun inputImageDownscaleAveragesArea() {
        // 2048x2 of alternating 0/255 gray columns averages to ~127.5 at half size
        val px = IntArray(2048 * 2) {
            val v = if (it % 2 == 0) 0 else 255
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val (data, w, h) = SamMath.inputImage(px, 2048, 2)
        assertEquals(1024, w)
        assertEquals(1, h)
        assertEquals(127.5f, data[0], 0.6f)
        assertEquals(127.5f, data[(w - 1) * 3], 0.6f)
    }

    @Test fun promptsScaleAndPadding() {
        // 2000x1000 photo, scale 0.512: centre keep point then a remove point at the far corner
        val (coords, labels) = SamMath.prompts(listOf(0.5f, 0.5f, 1f, 1f, 1f, 0f), 2000, 1000, 0.512f)
        assertArrayEquals(floatArrayOf(512f, 256f, 1024f, 512f, 0f, 0f), coords, 1e-3f)
        assertArrayEquals(floatArrayOf(1f, 0f, -1f), labels, 0f)
    }

    @Test fun promptsEmptyIsOnlyPadding() {
        val (coords, labels) = SamMath.prompts(emptyList(), 100, 100, 1f)
        assertArrayEquals(floatArrayOf(0f, 0f), coords, 0f)
        assertArrayEquals(floatArrayOf(-1f), labels, 0f)
    }

    @Test fun promptsDropMalformedTriples() {
        val nan = Float.NaN
        val pts = listOf(0.2f, 0.2f, 1f, nan, 0.5f, 1f, 0.4f, 0.4f, 3f, 0.6f, 0.6f, 0f, 0.9f, 0.9f)
        val (coords, labels) = SamMath.prompts(pts, 1000, 1000, 1f)
        // kept: the first triple and (0.6, 0.6, 0); NaN, label 3 and the trailing partial triple are dropped
        assertArrayEquals(floatArrayOf(200f, 200f, 600f, 600f, 0f, 0f), coords, 1e-3f)
        assertArrayEquals(floatArrayOf(1f, 0f, -1f), labels, 0f)
    }

    @Test fun promptsClampOutsideUv() {
        val (coords, _) = SamMath.prompts(listOf(-0.5f, 1.5f, 1f), 100, 200, 1f)
        assertArrayEquals(floatArrayOf(0f, 200f, 0f, 0f), coords, 1e-3f)
    }

    @Test fun maskThresholdsLogits() {
        val m = SamMath.maskFrom(floatArrayOf(5f, -5f, 0.5f, -0.5f), 4, 1)
        assertEquals(4, m.width)
        assertEquals(1, m.height)
        assertEquals(255, m.alpha[0].toInt() and 255)
        assertEquals(0, m.alpha[1].toInt() and 255)
        val soft = m.alpha[2].toInt() and 255
        assertTrue("soft edge on the selected side: $soft", soft in 129..254)
        val softOut = m.alpha[3].toInt() and 255
        assertTrue("soft edge on the outside: $softOut", softOut in 1..127)
    }

    @Test fun maskDownscalesToMaxSide() {
        val w = 40
        val h = 20
        val logits = FloatArray(w * h) { if (it % w < 20) 9f else -9f }
        val m = SamMath.maskFrom(logits, w, h, maxSide = 10)
        assertEquals(10, m.width)
        assertEquals(5, m.height)
        assertEquals(255, m.alpha[0].toInt() and 255)
        assertEquals(0, m.alpha[9].toInt() and 255)
    }

    @Test fun maskKeepsSizeWhenSmall() {
        val m = SamMath.maskFrom(FloatArray(6) { 1f }, 3, 2, maxSide = 1024)
        assertEquals(3, m.width)
        assertEquals(2, m.height)
    }

    @Test
    fun lowResMaskMapsThePaddedFrameBackOntoThePhoto() {
        // A 512×256 photo fills the top 1024×512 of the padded frame, i.e. the top 128 rows of the 256 grid.
        val low = FloatArray(256 * 256) { -10f }
        // A blob in the 256 grid around (64, 32) = 1024 frame (256, 128) = photo (128, 64).
        for (y in 28..36) for (x in 60..68) low[y * 256 + x] = 10f
        val m = SamMath.maskFromLowRes(low, 512, 256)
        assertEquals(512, m.width)
        assertEquals(256, m.height)
        fun at(x: Int, y: Int) = m.alpha[y * 512 + x].toInt() and 255
        assertEquals(255, at(128, 64))
        assertEquals(0, at(128, 160))
        assertEquals(0, at(300, 64))
    }

    @Test
    fun lowResMaskIgnoresThePaddingAndCapsTheSize() {
        val low = FloatArray(256 * 256) { -10f }
        // Selected only in the padding below a landscape photo: nothing may show on the photo.
        for (y in 200..255) for (x in 0..255) low[y * 256 + x] = 10f
        val m = SamMath.maskFromLowRes(low, 2048, 1024)
        assertEquals(1024, m.width)
        assertEquals(512, m.height)
        assertEquals(0, m.alpha.count { (it.toInt() and 255) > 127 })
    }
}
