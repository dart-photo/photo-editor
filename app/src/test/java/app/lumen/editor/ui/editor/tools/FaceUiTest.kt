package app.lumen.editor.ui.editor.tools

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.CropState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupMole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceUiTest {
    private fun face(l: Float, t: Float, r: Float, b: Float) = Face(FloatArray(478 * 2), l, t, r, b)

    @Test fun autoBeautyZeroIsAllZero() {
        val e = autoBeauty(FaceEdit(index = 3, smooth = 0.9f, slim = -0.5f), 0f)
        assertEquals(FaceEdit(index = 3), e)
    }

    @Test fun autoBeautyOneUsesTheCoefficients() {
        val e = autoBeauty(FaceEdit(index = 2), 1f)
        assertEquals(2, e.index)
        assertEquals(1f, e.auto, 0f)
        assertEquals(0.6f, e.smooth, 1e-6f)
        assertEquals(0.35f, e.even, 1e-6f)
        assertEquals(0.35f, e.eyeBright, 1e-6f)
        assertEquals(0.5f, e.darkCircles, 1e-6f)
        assertEquals(0.3f, e.teeth, 1e-6f)
        assertEquals(0.25f, e.slim, 1e-6f)
        assertEquals(0.2f, e.eyeSize, 1e-6f)
        assertEquals(0f, e.tone, 0f)
        assertEquals(0f, e.nose, 0f)
    }

    @Test fun autoBeautyScalesWithLevelAndClamps() {
        assertEquals(0.3f, autoBeauty(FaceEdit(), 0.5f).smooth, 1e-6f)
        assertEquals(0.6f, autoBeauty(FaceEdit(), 7f).smooth, 1e-6f)
        assertEquals(0f, autoBeauty(FaceEdit(), Float.NaN).smooth, 0f)
    }

    @Test fun autoBeautyKeepsMakeup() {
        val mk = Makeup(lips = MakeupItem(amount = 0.5f), look = "sweet")
        assertEquals(mk, autoBeauty(FaceEdit(index = 1, makeup = mk), 0.7f).makeup)
        assertEquals(mk, autoBeauty(FaceEdit(index = 1, makeup = mk), 0f).makeup)
    }

    @Test fun autoBeautyKeepsHairline() {
        assertEquals(0.6f, autoBeauty(FaceEdit(index = 1, hairline = 0.6f), 0.7f).hairline, 0f)
        assertEquals(-0.3f, autoBeauty(FaceEdit(index = 1, hairline = -0.3f), 0f).hairline, 0f)
    }

    @Test fun applyToAllKeepsEachTargetsMakeup() {
        val a = Makeup(lips = MakeupItem(amount = 0.2f))
        val b = Makeup(blush = MakeupItem(amount = 0.9f))
        val edits = listOf(FaceEdit(index = 0, makeup = a), FaceEdit(index = 1, makeup = b), FaceEdit(index = 2))
        val out = applyToAll(edits, FaceEdit(index = 0, smooth = 0.5f, makeup = Makeup(lips = MakeupItem(amount = 1f))))
        assertEquals(listOf(a, b, Makeup()), out.map { it.makeup })
        assertTrue(out.all { it.smooth == 0.5f })
    }

    @Test fun applyToAllKeepsIndex() {
        val edits = listOf(FaceEdit(index = 0), FaceEdit(index = 1, jaw = 0.4f), FaceEdit(index = 2))
        val out = applyToAll(edits, FaceEdit(index = 1, smooth = 0.7f, chin = -0.2f))
        assertEquals(listOf(0, 1, 2), out.map { it.index })
        assertTrue(out.all { it.smooth == 0.7f && it.chin == -0.2f && it.jaw == 0f })
    }

    @Test fun withEditReplacesAndAdds() {
        val edits = listOf(FaceEdit(index = 0), FaceEdit(index = 1))
        val a = withEdit(edits, 1) { it.copy(nose = 0.5f) }
        assertEquals(0f, a[0].nose, 0f)
        assertEquals(0.5f, a[1].nose, 0f)
        val b = withEdit(edits, 4) { it.copy(mouth = 0.3f) }
        assertEquals(3, b.size)
        assertEquals(4, b[2].index)
        assertEquals(0.3f, b[2].mouth, 0f)
    }

    @Test fun faceAtPicksSmallerBoxWhenOverlapping() {
        val faces = listOf(face(0.1f, 0.1f, 0.9f, 0.9f), face(0.4f, 0.4f, 0.6f, 0.6f))
        assertEquals(1, faceAt(faces, 0.5f, 0.5f))
        assertEquals(0, faceAt(faces, 0.2f, 0.2f))
        assertNull(faceAt(faces, 0.95f, 0.5f))
        assertNull(faceAt(emptyList(), 0.5f, 0.5f))
    }

    @Test fun coverPoseIdentityCrop() {
        val p = coverPose(face(0.25f, 0.25f, 0.75f, 0.75f), 1000, 1000, CropState())
        assertEquals(0.5f, p.cx, 1e-4f)
        assertEquals(0.5f, p.cy, 1e-4f)
        assertEquals(0.5f, p.widthFraction, 1e-4f)
        assertEquals(1f, p.aspect, 1e-4f)
    }

    @Test fun coverPoseLandscapeAspect() {
        // 400x200 px face box in a 1000x500 photo: width fraction 0.4, aspect 2.
        val p = coverPose(face(0.3f, 0.3f, 0.7f, 0.7f), 1000, 500, CropState())
        assertEquals(0.4f, p.widthFraction, 1e-4f)
        assertEquals(2f, p.aspect, 1e-3f)
    }

    @Test fun coverPoseSwapsAspectOnQuarterTurn() {
        val p = coverPose(face(0.3f, 0.3f, 0.7f, 0.7f), 1000, 500, CropState(quarterTurns = 1))
        assertEquals(0.5f, p.aspect, 1e-3f)
    }

    @Test fun coverStrokeCoversTheBox() {
        val f = face(0.2f, 0.3f, 0.8f, 0.6f)
        val s = coverStroke(f, 1000, 1000)
        assertTrue(s.width in 0.002f..0.3f)
        assertTrue(s.points.size >= 4 && s.points.size % 2 == 0)
        val xs = s.points.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = s.points.filterIndexed { i, _ -> i % 2 == 1 }
        val r = s.width / 2f
        // The round dots at the extreme points must reach the box edges.
        assertTrue(xs.min() - r <= 0.2f + 1e-4f && xs.max() + r >= 0.8f - 1e-4f)
        assertTrue(ys.min() - r <= 0.3f + 1e-4f && ys.max() + r >= 0.6f - 1e-4f)
        // Rows are no further apart than the dot diameter, so no gap is left between them.
        val rows = ys.distinct().sorted()
        assertTrue(rows.zipWithNext().all { (a, b) -> b - a <= s.width + 1e-4f })
    }

    @Test fun coverStrokeHugeFaceStaysWithinMaxWidth() {
        val s = coverStroke(face(0f, 0f, 1f, 1f), 1000, 1000)
        assertEquals(0.3f, s.width, 1e-6f)
    }

    @Test fun autoBeautySetsLinesAndKeepsTexture() {
        val e = autoBeauty(FaceEdit(index = 1, texture = 0.4f, mouthLines = 0.9f), 1f)
        assertEquals(0.3f, e.smileLines, 1e-6f)
        assertEquals(0.2f, e.wrinkles, 1e-6f)
        assertEquals(0.4f, e.texture, 0f)
        assertEquals(0f, e.mouthLines, 0f)
        val off = autoBeauty(FaceEdit(smileLines = 0.5f, wrinkles = 0.5f), 0f)
        assertEquals(0f, off.smileLines, 0f)
        assertEquals(0f, off.wrinkles, 0f)
    }

    private val base = FaceEdit(
        index = 2,
        slim = 0.4f,
        hairline = 0.3f,
        smooth = 0.1f,
        makeup = Makeup(lips = MakeupItem(amount = 0.7f, style = "x")),
    )

    @Test fun everyPresetChangesSomethingAndKeepsTheRest() {
        assertEquals(6, SKIN_PRESETS.size)
        for (p in SKIN_PRESETS) {
            val out = skinPreset(base, p.id)
            assertTrue(p.id, out != base)
            assertEquals(p.id, 2, out.index)
            assertEquals(p.id, 0.4f, out.slim, 0f)
            assertEquals(p.id, 0.3f, out.hairline, 0f)
            assertEquals(p.id, base.makeup.lips, out.makeup.lips)
        }
    }

    @Test fun presetsAreIdempotent() {
        for (p in SKIN_PRESETS) {
            val once = skinPreset(base, p.id)
            assertEquals(p.id, once, skinPreset(once, p.id))
        }
    }

    @Test fun freckleAddsExactlyOnePatch() {
        val out = skinPreset(base, "freckles")
        assertEquals(1, out.makeup.moles.count { it.kind == "freckles" })
        assertEquals(1, skinPreset(out, "freckles").makeup.moles.size)
        val withMole = base.copy(makeup = base.makeup.copy(moles = listOf(MakeupMole(0.3f, 0.7f, 0.04f, "mole"))))
        val two = skinPreset(withMole, "freckles").makeup.moles
        assertEquals(2, two.size)
        assertEquals(1, two.count { it.kind == "mole" })
    }

    @Test fun otherPresetsAddNoFreckles() {
        for (p in SKIN_PRESETS.filter { it.id != "freckles" }) {
            assertTrue(p.id, skinPreset(base, p.id).makeup.moles.isEmpty())
        }
    }

    @Test fun dewyAndGlassAddHighlightTanDarkensMilkLightens() {
        assertTrue(skinPreset(base, "dewy").makeup.highlight.amount > 0.5f)
        assertTrue(skinPreset(base, "glass").makeup.highlight.amount > 0f)
        assertTrue(skinPreset(base, "glass").smooth > skinPreset(base, "dewy").smooth)
        assertEquals(-0.6f, skinPreset(base, "tan").tone, 1e-6f)
        assertTrue(skinPreset(base, "milk").tone > 0f)
    }

    @Test fun unknownPresetIsUnchanged() {
        assertEquals(base, skinPreset(base, "nope"))
    }

    @Test fun concealIsAPointlessSourceMode() {
        assertTrue(cloneNeedsSource("clone"))
        assertTrue(cloneNeedsSource("heal"))
        assertEquals(false, cloneNeedsSource("conceal"))
    }

    // Batch 24: face-shape presets (13 B6) and male mode (13 B8).

    @Test fun faceShapeSetsOnlyTheReshapeSliders() {
        val e = FaceEdit(index = 1, smooth = 0.4f, eyeSize = 0.3f, hairline = 0.2f, mouth = -0.1f, symmetry = 0.5f)
        val v = faceShape(e, "v")
        assertEquals(0.35f, v.slim, 1e-6f)
        assertEquals(0.55f, v.jaw, 1e-6f)
        assertEquals(0.3f, v.chin, 1e-6f)
        assertEquals(0f, v.forehead, 1e-6f)
        assertEquals(0.15f, v.nose, 1e-6f)
        // Everything else stays.
        assertEquals(e.copy(slim = v.slim, jaw = v.jaw, chin = v.chin, forehead = v.forehead, nose = v.nose), v)
        assertEquals(e, faceShape(e, "nope"))
    }

    @Test fun faceShapesAreDistinctModestAndRecognised() {
        assertEquals(listOf("oval", "v", "small", "delicate", "natural"), FACE_SHAPES.map { it.id })
        assertEquals(FACE_SHAPES.size, FACE_SHAPES.map { it.label }.toSet().size)
        val looks = FACE_SHAPES.map { faceShape(FaceEdit(), it.id) }
        assertEquals(looks.size, looks.toSet().size)
        for (l in looks) for (v in listOf(l.slim, l.jaw, l.chin, l.forehead, l.nose)) assertTrue(kotlin.math.abs(v) <= 0.6f)
        for (s in FACE_SHAPES) {
            val e = faceShape(FaceEdit(), s.id)
            assertTrue(faceShapeMatches(e, s.id))
            assertTrue(FACE_SHAPES.filter { it.id != s.id }.none { faceShapeMatches(e, it.id) })
            // Editing a slider afterwards drops the highlight.
            assertTrue(!faceShapeMatches(e.copy(slim = e.slim + 0.1f), s.id))
        }
    }

    @Test fun maleAutoBeautySmoothsLessAndAddsNoMakeup() {
        val f = autoBeauty(FaceEdit(index = 2), 1f)
        val m = autoBeauty(FaceEdit(index = 2, male = true), 1f)
        assertTrue(m.male)
        assertEquals(0.3f, m.smooth, 1e-6f)
        assertTrue(m.smooth < f.smooth && m.even < f.even && m.eyeSize < f.eyeSize)
        assertEquals(0f, m.eyeSize, 0f)
        // Texture stays the user's own taste; the beard is kept by the mask instead.
        assertEquals(0.7f, autoBeauty(FaceEdit(male = true, texture = 0.7f), 1f).texture, 1e-6f)
        assertEquals(0.3f, m.eyeBags, 1e-6f)
        assertEquals(0.25f, f.eyeBags, 1e-6f)
        // Auto never adds makeup.
        assertEquals(Makeup(), m.makeup)
    }

    @Test fun autoBeautyKeepsTheManualBatch24Sliders() {
        val e = FaceEdit(male = true, tearTrough = 0.2f, neckLines = 0.3f, plump = 0.4f, lift = 0.5f, cheeks = 0.6f, foreheadFill = 0.7f, doubleChin = 0.8f, symmetry = 0.9f)
        val a = autoBeauty(e, 0.5f)
        assertEquals(e.copy(auto = a.auto, smooth = a.smooth, even = a.even, eyeBright = a.eyeBright, darkCircles = a.darkCircles, teeth = a.teeth, slim = a.slim, smileLines = a.smileLines, wrinkles = a.wrinkles, eyeBags = a.eyeBags, texture = a.texture), a)
    }

    @Test fun maleSwitchReappliesAutoAtTheSameLevel() {
        val female = autoBeauty(FaceEdit(index = 1), 0.8f)
        val male = setMale(female, true)
        assertEquals(autoBeauty(FaceEdit(index = 1, male = true), 0.8f), male)
        assertEquals(female, setMale(male, false))
        // Without auto, only the flag changes.
        assertEquals(FaceEdit(smooth = 0.9f, male = true), setMale(FaceEdit(smooth = 0.9f), true))
    }

    @Test fun applyToAllKeepsEachFacesMaleMode() {
        val out = applyToAll(listOf(FaceEdit(index = 0, male = true), FaceEdit(index = 1)), FaceEdit(smooth = 0.5f, symmetry = 0.4f))
        assertTrue(out[0].male)
        assertTrue(!out[1].male)
        assertEquals(0.4f, out[1].symmetry, 0f)
    }
}
