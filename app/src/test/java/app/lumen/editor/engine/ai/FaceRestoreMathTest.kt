package app.lumen.editor.engine.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FaceRestoreMathTest {
    private fun transform(m: FloatArray, pts: FloatArray) =
        FloatArray(pts.size).also { o -> for (i in 0 until pts.size / 2) FaceRestoreMath.apply(m, pts[2 * i], pts[2 * i + 1]).copyInto(o, 2 * i) }

    @Test
    fun similarityRecoversKnownTransform() {
        val a = 0.5f * cos(0.3f)
        val b = 0.5f * sin(0.3f)
        val m = floatArrayOf(a, b, 40f, -12f)
        val src = floatArrayOf(10f, 20f, 200f, 25f, 100f, 150f, 30f, 300f, 220f, 310f)
        val est = FaceRestoreMath.similarity(src, transform(m, src))
        assertArrayEquals(m, est, 1e-3f)
    }

    @Test
    fun invertUndoesTransform() {
        val m = floatArrayOf(1.7f, -0.4f, 13f, 99f)
        val q = FaceRestoreMath.apply(m, 37f, 81f)
        val p = FaceRestoreMath.apply(FaceRestoreMath.invert(m), q[0], q[1])
        assertEquals(37f, p[0], 1e-3f)
        assertEquals(81f, p[1], 1e-3f)
    }

    @Test
    fun landmarksAreInPixelsAndOrderedLeftToRight() {
        val pts = FloatArray(Face.COUNT * 2)
        fun set(i: Int, u: Float, v: Float) { pts[2 * i] = u; pts[2 * i + 1] = v }
        set(468, 0.6f, 0.4f); set(473, 0.4f, 0.4f) // iris centres, given right-first
        set(1, 0.5f, 0.5f)
        set(61, 0.55f, 0.6f); set(291, 0.45f, 0.6f)
        val l = FaceRestoreMath.landmarks5(Face(pts, 0.3f, 0.3f, 0.7f, 0.7f), 200, 100)
        assertArrayEquals(floatArrayOf(80f, 40f, 120f, 40f, 100f, 50f, 90f, 60f, 110f, 60f), l, 1e-3f)
    }

    @Test
    fun templateMapsOntoItself() {
        val m = FaceRestoreMath.similarity(FaceRestoreMath.TEMPLATE, FaceRestoreMath.TEMPLATE)
        assertArrayEquals(floatArrayOf(1f, 0f, 0f, 0f), m, 1e-4f)
    }

    @Test
    fun cropOfUniformImageIsUniformAndInRange() {
        val w = 64
        val h = 48
        val argb = IntArray(w * h) { 0xFFFF8000.toInt() }
        val m = FaceRestoreMath.similarity(floatArrayOf(10f, 10f, 30f, 10f, 20f, 20f), floatArrayOf(100f, 100f, 400f, 100f, 250f, 250f))
        val out = FaceRestoreMath.crop(argb, w, h, m)
        val plane = FaceRestoreMath.SIZE * FaceRestoreMath.SIZE
        assertEquals(3 * plane, out.size)
        assertEquals(1f, out[0], 1e-4f) // red 255
        assertEquals(128f / 127.5f - 1f, out[plane + 1000], 1e-4f) // green 128
        assertEquals(-1f, out[2 * plane + plane - 1], 1e-4f) // blue 0
    }

    @Test
    fun toRgbMapsRangeAndClamps() {
        val plane = FaceRestoreMath.SIZE * FaceRestoreMath.SIZE
        val nchw = FloatArray(3 * plane)
        nchw[0] = -1f; nchw[plane] = 1f; nchw[2 * plane] = 3f
        val rgb = FaceRestoreMath.toRgb(nchw)
        assertEquals(0f, rgb[0], 1e-3f)
        assertEquals(255f, rgb[1], 1e-3f)
        assertEquals(255f, rgb[2], 1e-3f)
    }

    @Test
    fun maskIsOneAtFaceCentreAndZeroAtCropCorner() {
        assertEquals(1f, FaceRestoreMath.maskAt(256f, 290f), 1e-4f)
        assertEquals(0f, FaceRestoreMath.maskAt(0f, 0f), 1e-6f)
        val mid = FaceRestoreMath.maskAt(256f + 226f * 0.9f, 276f)
        assertTrue(mid > 0f && mid < 1f)
    }

    @Test
    fun patchBoundsAreClampedAndNullOutside() {
        // A face 4× smaller than the template, centred near the top-left corner.
        val m = floatArrayOf(4f, 0f, 0f, 0f)
        val box = FaceRestoreMath.patchBounds(m, 1000, 800)
        assertNotNull(box)
        assertArrayEquals(intArrayOf(7, 3, 121, 135), box)
        val far = floatArrayOf(1f, 0f, 5000f, 5000f)
        assertNull(FaceRestoreMath.patchBounds(far, 100, 100))
    }

    @Test
    fun patchScaleKeepsDetailOfSmallFacesWithinLimits() {
        val small = floatArrayOf(3f, 0f, 0f, 0f)
        assertEquals(3f, FaceRestoreMath.patchScale(small, intArrayOf(0, 0, 150, 170)), 1e-5f)
        val tiny = floatArrayOf(10f, 0f, 0f, 0f)
        assertEquals(4f, FaceRestoreMath.patchScale(tiny, intArrayOf(0, 0, 50, 50)), 1e-5f)
        val big = floatArrayOf(0.2f, 0f, 0f, 0f)
        assertEquals(1f, FaceRestoreMath.patchScale(big, intArrayOf(0, 0, 1000, 1200)), 1e-5f)
        val huge = floatArrayOf(0.1f, 0f, 0f, 0f)
        assertEquals(1536f / 3000f, FaceRestoreMath.patchScale(huge, intArrayOf(0, 0, 3000, 2000)), 1e-5f)
    }

    @Test
    fun patchTakesColourFromCropAndAlphaFromMask() {
        val plane = FaceRestoreMath.SIZE * FaceRestoreMath.SIZE
        val rgb = FloatArray(3 * plane) { i -> if (i % 3 == 0) 200f else 10f }
        val m = floatArrayOf(1f, 0f, 0f, 0f) // photo pixels = crop pixels
        val box = FaceRestoreMath.patchBounds(m, 512, 512)!!
        val (pw, ph) = FaceRestoreMath.patchSize(box, 1f).let { it[0] to it[1] }
        val px = FaceRestoreMath.patch(rgb, m, box, 1f, pw, ph)
        val centre = px[(290 - box[1]) * pw + (256 - box[0])]
        assertEquals(255, centre ushr 24)
        assertEquals(200, (centre shr 16) and 255)
        assertEquals(10, centre and 255)
        assertEquals(0, px[0] ushr 24) // ellipse bounding-box corner is outside the mask
    }

    @Test
    fun eyeDistance() {
        assertEquals(5f, FaceRestoreMath.eyeDistance(floatArrayOf(0f, 0f, 3f, 4f)), 1e-6f)
    }
}
