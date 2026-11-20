package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.FaceEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class FaceMasksTest {
    private val w = 200
    private val h = 200

    /** Puts [indices] on an ellipse; ring position i sits at angle start + i * dir * 360 / n degrees (image y points down). */
    private fun ring(p: FloatArray, indices: IntArray, cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, dir: Float) {
        for ((i, idx) in indices.withIndex()) {
            val a = (startDeg + dir * i * 360f / indices.size) * PI / 180.0
            p[idx * 2] = (cx + rx * cos(a)).toFloat()
            p[idx * 2 + 1] = (cy + ry * sin(a)).toFloat()
        }
    }

    /** A face centred at (cx, 0.5): oval 0.3 x 0.4, eyes at +-0.12 / 0.42, lips at 0.7; every other point at the centre. */
    private fun synthFace(cx: Float = 0.5f): Face {
        val p = FloatArray(Face.COUNT * 2)
        for (i in 0 until Face.COUNT) { p[i * 2] = cx; p[i * 2 + 1] = 0.5f }
        ring(p, FaceMath.OVAL, cx, 0.5f, 0.3f, 0.4f, -90f, 1f)
        ring(p, FaceMath.EYE_L, cx - 0.12f, 0.42f, 0.04f, 0.015f, 180f, -1f)
        ring(p, FaceMath.EYE_R, cx + 0.12f, 0.42f, 0.04f, 0.015f, 0f, 1f)
        ring(p, FaceMath.LIPS_OUTER, cx, 0.7f, 0.08f, 0.03f, 180f, -1f)
        ring(p, FaceMath.LIPS_INNER, cx, 0.7f, 0.05f, 0.01f, 180f, -1f)
        // Brows: two thin arcs above each eye, outer to inner like the real index lists.
        val brows = listOf(FaceMath.BROW_L to -0.12f, FaceMath.BROW_R to 0.12f)
        for ((list, dx) in brows) {
            val half = list.size / 2
            for (i in 0 until half) {
                val t = (i / (half - 1f) - 0.5f) * 0.08f
                val x = cx + dx + (if (dx < 0) t else -t)
                p[list[i] * 2] = x; p[list[i] * 2 + 1] = 0.33f
                p[list[half + i] * 2] = x; p[list[half + i] * 2 + 1] = 0.32f
            }
        }
        p[33 * 2] = cx - 0.16f; p[33 * 2 + 1] = 0.42f
        p[263 * 2] = cx + 0.16f; p[263 * 2 + 1] = 0.42f
        p[152 * 2] = cx; p[152 * 2 + 1] = 0.9f
        p[10 * 2] = cx; p[10 * 2 + 1] = 0.1f
        return Face(p, cx - 0.3f, 0.1f, cx + 0.3f, 0.9f)
    }

    private fun at(buf: ByteArray, u: Float, v: Float, ch: Int): Int {
        val x = (u * w).toInt().coerceIn(0, w - 1)
        val y = (v * h).toInt().coerceIn(0, h - 1)
        return buf[(y * w + x) * 4 + ch].toInt() and 255
    }

    @Test
    fun smoothCoversCheeksButNotEyesOrBackground() {
        val (a, _) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 0, smooth = 1f)), w, h)
        assertEquals(w * h * 4, a.size)
        assertTrue(at(a, 0.35f, 0.55f, 0) > 200)
        assertTrue(at(a, 0.62f, 0.55f, 0) > 200)
        assertTrue(at(a, 0.5f, 0.2f, 0) > 200)
        assertTrue(at(a, 0.38f, 0.42f, 0) < 10)
        assertTrue(at(a, 0.62f, 0.42f, 0) < 10)
        assertEquals(0, at(a, 0.5f, 0.7f, 0))
        assertEquals(0, at(a, 0.03f, 0.03f, 0))
        // Nothing else was asked for.
        assertEquals(0, at(a, 0.35f, 0.55f, 1))
        assertEquals(0, at(a, 0.35f, 0.55f, 3))
    }

    @Test
    fun eyeBrightLightsTheEyesAndTeethTheMouth() {
        val (_, b) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 0, eyeBright = 1f, teeth = 1f)), w, h)
        assertTrue(at(b, 0.38f, 0.42f, 0) > 200)
        assertTrue(at(b, 0.62f, 0.42f, 0) > 200)
        assertEquals(0, at(b, 0.35f, 0.55f, 0))
        assertTrue(at(b, 0.5f, 0.7f, 1) > 120)
        assertEquals(0, at(b, 0.38f, 0.42f, 1))
        // Texture and lines are off unless asked for.
        assertEquals(0, at(b, 0.35f, 0.55f, 2))
        assertEquals(0, at(b, 0.35f, 0.55f, 3))
    }

    @Test
    fun darkCirclesSitBelowTheEyes() {
        val (a, _) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 0, darkCircles = 1f)), w, h)
        // Eye height is ~0.03, so the band centre is ~0.9 * 0.03 below the lid; the eye centre itself stays clear.
        assertTrue(at(a, 0.38f, 0.46f, 3) > 150)
        assertTrue(at(a, 0.38f, 0.30f, 3) < 20)
        assertEquals(0, at(a, 0.03f, 0.46f, 3))
    }

    @Test
    fun toneMapsToBytesAndIsNeutralOutsideTheFace() {
        val (a, _) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 0, tone = 1f)), w, h)
        assertTrue(at(a, 0.35f, 0.55f, 2) > 240)
        assertEquals(128, at(a, 0.03f, 0.03f, 2))
        val (neg, _) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 0, tone = -1f)), w, h)
        assertTrue(at(neg, 0.35f, 0.55f, 2) < 15)
    }

    @Test
    fun twoFacesOnlyTheEditedOneChanges() {
        // Review Focus 2: face 1 has no smoothing, so its cheeks stay clear.
        val faces = listOf(synthFace(0.28f), synthFace(0.74f))
        val edits = listOf(FaceEdit(index = 0, smooth = 1f), FaceEdit(index = 1))
        val (a, _) = FaceMasks.bake(faces, edits, w, h)
        assertTrue(at(a, 0.28f, 0.55f, 0) > 200)
        assertEquals(0, at(a, 0.74f, 0.55f, 0))
        // Tone stays neutral on the unedited face.
        assertEquals(128, at(a, 0.74f, 0.55f, 2))
    }

    @Test
    fun twoFacesKeepTheirOwnToneAndValues() {
        val faces = listOf(synthFace(0.28f), synthFace(0.74f))
        val edits = listOf(FaceEdit(index = 0, tone = 1f, smooth = 0.5f), FaceEdit(index = 1, tone = -1f, smooth = 1f))
        val (a, _) = FaceMasks.bake(faces, edits, w, h)
        assertTrue(at(a, 0.28f, 0.55f, 2) > 240)
        assertTrue(at(a, 0.74f, 0.55f, 2) < 15)
        assertTrue(kotlin.math.abs(at(a, 0.28f, 0.55f, 0) - 128) <= 3)
        assertTrue(at(a, 0.74f, 0.55f, 0) > 240)
    }

    @Test
    fun noEditsOrTooSmallGivesEmptyMasks() {
        val (a, b) = FaceMasks.bake(listOf(synthFace()), emptyList(), w, h)
        assertTrue(a.indices.all { i -> if (i % 4 == 2) (a[i].toInt() and 255) == 128 else a[i] == 0.toByte() })
        assertTrue(b.all { it == 0.toByte() })
        val tiny = synthFace().let { Face(it.points, it.left, it.top, it.right, it.bottom, tooSmall = true) }
        val (a2, b2) = FaceMasks.bake(listOf(tiny), listOf(FaceEdit(index = 0, smooth = 1f, teeth = 1f)), w, h)
        assertTrue(a2.indices.all { i -> if (i % 4 == 2) (a2[i].toInt() and 255) == 128 else a2[i] == 0.toByte() })
        assertTrue(b2.all { it == 0.toByte() })
    }

    @Test
    fun editForAnotherIndexIsIgnored() {
        val (a, _) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 3, smooth = 1f)), w, h)
        assertEquals(0, at(a, 0.35f, 0.55f, 0))
    }

    @Test
    fun foundationAloneRaisesSmoothAndEvenOnTheCheek() {
        val m = app.lumen.editor.model.Makeup(foundation = app.lumen.editor.model.MakeupItem(amount = 1f))
        val (a, _) = FaceMasks.bake(listOf(synthFace()), listOf(FaceEdit(index = 0, makeup = m)), w, h)
        assertTrue(at(a, 0.35f, 0.55f, 0) in 120..135)
        assertTrue(at(a, 0.35f, 0.55f, 1) > 140)
    }

    // Faces from the shared fixture: oval 0.3 x 0.4, eyes at v 0.42, lips at v 0.7, nose wings at (+-0.04, 0.54), mouth corners (+-0.08, 0.7).
    private val face = SynthFaces.face()

    private fun bakeB(e: FaceEdit) = FaceMasks.bake(listOf(face), listOf(e), w, h).second

    @Test
    fun smileLinesCoverTheBandFromNoseWingToMouthCorner() {
        val b = bakeB(FaceEdit(index = 0, smileLines = 1f))
        assertTrue(at(b, 0.44f, 0.62f, 3) > 120)
        assertTrue(at(b, 0.56f, 0.62f, 3) > 120)
        assertEquals(0, at(b, 0.5f, 0.7f, 3))
        assertEquals(0, at(b, 0.37f, 0.56f, 3))
        assertEquals(0, at(b, 0.5f, 0.3f, 3))
    }

    @Test
    fun mouthLinesFormARingAroundTheLipsNotOnThem() {
        val b = bakeB(FaceEdit(index = 0, mouthLines = 1f))
        assertTrue(at(b, 0.5f, 0.637f, 3) > 100)
        assertTrue(at(b, 0.5f, 0.763f, 3) > 100)
        assertEquals(0, at(b, 0.5f, 0.7f, 3))
        assertEquals(0, at(b, 0.5f, 0.86f, 3))
        assertEquals(0, at(b, 0.5f, 0.45f, 3))
    }

    @Test
    fun wrinklesCoverForeheadCrowsFeetAndUnderEye() {
        val b = bakeB(FaceEdit(index = 0, wrinkles = 1f))
        assertTrue(at(b, 0.5f, 0.23f, 3) > 100)
        assertTrue(at(b, 0.316f, 0.42f, 3) > 100)
        assertTrue(at(b, 0.684f, 0.42f, 3) > 100)
        assertTrue(at(b, 0.38f, 0.46f, 3) > 100)
        assertEquals(0, at(b, 0.5f, 0.7f, 3))
        assertEquals(0, at(b, 0.37f, 0.56f, 3))
        assertEquals(0, at(b, 0.5f, 0.02f, 3))
    }

    @Test
    fun lineSlidersScaleTheirBand() {
        val half = bakeB(FaceEdit(index = 0, smileLines = 0.5f))
        val full = bakeB(FaceEdit(index = 0, smileLines = 1f))
        assertTrue(at(half, 0.44f, 0.62f, 3) in 1 until at(full, 0.44f, 0.62f, 3))
    }

    @Test
    fun textureAppearsOnSkinOnly() {
        val b = bakeB(FaceEdit(index = 0, texture = 1f))
        assertTrue(at(b, 0.35f, 0.56f, 2) > 200)
        assertTrue(at(b, 0.38f, 0.42f, 2) < 10)
        assertEquals(0, at(b, 0.03f, 0.03f, 2))
        assertEquals(0, at(b, 0.35f, 0.56f, 3))
        assertTrue(at(bakeB(FaceEdit(index = 0, texture = 0.5f)), 0.35f, 0.56f, 2) in 100..155)
    }

    @Test
    fun newSlidersLeaveTheOtherChannelsUntouched() {
        val base = FaceEdit(index = 0, smooth = 0.7f, even = 0.4f, tone = 0.3f, eyeBright = 0.5f, darkCircles = 0.6f, teeth = 0.5f)
        val plain = FaceMasks.bake(listOf(face), listOf(base), w, h)
        val more = FaceMasks.bake(listOf(face), listOf(base.copy(wrinkles = 1f, smileLines = 1f, mouthLines = 1f, texture = 1f)), w, h)
        assertTrue(plain.first.contentEquals(more.first))
        for (i in plain.second.indices) if (i % 4 == 0 || i % 4 == 1) assertEquals(plain.second[i], more.second[i])
    }
}
