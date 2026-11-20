package app.lumen.editor.engine

import app.lumen.editor.model.FaceEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeautyLookTest {
    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    @Test fun clampRepairsRangesAndNan() {
        val c = BeautyLook.clamp(
            FaceEdit(index = 3, smooth = 2f, even = -1f, tone = -5f, eyeBright = Float.NaN, darkCircles = 9f, teeth = Float.POSITIVE_INFINITY, slim = 4f, nose = Float.NaN, auto = 3f),
        )
        assertEquals(3, c.index)
        assertEquals(1f, c.smooth, 0f)
        assertEquals(0f, c.even, 0f)
        assertEquals(-1f, c.tone, 0f)
        assertEquals(0f, c.eyeBright, 0f)
        assertEquals(1f, c.darkCircles, 0f)
        assertEquals(1f, c.teeth, 0f)
        assertEquals(1f, c.slim, 0f)
        assertEquals(0f, c.nose, 0f)
        assertEquals(1f, c.auto, 0f)
    }

    @Test fun clampKeepsGoodValues() {
        val e = FaceEdit(smooth = 0.4f, tone = -0.3f, chin = -0.5f)
        assertEquals(e, BeautyLook.clamp(e))
    }

    @Test fun identityWhenNoColourSlider() {
        assertTrue(BeautyLook.isIdentity(emptyList()))
        assertTrue(BeautyLook.isIdentity(listOf(FaceEdit(), FaceEdit(index = 1))))
        // Reshape and the auto position alone do not touch colour.
        assertTrue(BeautyLook.isIdentity(listOf(FaceEdit(slim = 0.8f, chin = -1f, auto = 0.5f))))
        assertTrue(BeautyLook.isIdentity(listOf(FaceEdit(smooth = Float.NaN))))
    }

    @Test fun notIdentityForAnyColourSlider() {
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(), FaceEdit(index = 1, smooth = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(even = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(tone = -0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(eyeBright = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(darkCircles = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(teeth = 0.1f))))
    }

    @Test fun smoothWeightFallsWithLumaStep() {
        assertEquals(1f, BeautyLook.smoothWeight(0f), 0f)
        assertTrue(BeautyLook.smoothWeight(0.05f) > BeautyLook.smoothWeight(0.1f))
        assertTrue(BeautyLook.smoothWeight(0.1f) > BeautyLook.smoothWeight(0.2f))
        assertTrue(BeautyLook.smoothWeight(0.3f) < 0.01f)
        assertEquals(BeautyLook.smoothWeight(0.1f), BeautyLook.smoothWeight(-0.1f), 0f)
    }

    @Test fun whitenLessensYellowAndKeepsLightness() {
        val yellow = floatArrayOf(0.85f, 0.78f, 0.55f)
        val out = BeautyLook.whitenTeeth(yellow[0], yellow[1], yellow[2], 1f)
        assertTrue(out[2] / out[0] > yellow[2] / yellow[0])
        assertTrue(luma(out) >= luma(yellow))
        out.forEach { assertTrue(it in 0f..1f) }
    }

    @Test fun whitenLeavesLipsAlone() {
        val lip = floatArrayOf(0.7f, 0.2f, 0.25f)
        val out = BeautyLook.whitenTeeth(lip[0], lip[1], lip[2], 1f)
        for (i in 0..2) assertEquals(lip[i], out[i], 0.01f)
    }

    @Test fun whitenAmountZeroKeepsPixel() {
        val out = BeautyLook.whitenTeeth(0.85f, 0.78f, 0.55f, 0f)
        assertEquals(0.85f, out[0], 1e-6f)
        assertEquals(0.78f, out[1], 1e-6f)
        assertEquals(0.55f, out[2], 1e-6f)
    }

    @Test fun whitenLeavesDarkPixelsAlone() {
        val out = BeautyLook.whitenTeeth(0.2f, 0.18f, 0.1f, 1f)
        assertEquals(0.2f, out[0], 0.01f)
        assertEquals(0.1f, out[2], 0.01f)
    }

    @Test fun foundationOnlyEditIsNotIdentity() {
        val m = app.lumen.editor.model.Makeup(foundation = app.lumen.editor.model.MakeupItem(amount = 0.5f))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(makeup = m))))
        assertTrue(BeautyLook.isIdentity(listOf(FaceEdit(makeup = app.lumen.editor.model.Makeup(lips = app.lumen.editor.model.MakeupItem(amount = 1f))))))
    }
}
