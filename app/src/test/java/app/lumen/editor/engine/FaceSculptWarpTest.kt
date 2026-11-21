package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Warp side of 13 B4 (plump, lift, cheeks, forehead fill), B5 (double chin) and B7 (symmetry). */
class FaceSculptWarpTest {
    // Face width 0.3 (scale 0.5), centred, square image: uv is already isotropic.
    private val face = SynthFaces.face(scale = 0.5f)
    private val fw = 0.3f
    private val anchors = SculptAnchors({ face.x(it) }, { face.y(it) })

    private fun prims(e: FaceEdit, f: Face = face) = FaceWarp.primitives(listOf(f), listOf(e), 1f)
    private fun count(p: FloatArray) = p.size / FaceWarp.STRIDE

    /** [face] with landmark [i] moved by (dx, dy). */
    private fun moved(f: Face, vararg moves: Triple<Int, Float, Float>): Face {
        val p = f.points.copyOf()
        for ((i, dx, dy) in moves) { p[i * 2] += dx; p[i * 2 + 1] += dy }
        return Face(p, f.left, f.top, f.right, f.bottom)
    }

    private fun dist(a: Pair<Float, Float>, x: Float, y: Float) = hypot(a.first - x, a.second - y)

    @Test fun newSlidersAtZeroAddNothing() {
        assertEquals(0, count(prims(FaceEdit(male = true))))
    }

    @Test fun cheeksSampleNearerTheApple() {
        val p = prims(FaceEdit(cheeks = 1f))
        assertEquals(2, count(p))
        val a = anchors.apples[0]
        val s = FaceWarp.apply(p, a[0] - 0.012f, a[1], 1f)
        assertTrue("magnified: ${dist(s, a[0], a[1])}", dist(s, a[0], a[1]) < 0.012f - 0.0005f)
    }

    @Test fun plumpSamplesNearerTheTemplesAndHollows() {
        val p = prims(FaceEdit(plump = 1f))
        assertEquals(4, count(p))
        for (a in anchors.temples + anchors.hollows) {
            val s = FaceWarp.apply(p, a[0], a[1] + 0.015f, 1f)
            assertTrue(dist(s, a[0], a[1]) < 0.015f - 0.0005f)
        }
    }

    @Test fun foreheadFillSamplesNearerTheForehead() {
        val p = prims(FaceEdit(foreheadFill = 1f))
        assertEquals(1, count(p))
        val a = anchors.forehead
        val s = FaceWarp.apply(p, a[0], a[1] - 0.03f, 1f)
        assertTrue(dist(s, a[0], a[1]) < 0.03f - 0.001f)
    }

    @Test fun liftMovesCheekbonesAndEyeCornersUp() {
        val p = prims(FaceEdit(lift = 1f))
        // Content moves up, so a pixel samples from below.
        val cb = anchors.cheekbones[1]
        assertTrue(FaceWarp.apply(p, cb[0], cb[1], 1f).second > cb[1] + 0.002f)
        assertTrue(FaceWarp.apply(p, face.x(33), face.y(33), 1f).second > face.y(33) + 0.001f)
        // The nose tip stays.
        val n = FaceWarp.apply(p, face.x(1), face.y(1), 1f)
        assertEquals(face.y(1), n.second, 0.002f)
    }

    @Test fun liftFollowsATiltedFace() {
        val tilted = SynthFaces.face(scale = 0.5f, angleDeg = 90f)
        val an = SculptAnchors({ tilted.x(it) }, { tilted.y(it) })
        val cb = an.cheekbones[0]
        val s = FaceWarp.apply(prims(FaceEdit(lift = 1f), tilted), cb[0], cb[1], 1f)
        // Turned 90° clockwise: the chin points to −x, so "up the face" is +x and the sample comes from −x.
        assertTrue("along the face axis: ${s.first - cb[0]}", s.first < cb[0] - 0.002f)
        assertEquals(cb[1], s.second, 0.002f)
    }

    @Test fun doubleChinPullsTheAreaUnderTheJawUp() {
        val p = prims(FaceEdit(doubleChin = 1f))
        assertEquals(5, count(p))
        val y = face.y(152) + 0.06f * fw
        val s = FaceWarp.apply(p, face.x(152), y, 1f)
        assertTrue("samples from below: ${s.second - y}", s.second > y + 0.002f)
        assertEquals(face.x(152), s.first, 1e-4f)
    }

    @Test fun doubleChinLeavesTheCollarAlone() {
        val p = prims(FaceEdit(doubleChin = 1f))
        for (dx in listOf(-0.15f, -0.05f, 0f, 0.05f, 0.15f)) {
            val y = face.y(152) + 0.25f * fw
            val s = FaceWarp.apply(p, face.x(152) + dx, y, 1f)
            assertEquals(face.x(152) + dx, s.first, 0f)
            assertEquals(y, s.second, 0f)
        }
        // Displacement is capped at 0.03 face widths per primitive (overlaps add a little).
        var most = 0f
        for (gy in 0..60) for (gx in 0..60) {
            val u = 0.3f + 0.4f * gx / 60f
            val v = 0.5f + 0.4f * gy / 60f
            val s = FaceWarp.apply(p, u, v, 1f)
            most = maxOf(most, hypot(s.first - u, s.second - v))
        }
        assertTrue("max shift $most", most <= 0.04f * fw)
    }

    @Test fun symmetricFaceGetsNoSymmetryPrimitives() {
        assertEquals(0, count(prims(FaceEdit(symmetry = 1f))))
    }

    @Test fun symmetryMovesALopsidedMouthCornerTowardItsMirror() {
        // Left mouth corner 0.01 too high and 0.006 too far out.
        val f = moved(face, Triple(61, -0.006f, -0.01f))
        val p = prims(FaceEdit(symmetry = 1f), f)
        assertTrue(count(p) >= 2)
        // Target = mean of the corner and the mirrored right corner (axis through the pair midpoints, close to x 0.5).
        val tx = (f.x(61) + (1f - f.x(291))) / 2f
        val ty = (f.y(61) + f.y(291)) / 2f
        val gap = hypot(tx - f.x(61), ty - f.y(61))
        val s = FaceWarp.apply(p, tx, ty, 1f)
        // The pixel at the target now shows (roughly) what was at the old corner.
        assertTrue("${dist(s, f.x(61), f.y(61))} vs $gap", dist(s, f.x(61), f.y(61)) < 0.45f * gap)
        // Half strength moves about half as far.
        val half = FaceWarp.apply(prims(FaceEdit(symmetry = 0.5f), f), tx, ty, 1f)
        assertTrue(dist(half, f.x(61), f.y(61)) > dist(s, f.x(61), f.y(61)))
    }

    @Test fun symmetryCentresAnOffAxisNose() {
        val f = moved(face, Triple(1, 0.008f, 0f))
        val p = prims(FaceEdit(symmetry = 1f), f)
        val s = FaceWarp.apply(p, 0.5f, f.y(1), 1f)
        // The axis pixel now samples toward where the nose tip went.
        assertTrue("${s.first}", s.first > 0.5f + 0.004f)
    }

    @Test fun symmetryFadesOutOnATurnedHead() {
        // Nose tip 0.1 to the side: |d(1, 234) − d(1, 454)| / width = 0.67, far past the 0.25 cut-off.
        val f = moved(face, Triple(1, 0.1f, 0f), Triple(61, -0.006f, -0.01f))
        assertEquals(0, count(prims(FaceEdit(symmetry = 1f), f)))
    }

    @Test fun symmetryShiftIsCappedForWildLandmarks() {
        val f = moved(face, Triple(149, -0.08f, 0f))
        val p = prims(FaceEdit(symmetry = 1f), f)
        for (k in 0 until count(p)) {
            val o = k * FaceWarp.STRIDE
            if (p[o] == 1f) assertTrue(hypot(p[o + 4], p[o + 5]) <= 0.04f * fw + 1e-6f)
        }
    }

    private val lopsided get() = moved(face, Triple(61, -0.006f, -0.01f), Triple(1, 0.006f, 0f), Triple(234, -0.01f, 0.005f), Triple(159, 0f, -0.006f))
    private val allNew = FaceEdit(plump = 1f, lift = 1f, cheeks = 1f, foreheadFill = 1f, doubleChin = 1f, symmetry = 1f)

    /** Smallest and largest Jacobian determinant of the warp over the face area (finite differences). */
    private fun jacobianRange(p: FloatArray): Pair<Float, Float> {
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        val d = 0.001f
        for (gy in 0..90) for (gx in 0..90) {
            val u = 0.2f + 0.6f * gx / 90f
            val v = 0.2f + 0.6f * gy / 90f
            val c = FaceWarp.apply(p, u, v, 1f)
            val ex = FaceWarp.apply(p, u + d, v, 1f)
            val ey = FaceWarp.apply(p, u, v + d, 1f)
            val a = (ex.first - c.first) / d
            val b = (ey.first - c.first) / d
            val cc = (ex.second - c.second) / d
            val dd = (ey.second - c.second) / d
            val det = a * dd - b * cc
            lo = minOf(lo, det); hi = maxOf(hi, det)
        }
        return lo to hi
    }

    @Test fun everyNewSliderAtMaxStaysNatural() {
        val p = prims(allNew, lopsided)
        val (lo, hi) = jacobianRange(p)
        // Local area changes stay within about ±40 %: no tearing, no fold.
        assertTrue("min det $lo", lo > 0.6f)
        assertTrue("max det $hi", hi < 1.6f)
    }

    @Test fun newSlidersOnTopOfMaxReshapeNeverFold() {
        for (sign in listOf(1f, -1f)) {
            val e = allNew.copy(slim = sign, jaw = sign, chin = sign, forehead = sign, hairline = sign, eyeSize = sign, eyeDistance = sign, nose = sign, mouth = sign)
            val p = prims(e, lopsided)
            assertTrue(count(p) <= FaceWarp.MAX_PRIMS)
            val (lo, _) = jacobianRange(p)
            assertTrue("min det $lo", lo > 0.15f)
        }
    }

    @Test fun backgroundAwayFromTheFaceNeverMoves() {
        val e = allNew.copy(slim = 1f, jaw = 1f, chin = 1f, forehead = 1f, hairline = 1f)
        val p = prims(e, lopsided)
        val margin = 0.4f * fw
        for (gy in 0..80) for (gx in 0..80) {
            val u = gx / 80f
            val v = gy / 80f
            if (u > face.left - margin && u < face.right + margin && v > face.top - margin && v < face.bottom + margin) continue
            val s = FaceWarp.apply(p, u, v, 1f)
            assertEquals(u, s.first, 0f)
            assertEquals(v, s.second, 0f)
        }
    }

    @Test fun oneFaceWithEverythingFitsUnderTheCap() {
        assertEquals(128, FaceWarp.MAX_PRIMS)
        val e = allNew.copy(slim = 1f, jaw = 1f, chin = 1f, forehead = 1f, hairline = 1f, eyeSize = 1f, eyeDistance = 1f, nose = 1f, mouth = 1f)
        assertTrue(count(prims(e, lopsided)) < FaceWarp.MAX_PRIMS / 2 + 16)
    }

    @Test fun perPrimitiveLimitsHoldForTheNewPrimitives() {
        val p = prims(allNew, lopsided)
        for (k in 0 until count(p)) {
            val o = k * FaceWarp.STRIDE
            val r = p[o + 3]
            assertTrue(r > 0f && r.isFinite())
            if (p[o] == 0f) assertTrue(abs(p[o + 4]) <= 0.35f) else assertTrue(hypot(p[o + 4], p[o + 5]) <= 0.4f * r + 1e-6f)
        }
    }

    @Test fun nanNewSlidersAreSanitised() {
        val p = prims(FaceEdit(plump = Float.NaN, lift = 7f, doubleChin = -3f, symmetry = Float.NaN))
        assertTrue(p.all { it.isFinite() })
        // Only lift (clamped to 1) survives.
        assertEquals(count(prims(FaceEdit(lift = 1f))), count(p))
    }
}
