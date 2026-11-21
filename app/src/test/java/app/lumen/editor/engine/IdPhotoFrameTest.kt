package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class IdPhotoFrameTest {
    // Synthetic face at scale 0.5 on a 1000 px square: forehead 10 at y 300, chin at 700 (L = 400), eyes at y 460.
    private val face = SynthFaces.face(scale = 0.5f)
    // The synthetic eyes sit lower in the head than real ones (0.56 vs ~0.5 of crown to chin), so a lower eye line keeps
    // the crown clear of the top margin and the eye line exact.
    private val spec = IdPhotoSpecs.byId("vn_3x4")!!.copy(eyeLine = 0.5f)

    /** Person mask on a 500 × 500 grid (half the source) that is solid from source row [top] down. */
    private fun maskFromRow(top: Int): Mask {
        val a = ByteArray(500 * 500)
        for (y in 0 until 500) for (x in 0 until 500) if (y * 2 >= top) a[y * 500 + x] = 255.toByte()
        return Mask(500, 500, a)
    }

    @Test
    fun uprightFaceHasNoRollAndEstimatedCrown() {
        val h = IdPhotoFrame.measure(face, 1000, 1000, null)
        assertEquals(0f, h.rollDeg, 1e-3f)
        assertEquals(440f, h.eyeLx, 0.5f)
        assertEquals(560f, h.eyeRx, 0.5f)
        assertEquals(460f, h.eyeLy, 0.5f)
        assertEquals(700f, h.chinY, 0.5f)
        // 0.35 × L above the forehead landmark.
        assertEquals(300f - 0.35f * 400f, h.crownY, 0.5f)
        assertEquals(500f, h.crownX, 0.5f)
    }

    @Test
    fun crownFollowsTheHairInTheMask() {
        assertEquals(100f, IdPhotoFrame.measure(face, 1000, 1000, maskFromRow(100)).crownY, 2.5f)
    }

    @Test
    fun crownFromMaskIsClampedToSaneHeadShapes() {
        // Solid to the top of the picture: at most 0.6 L above the forehead.
        assertEquals(300f - 0.6f * 400f, IdPhotoFrame.measure(face, 1000, 1000, maskFromRow(0)).crownY, 0.5f)
        // Hair ends right at the forehead: at least 0.15 L above it.
        assertEquals(300f - 0.15f * 400f, IdPhotoFrame.measure(face, 1000, 1000, maskFromRow(290)).crownY, 0.5f)
        // Mask empty at the forehead (mask failed): fall back to the estimate.
        assertEquals(300f - 0.35f * 400f, IdPhotoFrame.measure(face, 1000, 1000, maskFromRow(900)).crownY, 0.5f)
    }

    @Test
    fun nonSquareSourceKeepsAspect() {
        val h = IdPhotoFrame.measure(face, 600, 1000, null)
        // Eyes 0.24 × 0.5 of the width apart, forehead to chin 0.4 of the height.
        assertEquals(72f, h.eyeRx - h.eyeLx, 0.5f)
        assertEquals(400f, h.chinY - h.foreY, 0.5f)
    }

    @Test
    fun headFillsTargetShareWithEyesOnTheEyeLine() {
        val h = IdPhotoFrame.measure(face, 1000, 1000, null)
        val f = IdPhotoFrame.frame(h, spec)
        assertEquals(spec.headTarget, f.headShare, 1e-3f)
        val l = IdPhotoFrame.map(f.transform, h.eyeLx, h.eyeLy)
        val r = IdPhotoFrame.map(f.transform, h.eyeRx, h.eyeRy)
        assertEquals(spec.widthPx / 2f, (l[0] + r[0]) / 2f, 0.5f)
        assertEquals(spec.eyeLine * spec.heightPx, l[1], 0.5f)
        assertEquals(spec.headTarget * spec.heightPx, f.chinY - f.crownY, 0.5f)
    }

    @Test
    fun levelsRolledEyes() {
        val tilted = SynthFaces.face(scale = 0.5f, angleDeg = 12f)
        val h = IdPhotoFrame.measure(tilted, 1000, 1000, null)
        assertEquals(12f, h.rollDeg, 0.05f)
        val f = IdPhotoFrame.frame(h, spec)
        val l = IdPhotoFrame.map(f.transform, h.eyeLx, h.eyeLy)
        val r = IdPhotoFrame.map(f.transform, h.eyeRx, h.eyeRy)
        assertEquals(l[1], r[1], 0.5f)
        // The chin ends up straight below the eye midpoint.
        val chin = IdPhotoFrame.map(f.transform, h.chinX, h.chinY)
        assertEquals((l[0] + r[0]) / 2f, chin[0], 0.5f)
        assertEquals(spec.headTarget, f.headShare, 1e-3f)
    }

    @Test
    fun crownIsPulledInsideWhenTheEyeLineWouldCutIt() {
        // An eye line very high up would push the crown out of the frame; the frame shifts down to a 3 % margin.
        val high = spec.copy(eyeLine = 0.2f)
        val f = IdPhotoFrame.frame(IdPhotoFrame.measure(face, 1000, 1000, null), high)
        assertEquals(0.03f * high.heightPx, f.crownY, 0.5f)
    }

    @Test
    fun nudgesChangeSizeAndHeight() {
        val h = IdPhotoFrame.measure(face, 1000, 1000, null)
        val base = IdPhotoFrame.frame(h, spec)
        val bigger = IdPhotoFrame.frame(h, spec, sizeAdjust = 0.1f)
        assertEquals(base.headShare * 1.1f, bigger.headShare, 1e-3f)
        val lower = IdPhotoFrame.frame(h, spec, heightAdjust = 0.05f)
        assertEquals(base.crownY + 0.05f * spec.heightPx, lower.crownY, 0.5f)
        // Out-of-range nudges are clamped (±20 % size).
        assertEquals(base.headShare * 1.2f, IdPhotoFrame.frame(h, spec, sizeAdjust = 5f).headShare, 1e-3f)
    }

    @Test
    fun invertUndoesMap() {
        val h = IdPhotoFrame.measure(SynthFaces.face(scale = 0.4f, angleDeg = -7f), 800, 1200, null)
        val t = IdPhotoFrame.frame(h, spec).transform
        val inv = IdPhotoFrame.invert(t)
        val p = IdPhotoFrame.map(t, 123f, 456f)
        val back = IdPhotoFrame.map(inv, p[0], p[1])
        assertArrayEquals(floatArrayOf(123f, 456f), back, 1e-2f)
        // Uniform scale: lengths grow by the same factor in every direction.
        val a = IdPhotoFrame.map(t, 0f, 0f)
        val b = IdPhotoFrame.map(t, 100f, 0f)
        val c = IdPhotoFrame.map(t, 0f, 100f)
        assert(abs(hypot(b[0] - a[0], b[1] - a[1]) - hypot(c[0] - a[0], c[1] - a[1])) < 1e-2f)
    }
}
