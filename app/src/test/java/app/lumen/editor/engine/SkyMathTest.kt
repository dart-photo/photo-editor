package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyMathTest {
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun u(b: Byte) = b.toInt() and 255

    @Test fun fitScalesLongSideTo513AndMapsToTheOutputGrid() {
        assertArrayEquals(intArrayOf(513, 257, 129, 65), SkyMath.fit(2000, 1000))
        assertArrayEquals(intArrayOf(257, 513, 65, 129), SkyMath.fit(1000, 2000))
        assertArrayEquals(intArrayOf(513, 513, 129, 129), SkyMath.fit(100, 100))
    }

    @Test fun inputIsNhwcMinusOneToOneTopLeftPaddedWithZero() {
        val argb = intArrayOf(rgb(255, 0, 128), rgb(0, 255, 0))
        val x = SkyMath.input(argb, 2, 1)
        assertEquals(513 * 513 * 3, x.size)
        assertEquals(1f, x[0], 1e-6f)
        assertEquals(-1f, x[1], 1e-6f)
        assertEquals(128 / 127.5f - 1f, x[2], 1e-6f)
        assertEquals(1f, x[4], 1e-6f) // second pixel, green
        assertEquals(0f, x[6], 0f) // padding
        assertEquals(0f, x[513 * 3], 0f) // next row
    }

    @Test fun skyProbabilityIsTheSoftmaxOfClassThree() {
        val logits = FloatArray(129 * 129 * 151)
        // Pixel (0,0): sky dominates; pixel (1,0): "other" dominates; pixel (0,1): sky and building tie.
        logits[SkyMath.SKY_CLASS] = 20f
        logits[(1) * 151 + 0] = 20f
        logits[(129) * 151 + SkyMath.SKY_CLASS] = 20f
        logits[(129) * 151 + 2] = 20f
        val p = SkyMath.skyProbability(logits, 2, 2)
        assertEquals(255, u(p[0]))
        assertEquals(0, u(p[1]))
        assertEquals(128.0, u(p[2]).toDouble(), 1.0)
        assertEquals(2, u(p[3])) // all equal: 1/151
    }

    @Test fun topConnectedDropsSkyNotTouchingTheTop() {
        val w = 10; val h = 10
        val prob = ByteArray(w * h)
        for (y in 0 until 3) for (x in 0 until w) prob[y * w + x] = 255.toByte() // real sky
        for (y in 7 until 9) for (x in 2 until 6) prob[y * w + x] = 255.toByte() // a white wall low down
        val m = assertNotNullAnd(SkyMath.topConnected(prob, w, h))
        assertEquals(255, u(m[2 * w + 5]))
        assertEquals(0, u(m[8 * w + 3]))
    }

    @Test fun softEdgeNextToKeptSkyStays() {
        val w = 4; val h = 4
        val prob = ByteArray(w * h)
        for (x in 0 until w) { prob[x] = 255.toByte(); prob[w + x] = 90.toByte() }
        val m = assertNotNullAnd(SkyMath.topConnected(prob, w, h))
        assertEquals(90, u(m[w + 1]))
    }

    @Test fun tooLittleSkyIsNoSky() {
        val w = 100; val h = 100
        val prob = ByteArray(w * h)
        prob[0] = 255.toByte() // one cell: under 2 %
        assertNull(SkyMath.topConnected(prob, w, h))
        assertNull(SkyMath.topConnected(ByteArray(w * h), w, h))
    }

    @Test fun upscaleKeepsFlatValuesAndInterpolates() {
        val m = byteArrayOf(0, 255.toByte())
        val up = SkyMath.upscale(m, 2, 1, 4, 1)
        assertEquals(0f, up[0], 1e-6f)
        assertEquals(1f, up[3], 1e-6f)
        assertTrue(up[1] > 0f && up[1] < up[2] && up[2] < 1f)
    }

    @Test fun skylineIsTheLowestRowWithRealSky() {
        val w = 100; val h = 10
        val a = ByteArray(w * h)
        for (y in 0 until 4) for (x in 0 until w) a[y * w + x] = 255.toByte()
        a[8 * w + 50] = 255.toByte() // one stray pixel does not count
        assertEquals(0.4f, SkyMath.skyline(a, w, h), 1e-6f)
        assertEquals(0f, SkyMath.skyline(ByteArray(w * h), w, h), 0f)
    }

    @Test fun placementCoversWidthTopAndSkylineAtEveryZoomAndMove() {
        val ow = 1000; val oh = 800; val skyline = 0.5f
        for (scale in floatArrayOf(1f, 2f, 4f)) for (x in floatArrayOf(-1f, 0f, 1f)) for (y in floatArrayOf(-1f, 0f, 1f)) {
            val p = SkyMath.placement(1280, 640, ow, oh, skyline, scale, x, y)
            assertTrue("left $scale $x $y", p[0] <= 0.01f)
            assertTrue("right $scale $x $y", p[2] >= ow - 0.01f)
            assertTrue("top $scale $x $y", p[1] <= 0f)
            assertTrue("skyline $scale $x $y", p[3] >= skyline * oh - 0.01f)
            assertEquals((p[2] - p[0]) / (p[3] - p[1]), 2f, 1e-3f) // aspect kept
        }
    }

    @Test fun placementYZeroSitsJustBelowTheSkylineAndOneMeetsTheTop() {
        val p0 = SkyMath.placement(1280, 640, 1000, 800, 0.5f, 1f, 0f, 0f)
        assertEquals(400f + 64f, p0[3], 0.5f)
        val p1 = SkyMath.placement(1280, 640, 1000, 800, 0.5f, 2f, 0f, 1f)
        assertEquals(0f, p1[1], 1e-3f)
    }

    @Test fun profileReadsTheHorizonThirdOrTheMask() {
        val w = 1; val h = 3
        val argb = intArrayOf(rgb(0, 0, 255), rgb(0, 0, 255), rgb(255, 128, 0))
        val p = SkyMath.profile(argb, w, h)
        assertEquals(1f, p.horizonR, 1e-6f)
        assertEquals(0f, p.horizonB, 1e-6f)
        val m = SkyMath.profile(argb, w, h, byteArrayOf(255.toByte(), 0, 0))
        assertEquals(1f, m.horizonB, 1e-6f)
        assertEquals(0.114f, m.luma, 1e-4f)
    }

    @Test fun gradeIsNeutralAtZeroMatchAndCappedAtFull() {
        val sunset = SkyMath.Profile(1f, 0.4f, 0.1f, 0.5f)
        val white = SkyMath.Profile(0.95f, 0.95f, 0.95f, 0.95f)
        val none = SkyMath.grade(sunset, white, 0f)
        assertEquals(1f, none.gr, 1e-6f); assertEquals(1f, none.gb, 1e-6f); assertEquals(1f, none.saturation, 1e-6f)
        val full = SkyMath.grade(sunset, white, 1f)
        assertTrue(full.gr > full.gb) // warmer
        for (g in floatArrayOf(full.gr, full.gg, full.gb)) assertTrue(g in 0.8f * 0.5f..1.2f * 1.12f)
    }

    @Test fun nightSkyDarkensAndDesaturatesTheForeground() {
        val night = SkyMath.Profile(0.05f, 0.07f, 0.15f, 0.06f)
        val white = SkyMath.Profile(0.95f, 0.95f, 0.95f, 0.95f)
        val g = SkyMath.grade(night, white, 1f)
        assertTrue(g.gg < 0.8f)
        assertTrue(g.saturation < 0.75f)
        // A brighter new sky lifts the ground only a little.
        val up = SkyMath.grade(white, SkyMath.Profile(0.3f, 0.3f, 0.3f, 0.3f), 1f)
        assertTrue(up.gg <= 1.12f + 1e-6f)
    }

    @Test fun composeShowsTheSkyThroughAlphaAndLeavesForegroundAtZeroMatch() {
        val w = 50; val h = 50
        val photo = IntArray(w * h) { rgb(200, 200, 200) }
        val sky = IntArray(w * h) { rgb(30, 90, 220) }
        val alpha = FloatArray(w * h) { if (it / w < 20) 1f else 0f }
        val profile = SkyMath.Profile(0.5f, 0.6f, 0.9f, 0.5f)
        val neutral = SkyMath.Grade(1f, 1f, 1f, 1f)
        val out = SkyMath.compose(photo, sky, alpha, w, h, neutral, profile, 0.4f, 0f)
        assertEquals(rgb(30, 90, 220), out[5 * w + 25])
        assertEquals(rgb(200, 200, 200), out[45 * w + 25])
        assertEquals(rgb(200, 200, 200), out[21 * w + 25]) // no haze or wrap at match 0
    }

    @Test fun composeAddsHazeBelowTheSkylineAndLightWrapAtTheEdge() {
        val w = 50; val h = 100
        val photo = IntArray(w * h) { rgb(100, 100, 100) }
        val sky = IntArray(w * h) { rgb(40, 100, 250) }
        val alpha = FloatArray(w * h) { if (it / w < 40) 1f else 0f }
        val profile = SkyMath.Profile(0.2f, 0.4f, 1f, 0.5f)
        val neutral = SkyMath.Grade(1f, 1f, 1f, 1f)
        val out = SkyMath.compose(photo, sky, alpha, w, h, neutral, profile, 0.4f, 1f)
        fun blue(c: Int) = c and 255
        assertTrue(blue(out[40 * w + 25]) > blue(out[50 * w + 25])) // edge: wrap + haze
        assertTrue(blue(out[50 * w + 25]) > 100) // haze in the band
        assertEquals(rgb(100, 100, 100), out[90 * w + 25]) // far below: untouched
    }

    @Test fun hazeHasNoStepAtTheSkyline() {
        val w = 4; val h = 200
        val photo = IntArray(w * h) { rgb(100, 100, 100) }
        val out = SkyMath.compose(photo, IntArray(w * h), FloatArray(w * h), w, h, SkyMath.Grade(1f, 1f, 1f, 1f), SkyMath.Profile(1f, 1f, 1f, 0.8f), 0.5f, 1f)
        val red = (0 until h).map { out[it * w] shr 16 and 255 }
        for (y in 1 until h) assertTrue("row $y", kotlin.math.abs(red[y] - red[y - 1]) <= 4)
        assertTrue(red[100] > red[90] && red[100] > red[110]) // peak at the skyline
        assertEquals(100, red[10])
        assertEquals(100, red[190])
    }

    @Test fun blurOfAFlatFieldIsFlat() {
        val f = FloatArray(30) { 0.7f }
        SkyMath.blur(f, 6, 5, 2).forEach { assertEquals(0.7f, it, 1e-5f) }
    }

    private fun assertNotNullAnd(b: ByteArray?): ByteArray { assertNotNull(b); return b!! }
}
