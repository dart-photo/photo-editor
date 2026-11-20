package app.lumen.editor.ui.editor.tools

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.CropState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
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
}
