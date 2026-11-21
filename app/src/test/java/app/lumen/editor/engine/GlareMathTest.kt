package app.lumen.editor.engine

import app.lumen.editor.engine.ai.FaceMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlareMathTest {
    private val w = 400
    private val h = 400
    private val face = SynthFaces.face()
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Skin everywhere, white sclera inside both eye rings with a dark iris and a catch-light. */
    private fun photo(): IntArray {
        val px = IntArray(w * h) { argb(205, 160, 140) }
        for (ring in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) {
            val m = FloatArray(w * h)
            FaceMath.fillPolygon(m, w, h, FloatArray(ring.size) { face.x(ring[it]) }, FloatArray(ring.size) { face.y(ring[it]) }, 1f)
            for (i in m.indices) if (m[i] > 0f) px[i] = argb(245, 245, 245)
        }
        return px
    }

    private fun disc(px: IntArray, cx: Float, cy: Float, r: Float, c: Int) {
        for (y in 0 until h) for (x in 0 until w) {
            val dx = (x + 0.5f) / w - cx
            val dy = (y + 0.5f) / h - cy
            if (dx * dx + dy * dy <= r * r) px[y * w + x] = c
        }
    }

    @Test fun flatSkinHasNoGlare() {
        assertNull(GlareMath.hole(photo(), w, h, listOf(face)))
    }

    @Test fun brightPatchOnTheLensIsTheHole() {
        val px = photo()
        // Left eye centre (0.38, 0.42); a white glare blob on the lens below and outside the eye.
        disc(px, 0.35f, 0.465f, 0.012f, argb(252, 252, 250))
        val hole = GlareMath.hole(px, w, h, listOf(face))!!
        assertEquals(255.toByte(), hole[(0.465f * h).toInt() * w + (0.35f * w).toInt()])
        // Grown a little past the blob.
        assertEquals(255.toByte(), hole[(0.465f * h).toInt() * w + ((0.35f + 0.013f) * w).toInt()])
    }

    @Test fun eyeOpeningExcluded() {
        val px = photo()
        disc(px, 0.35f, 0.465f, 0.012f, argb(252, 252, 250))
        val hole = GlareMath.hole(px, w, h, listOf(face))!!
        // Sclera (bright, grey) of both eyes is never repainted.
        assertEquals(0.toByte(), hole[(0.42f * h).toInt() * w + (0.38f * w).toInt()])
        assertEquals(0.toByte(), hole[(0.42f * h).toInt() * w + (0.62f * w).toInt()])
    }

    @Test fun brightOutsideTheLensAndColouredBrightIgnored() {
        val px = photo()
        disc(px, 0.5f, 0.15f, 0.02f, argb(252, 252, 252)) // forehead
        disc(px, 0.35f, 0.465f, 0.012f, argb(255, 220, 40)) // saturated yellow on the lens
        assertNull(GlareMath.hole(px, w, h, listOf(face)))
    }

    @Test fun smallFacesSkipped() {
        val px = photo()
        disc(px, 0.35f, 0.465f, 0.012f, argb(252, 252, 250))
        val tiny = SynthFaces.face()
        val small = app.lumen.editor.engine.ai.Face(tiny.points, tiny.left, tiny.top, tiny.right, tiny.bottom, tooSmall = true)
        assertNull(GlareMath.hole(px, w, h, listOf(small)))
        assertTrue(GlareMath.hole(px, w, h, emptyList()) == null)
    }
}
