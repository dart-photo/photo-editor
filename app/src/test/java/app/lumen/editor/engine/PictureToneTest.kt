package app.lumen.editor.engine

import app.lumen.editor.model.ColorMatch
import app.lumen.editor.model.ImageLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureToneTest {
    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun r(p: Int) = (p shr 16) and 255
    private fun b(p: Int) = p and 255
    private fun luma(p: Int) = 0.2126f * r(p) + 0.7152f * ((p shr 8) and 255) + 0.0722f * b(p)

    // Only the visible subject counts: the transparent cut-away must not drag the statistics toward black.
    @Test fun statsIgnoreTransparentPixels() {
        val grey = argb(255, 128, 128, 128)
        val px = IntArray(100) { if (it < 50) grey else argb(0, 0, 0, 0) }
        val s = PictureTone.opaqueStats(px, 10, 10)!!
        val solid = ColorTransfer.stats(IntArray(100) { grey }, 10, 10)
        assertEquals(solid[0], s[0], 0.5f)
        assertEquals(0f, s[3], 0.5f)
        assertNull(PictureTone.opaqueStats(IntArray(100) { argb(0, 255, 255, 255) }, 10, 10))
    }

    @Test fun regionAroundGrowsAndStaysInsideThePhoto() {
        val l = ImageLayer(id = "a", source = "s", cx = 0.5f, cy = 0.5f, scale = 0.2f)
        val r = PictureTone.around(l, imageAspect = 1f, photoW = 1000, photoH = 1000)
        // Picture is 200 × 200 px; the area around it is 1.5 × as wide on each axis.
        assertEquals(350, r[0]); assertEquals(350, r[1]); assertEquals(650, r[2]); assertEquals(650, r[3])
        val corner = PictureTone.around(l.copy(cx = 0.02f, cy = 0.98f, scale = 0.5f), 1f, 1000, 1000)
        assertTrue(corner[0] == 0 && corner[3] == 1000 && corner[2] > corner[0] && corner[3] > corner[1])
        // A turned picture covers a wider box.
        val turned = PictureTone.around(l.copy(rotation = 45f), 1f, 1000, 1000)
        assertTrue(turned[2] - turned[0] > r[2] - r[0])
    }

    @Test fun matchingMovesADarkSubjectTowardABrightBackgroundAndKeepsAlpha() {
        val dark = IntArray(64) { argb(200, 60, 50, 40) }
        val src = PictureTone.opaqueStats(dark, 8, 8)!!
        val ref = ColorTransfer.stats(IntArray(64) { argb(255, 220, 210, 200) }, 8, 8)
        val lut = PictureTone.lut(ColorMatch(src.toList(), ref.toList(), 1f), 0f, 0f)
        assertNotNull(lut)
        val out = PictureTone.apply(dark, lut!!)
        assertTrue(luma(out[0]) > luma(dark[0]) + 60f)
        assertEquals(200, out[0] ushr 24)
        // Half strength lands in between.
        val half = PictureTone.apply(dark, PictureTone.lut(ColorMatch(src.toList(), ref.toList(), 0.5f), 0f, 0f)!!)
        assertTrue(luma(half[0]) > luma(dark[0]) && luma(half[0]) < luma(out[0]))
    }

    @Test fun brightnessAndWarmthNudgeThePicture() {
        val px = IntArray(4) { argb(255, 120, 120, 120) }
        val brighter = PictureTone.apply(px, PictureTone.lut(null, 0.5f, 0f)!!)
        assertTrue(luma(brighter[0]) > 130f)
        val warmer = PictureTone.apply(px, PictureTone.lut(null, 0f, 0.8f)!!)
        assertTrue(r(warmer[0]) > b(warmer[0]) + 10)
        val cooler = PictureTone.apply(px, PictureTone.lut(null, 0f, -0.8f)!!)
        assertTrue(b(cooler[0]) > r(cooler[0]) + 10)
    }

    @Test fun nothingToDoMeansNoLut() {
        assertNull(PictureTone.lut(null, 0f, 0f))
        assertNull(PictureTone.lut(ColorMatch(strength = 1f), 0f, 0f))
        // Identity-ish LUT keeps colours (within LUT rounding).
        val px = intArrayOf(argb(255, 10, 128, 240))
        val same = PictureTone.apply(px, PictureTone.lut(null, 0.0001f, 0f)!!)
        assertTrue(kotlin.math.abs(r(same[0]) - 10) <= 3 && kotlin.math.abs(b(same[0]) - 240) <= 3)
    }
}
