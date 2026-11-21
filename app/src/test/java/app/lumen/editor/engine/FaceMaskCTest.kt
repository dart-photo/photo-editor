package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** maskC (13 B3–B5): R = creases (tear trough, neck lines, chin fold), G = eye bags, B = fill light, A unused. */
class FaceMaskCTest {
    private val w = 400
    private val h = 400

    // SynthFaces at scale 1: eyes at v 0.42 (x 0.38 / 0.62, inner corners 0.42 / 0.58), lower lid ~0.435, nose tip v 0.55, lips 0.7, chin 0.9.
    private val face = SynthFaces.face()
    // A smaller face higher up, so there is neck below the chin: chin at v 0.64, face width 0.36.
    private val small = SynthFaces.face(cy = 0.4f, scale = 0.6f)

    private fun bake(e: FaceEdit, f: Face = face) = FaceMasks.bake(listOf(f), listOf(e), w, h)

    private fun at(buf: ByteArray, u: Float, v: Float, ch: Int): Int {
        val x = (u * w).toInt().coerceIn(0, w - 1)
        val y = (v * h).toInt().coerceIn(0, h - 1)
        return buf[(y * w + x) * 4 + ch].toInt() and 255
    }

    @Test fun maskCHasTheGridSizeAndIsEmptyWithoutItsSliders() {
        val c = bake(FaceEdit(index = 0, smooth = 1f, wrinkles = 1f, eyeBright = 1f)).third
        assertEquals(w * h * 4, c.size)
        assertTrue(c.all { it == 0.toByte() })
    }

    @Test fun eyeBagsSitUnderTheEyesNotOnThem() {
        val c = bake(FaceEdit(index = 0, eyeBags = 1f)).third
        assertTrue(at(c, 0.38f, 0.465f, 1) > 120)
        assertTrue(at(c, 0.62f, 0.465f, 1) > 120)
        assertTrue(at(c, 0.38f, 0.42f, 1) < 20)
        assertEquals(0, at(c, 0.5f, 0.7f, 1))
        assertEquals(0, at(c, 0.05f, 0.47f, 1))
        // Only G.
        assertEquals(0, at(c, 0.38f, 0.465f, 0))
        assertEquals(0, at(c, 0.38f, 0.465f, 2))
        assertEquals(0, at(c, 0.38f, 0.465f, 3))
    }

    @Test fun eyeBagsScaleWithTheSlider() {
        val half = at(bake(FaceEdit(index = 0, eyeBags = 0.5f)).third, 0.38f, 0.465f, 1)
        val full = at(bake(FaceEdit(index = 0, eyeBags = 1f)).third, 0.38f, 0.465f, 1)
        assertTrue("$half vs $full", half in 1 until full)
    }

    @Test fun tearTroughRunsDownFromTheInnerCorner() {
        val c = bake(FaceEdit(index = 0, tearTrough = 1f)).third
        // Segment (0.42, 0.44) -> (0.38, 0.471); its middle is lit, the brow and cheek are not.
        assertTrue(at(c, 0.40f, 0.456f, 0) > 60)
        assertTrue(at(c, 0.60f, 0.456f, 0) > 60)
        assertEquals(0, at(c, 0.40f, 0.38f, 0))
        assertEquals(0, at(c, 0.30f, 0.60f, 0))
        assertEquals(0, at(c, 0.40f, 0.456f, 1))
    }

    @Test fun neckLinesSitBelowTheChinOffTheFace() {
        val c = bake(FaceEdit(index = 0, neckLines = 1f), small).third
        assertTrue(at(c, 0.5f, 0.75f, 0) > 150)
        assertEquals(0, at(c, 0.5f, 0.5f, 0))
        assertEquals(0, at(c, 0.5f, 0.6f, 0))
        assertEquals(0, at(c, 0.5f, 0.95f, 0))
        assertEquals(0, at(c, 0.15f, 0.75f, 0))
    }

    @Test fun doubleChinFoldHugsTheLowerJawOutsideTheFace() {
        val c = bake(FaceEdit(index = 0, doubleChin = 1f), small).third
        // Chin 0.64; the fold band runs to 0.12 face widths (0.043) below it.
        assertTrue(at(c, 0.5f, 0.655f, 0) > 60)
        assertEquals(0, at(c, 0.5f, 0.55f, 0))
        assertEquals(0, at(c, 0.5f, 0.75f, 0))
    }

    @Test fun cheeksLightTheApplesOnly() {
        val c = bake(FaceEdit(index = 0, cheeks = 1f)).third
        assertTrue(at(c, 0.37f, 0.54f, 2) > 100)
        assertTrue(at(c, 0.63f, 0.54f, 2) > 100)
        assertTrue(at(c, 0.38f, 0.42f, 2) < 10)
        assertEquals(0, at(c, 0.5f, 0.25f, 2))
        assertEquals(0, at(c, 0.05f, 0.05f, 2))
        assertEquals(0, at(c, 0.37f, 0.54f, 0))
    }

    @Test fun foreheadFillAndPlumpAndLiftLightTheirOwnAreas() {
        val fore = bake(FaceEdit(index = 0, foreheadFill = 1f)).third
        assertTrue(at(fore, 0.5f, 0.21f, 2) > 80)
        assertEquals(0, at(fore, 0.37f, 0.6f, 2))
        val plump = bake(FaceEdit(index = 0, plump = 1f)).third
        // Temple (−0.206, −0.227) and hollow (−0.229, 0.066) offsets from the centre.
        assertTrue(at(plump, 0.30f, 0.28f, 2) > 40)
        assertTrue(at(plump, 0.28f, 0.565f, 2) > 40)
        assertEquals(0, at(plump, 0.5f, 0.21f, 2))
        val lift = bake(FaceEdit(index = 0, lift = 1f)).third
        assertTrue(at(lift, 0.27f, 0.50f, 2) > 30)
        assertEquals(0, at(lift, 0.5f, 0.8f, 2))
    }

    @Test fun maleModeSmoothsTheBeardAreaLess() {
        val female = bake(FaceEdit(index = 0, smooth = 1f)).first
        val male = bake(FaceEdit(index = 0, smooth = 1f, male = true)).first
        assertTrue(at(female, 0.5f, 0.8f, 0) > 200)
        assertTrue(at(male, 0.5f, 0.8f, 0) in 50..110)
        // Cheeks above the nose tip keep full smoothing.
        assertTrue(at(male, 0.35f, 0.48f, 0) > 200)
        // Other channels unchanged.
        val fa = bake(FaceEdit(index = 0, even = 1f)).first
        val ma = bake(FaceEdit(index = 0, even = 1f, male = true)).first
        assertTrue(fa.contentEquals(ma))
    }

    @Test fun newSlidersLeaveMasksAAndBUntouched() {
        val base = FaceEdit(index = 0, smooth = 0.7f, even = 0.4f, tone = 0.3f, eyeBright = 0.5f, darkCircles = 0.6f, wrinkles = 0.5f)
        val plain = bake(base)
        val more = bake(base.copy(eyeBags = 1f, tearTrough = 1f, neckLines = 1f, plump = 1f, lift = 1f, cheeks = 1f, foreheadFill = 1f, doubleChin = 1f, symmetry = 1f))
        assertTrue(plain.first.contentEquals(more.first))
        assertTrue(plain.second.contentEquals(more.second))
        // Alpha stays free.
        for (i in 3 until more.third.size step 4) assertEquals(0, more.third[i].toInt())
    }

    @Test fun twoFacesKeepTheirOwnMaskC() {
        val a = SynthFaces.face(cx = 0.25f, scale = 0.45f)
        val b = SynthFaces.face(cx = 0.75f, scale = 0.45f)
        val c = FaceMasks.bake(listOf(a, b), listOf(FaceEdit(index = 0, cheeks = 1f), FaceEdit(index = 1)), w, h).third
        assertTrue(at(c, a.x(50), a.y(50) - 0.01f, 2) > 60)
        assertEquals(0, at(c, b.x(50), b.y(50) - 0.01f, 2))
    }
}
