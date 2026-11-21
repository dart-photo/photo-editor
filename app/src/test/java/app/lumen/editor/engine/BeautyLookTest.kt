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
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(wrinkles = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(smileLines = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(mouthLines = 0.1f))))
        assertFalse(BeautyLook.isIdentity(listOf(FaceEdit(texture = 0.1f))))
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

    @Test fun clampRepairsLineAndTextureFields() {
        val c = BeautyLook.clamp(FaceEdit(wrinkles = 3f, smileLines = Float.NaN, mouthLines = -1f, texture = 0.4f))
        assertEquals(1f, c.wrinkles, 0f)
        assertEquals(0f, c.smileLines, 0f)
        assertEquals(0f, c.mouthLines, 0f)
        assertEquals(0.4f, c.texture, 0f)
    }

    @Test fun darkCreaseIsLiftedKeepingColour() {
        val c = floatArrayOf(0.5f, 0.4f, 0.3f)
        val low = floatArrayOf(0.7f, 0.6f, 0.5f)
        val mid = floatArrayOf(0.55f, 0.45f, 0.35f)
        val out = BeautyLook.smoothLines(c, low, mid, 1f)
        assertTrue(luma(out) > luma(c) + 0.1f)
        assertEquals(c[0] - c[1], out[0] - out[1], 1e-5f)
        assertEquals(c[1] - c[2], out[1] - out[2], 1e-5f)
    }

    @Test fun brightRidgeBarelyMoves() {
        val c = floatArrayOf(0.5f, 0.4f, 0.3f)
        val low = floatArrayOf(0.5f, 0.4f, 0.3f)
        val bright = floatArrayOf(0.65f, 0.55f, 0.45f)
        val dark = floatArrayOf(0.35f, 0.25f, 0.15f)
        val ridge = BeautyLook.smoothLines(c, low, bright, 1f)
        val crease = BeautyLook.smoothLines(c, low, dark, 1f)
        assertTrue(luma(ridge) < luma(c))
        assertEquals(0.3f, (luma(c) - luma(ridge)) / (luma(crease) - luma(c)), 1e-4f)
    }

    @Test fun linesWeightZeroKeepsPixel() {
        val c = floatArrayOf(0.5f, 0.4f, 0.3f)
        val out = BeautyLook.smoothLines(c, floatArrayOf(0.7f, 0.7f, 0.7f), floatArrayOf(0.2f, 0.2f, 0.2f), 0f)
        for (i in 0..2) assertEquals(c[i], out[i], 1e-6f)
    }

    @Test fun textureGivesBackDetail() {
        val c0 = floatArrayOf(0.6f, 0.5f, 0.4f)
        val smoothed = floatArrayOf(0.5f, 0.45f, 0.4f)
        val fine = floatArrayOf(0.55f, 0.5f, 0.4f)
        val out = BeautyLook.addTexture(smoothed, c0, fine, 1f)
        assertEquals(0.53f, out[0], 1e-5f)
        assertEquals(0.45f, out[1], 1e-5f)
        assertEquals(0.4f, out[2], 1e-5f)
        val none = BeautyLook.addTexture(smoothed, c0, fine, 0f)
        for (i in 0..2) assertEquals(smoothed[i], none[i], 1e-6f)
        val half = BeautyLook.addTexture(smoothed, c0, fine, 0.5f)
        assertEquals(0.515f, half[0], 1e-5f)
    }

    // Batch 24 (B3–B8).

    @Test fun clampRepairsTheBatch24Sliders() {
        val c = BeautyLook.clamp(
            FaceEdit(eyeBags = 2f, tearTrough = -1f, neckLines = Float.NaN, plump = 3f, lift = -0.5f, cheeks = Float.NaN, foreheadFill = 1.5f, doubleChin = -2f, symmetry = 9f),
        )
        assertEquals(1f, c.eyeBags, 0f)
        assertEquals(0f, c.tearTrough, 0f)
        assertEquals(0f, c.neckLines, 0f)
        assertEquals(1f, c.plump, 0f)
        assertEquals(0f, c.lift, 0f)
        assertEquals(0f, c.cheeks, 0f)
        assertEquals(1f, c.foreheadFill, 0f)
        assertEquals(0f, c.doubleChin, 0f)
        assertEquals(1f, c.symmetry, 0f)
    }

    @Test fun maskCSlidersAreNotIdentityButSymmetryAloneIs() {
        val on = listOf(
            FaceEdit(eyeBags = 0.5f), FaceEdit(tearTrough = 0.5f), FaceEdit(neckLines = 0.5f), FaceEdit(plump = 0.5f),
            FaceEdit(lift = 0.5f), FaceEdit(cheeks = 0.5f), FaceEdit(foreheadFill = 0.5f), FaceEdit(doubleChin = 0.5f),
        )
        for (e in on) assertFalse(e.toString(), BeautyLook.isIdentity(listOf(e)))
        assertTrue(BeautyLook.isIdentity(listOf(FaceEdit(symmetry = 1f, male = true))))
    }

    @Test fun fillLightIsSoftLightThatBrightensMidtonesOnly() {
        val grey = floatArrayOf(0.5f, 0.5f, 0.5f)
        val none = BeautyLook.fillLight(grey, 0f)
        for (i in 0..2) assertEquals(0.5f, none[i], 1e-6f)
        // b = 0.65: (1 - 1.3) * 0.25 + 1.3 * 0.5 = 0.575.
        assertEquals(0.575f, BeautyLook.fillLight(grey, 1f)[0], 1e-5f)
        val ends = BeautyLook.fillLight(floatArrayOf(0f, 1f, 0.2f), 1f)
        assertEquals(0f, ends[0], 1e-6f)
        assertEquals(1f, ends[1], 1e-6f)
        assertTrue(ends[2] > 0.2f && ends[2] < 0.3f)
        assertEquals(0.5f, BeautyLook.fillLight(grey, Float.NaN)[0], 1e-6f)
    }

    @Test fun maleModeKeepsOnlyFoundationContourAndBrows() {
        val item = app.lumen.editor.model.MakeupItem(amount = 0.6f)
        val m = app.lumen.editor.model.Makeup(
            look = "natural", lookLevel = 0.8f, foundation = item, lips = item, blush = item, contour = item, brows = item, liner = item,
            moles = listOf(app.lumen.editor.model.MakeupMole(0f, 0f)),
        )
        assertEquals(m, BeautyLook.visibleMakeup(FaceEdit(makeup = m)))
        val male = BeautyLook.visibleMakeup(FaceEdit(male = true, makeup = m))
        assertEquals(app.lumen.editor.model.Makeup(foundation = item, contour = item, brows = item), male)
    }

    @Test fun neutralCoversEveryFaceSlider() {
        assertTrue(BeautyLook.isNeutral(FaceEdit(index = 2, male = true)))
        val on = listOf(
            FaceEdit(slim = 0.1f), FaceEdit(hairline = -0.2f), FaceEdit(symmetry = 0.3f), FaceEdit(doubleChin = 0.2f),
            FaceEdit(eyeBags = 0.2f), FaceEdit(smooth = 0.1f), FaceEdit(plump = 0.4f),
        )
        for (e in on) assertFalse(e.toString(), BeautyLook.isNeutral(e))
        assertTrue(BeautyLook.hasReshape(FaceEdit(symmetry = 0.3f)))
        assertFalse(BeautyLook.hasReshape(FaceEdit(eyeBags = 1f, neckLines = 1f, tearTrough = 1f)))
    }
}
