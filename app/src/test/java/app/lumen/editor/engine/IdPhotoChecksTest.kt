package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdPhotoChecksTest {
    private val n = 200
    private val face = SynthFaces.face(scale = 0.5f)
    private val spec = IdPhotoSpecs.byId("vn_3x4")!!

    private fun grey(v: Int) = IntArray(n * n) { (0xFF shl 24) or (v shl 16) or (v shl 8) or v }

    /** [face] with some landmarks moved (uv offsets), bounds kept. */
    private fun moved(f: Face, vararg moves: Triple<Int, Float, Float>): Face {
        val p = f.points.copyOf()
        for ((i, dx, dy) in moves) { p[i * 2] += dx; p[i * 2 + 1] += dy }
        return Face(p, f.left, f.top, f.right, f.bottom)
    }

    private fun run(f: Face = face, px: IntArray = grey(150), faces: Int = 1, framing: IdFraming? = null): Map<String, Boolean> {
        val head = IdPhotoFrame.measure(f, n, n, null)
        val fr = framing ?: IdPhotoFrame.frame(head, spec)
        return IdPhotoChecks.evaluate(f, faces, px, n, n, head, fr, spec).associate { it.id to it.ok }
    }

    @Test
    fun syntheticFrontalFacePassesEverything() {
        val r = run()
        assertEquals(setOf("single", "frontal", "level", "eyes", "light", "inside"), r.keys)
        for ((id, ok) in r) assertTrue(id, ok)
    }

    @Test
    fun yawIsZeroForASymmetricFaceAndGrowsWithTheNoseOffset() {
        assertEquals(0f, IdPhotoChecks.yaw(face, n, n), 1e-3f)
        // Nose 0.03 uv to the side of a 0.15 uv half width = 0.2.
        assertEquals(0.2f, IdPhotoChecks.yaw(moved(face, Triple(1, 0.03f, 0f)), n, n), 1e-3f)
    }

    @Test
    fun turnedFaceWarnsFrontal() {
        assertFalse(run(moved(face, Triple(1, 0.03f, 0f)))["frontal"]!!)
    }

    @Test
    fun strongRollWarnsLevel() {
        assertFalse(run(SynthFaces.face(scale = 0.5f, angleDeg = 20f))["level"]!!)
        assertTrue(run(SynthFaces.face(scale = 0.5f, angleDeg = 6f))["level"]!!)
    }

    @Test
    fun closedEyesWarn() {
        assertEquals(0.375f, IdPhotoChecks.eyeOpen(face, n, n), 1e-3f)
        // Upper and lower lid of the right eye almost touching.
        val closed = moved(face, Triple(386, 0f, 0.006f), Triple(374, 0f, -0.006f))
        assertFalse(run(closed)["eyes"]!!)
    }

    @Test
    fun darkClippedOrHalfShadowedSkinWarnsLight() {
        assertFalse(run(px = grey(30))["light"]!!)
        assertFalse(run(px = grey(252))["light"]!!)
        val half = IntArray(n * n) { if (it % n < n / 2) 0xFFC8C8C8.toInt() else 0xFF3C3C3C.toInt() }
        assertFalse(run(px = half)["light"]!!)
        val stats = IdPhotoChecks.skinLuma(face, half, n, n)
        assertEquals(200f, stats[1], 1f)
        assertEquals(60f, stats[2], 1f)
    }

    @Test
    fun headCutByTheTopWarnsInside() {
        val head = IdPhotoFrame.measure(face, n, n, null)
        val ok = IdPhotoFrame.frame(head, spec)
        val cut = IdFraming(ok.transform, ok.headShare, -5f, ok.chinY)
        assertFalse(run(framing = cut)["inside"]!!)
        // Zoomed so far that the cheeks leave the sides.
        val wide = IdFraming(floatArrayOf(10f, 0f, -500f, 0f, 10f, -500f), 2f, 10f, 400f)
        assertFalse(run(framing = wide)["inside"]!!)
    }

    @Test
    fun moreThanOneFaceWarns() {
        assertFalse(run(faces = 2)["single"]!!)
    }
}
