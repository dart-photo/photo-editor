package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class FaceWarpTest {
    // Offsets are isotropic (units of image height) from the face centre; uv x = cx + dx / aspect.
    private fun face(
        aspect: Float = 1f, cx: Float = 0.5f, cy: Float = 0.5f, transpose: Boolean = false, tooSmall: Boolean = false,
    ): Face {
        val pts = FloatArray(Face.COUNT * 2)
        for (i in 0 until Face.COUNT) set(pts, i, 0f, 0f, aspect, cx, cy, transpose)
        fun at(i: Int, dx: Float, dy: Float) = set(pts, i, dx, dy, aspect, cx, cy, transpose)
        fun oval(i: Int, deg: Double) = at(i, (0.2 * cos(Math.toRadians(deg))).toFloat(), (0.28 * sin(Math.toRadians(deg))).toFloat())
        // Angle from +x, clockwise on screen: 0 = right cheek, 90 = chin, 180 = left cheek, 270 = forehead.
        oval(454, 0.0); oval(323, 20.0); oval(361, 40.0); oval(288, 55.0); oval(397, 70.0); oval(365, 80.0); oval(379, 85.0)
        oval(152, 90.0)
        oval(234, 180.0); oval(93, 160.0); oval(132, 140.0); oval(58, 125.0); oval(172, 110.0); oval(136, 100.0); oval(150, 95.0)
        oval(10, 270.0)
        at(33, -0.10f, -0.05f); at(133, -0.04f, -0.05f); at(468, -0.07f, -0.05f)
        at(362, 0.04f, -0.05f); at(263, 0.10f, -0.05f); at(473, 0.07f, -0.05f)
        at(1, 0f, 0.05f); at(129, -0.04f, 0.07f); at(358, 0.04f, 0.07f); at(168, 0f, -0.05f)
        at(61, -0.07f, 0.14f); at(291, 0.07f, 0.14f); at(13, 0f, 0.13f); at(14, 0f, 0.15f)
        val xs = (0 until Face.COUNT).map { pts[it * 2] }
        val ys = (0 until Face.COUNT).map { pts[it * 2 + 1] }
        return Face(pts, xs.min(), ys.min(), xs.max(), ys.max(), tooSmall)
    }

    private fun set(pts: FloatArray, i: Int, dx: Float, dy: Float, aspect: Float, cx: Float, cy: Float, transpose: Boolean) {
        val (ix, iy) = if (transpose) dy to dx else dx to dy
        pts[i * 2] = cx + ix / aspect
        pts[i * 2 + 1] = cy + iy
    }

    private fun prims(f: Face, e: FaceEdit, aspect: Float = 1f) = FaceWarp.primitives(listOf(f), listOf(e), aspect)

    @Test fun `all sliders zero gives no primitives`() {
        assertEquals(0, prims(face(), FaceEdit()).size)
    }

    @Test fun `too small face gives no primitives`() {
        val e = FaceEdit(slim = 1f, eyeSize = 1f)
        assertEquals(0, prims(face(tooSmall = true), e).size)
    }

    @Test fun `edit with another index is ignored`() {
        assertEquals(0, FaceWarp.primitives(listOf(face()), listOf(FaceEdit(index = 1, slim = 1f)), 1f).size)
    }

    @Test fun `slim pulls cheek content inward and leaves the nose`() {
        val f = face()
        val p = prims(f, FaceEdit(slim = 1f))
        assertEquals(0, p.size % FaceWarp.STRIDE)
        val (sx, sy) = FaceWarp.apply(p, f.x(234), f.y(234), 1f)
        assertTrue("sample must come from farther out (content moves in): $sx", sx < f.x(234) - 0.002f)
        assertEquals(f.y(234), sy, 0.01f)
        val (rx, _) = FaceWarp.apply(p, f.x(454), f.y(454), 1f)
        assertTrue(rx > f.x(454) + 0.002f)
        val (nx, ny) = FaceWarp.apply(p, f.x(1), f.y(1), 1f)
        assertEquals(f.x(1), nx, 1e-6f)
        assertEquals(f.y(1), ny, 1e-6f)
    }

    @Test fun `slim follows the face axis on a rotated face`() {
        val f = face(transpose = true)
        val p = prims(f, FaceEdit(slim = 1f))
        val (sx, sy) = FaceWarp.apply(p, f.x(234), f.y(234), 1f)
        // 234 now sits above the centre; the face's horizontal axis is the image's vertical one.
        assertTrue("moved along the face axis: $sy", sy < f.y(234) - 0.002f)
        assertTrue("not along the image x axis: $sx", abs(sx - f.x(234)) < 0.002f)
    }

    @Test fun `eye size samples nearer the eye centre`() {
        val f = face()
        val p = prims(f, FaceEdit(eyeSize = 1f))
        val r = p[3]
        val u = f.x(468) + 0.5f * r
        val (sx, sy) = FaceWarp.apply(p, u, f.y(468), 1f)
        assertTrue(abs(sx - f.x(468)) < u - f.x(468) - 0.005f)
        assertEquals(f.y(468), sy, 1e-5f)
    }

    @Test fun `isotropic distance on a wide image`() {
        val aspect = 2f
        val f = face(aspect = aspect)
        val p = prims(f, FaceEdit(eyeSize = 1f), aspect)
        val r = p[3]
        // Away from the other eye: just inside the radius (height units, in uv x) is affected, just outside is not.
        val inside = f.x(468) - 0.9f * r / aspect
        val outside = f.x(468) - 1.05f * r / aspect
        assertTrue(FaceWarp.apply(p, inside, f.y(468), aspect).first != inside)
        assertEquals(outside, FaceWarp.apply(p, outside, f.y(468), aspect).first, 1e-6f)
    }

    @Test fun `extreme sliders on a face at the image edge stay inside the image and below the radius`() {
        val aspect = 1.5f
        val f = face(aspect = aspect, cx = 0.04f, cy = 0.05f)
        val e = FaceEdit(slim = 1f, jaw = -1f, chin = 1f, forehead = -1f, eyeSize = 1f, eyeDistance = 1f, nose = -1f, mouth = 1f)
        for (sign in listOf(1f, -1f)) {
            val ee = FaceEdit(
                slim = sign, jaw = sign, chin = sign, forehead = sign, eyeSize = sign, eyeDistance = sign, nose = sign, mouth = sign,
            )
            val p = prims(f, ee, aspect)
            assertTrue(p.isNotEmpty())
            assertTrue(p.size / FaceWarp.STRIDE <= FaceWarp.MAX_PRIMS)
            for (gy in 0..49) for (gx in 0..49) {
                val u = gx / 49f
                val v = gy / 49f
                val (sx, sy) = FaceWarp.apply(p, u, v, aspect)
                assertTrue(sx in 0f..1f && sy in 0f..1f)
            }
            // Each primitive alone moves a sample by less than 0.4 R (isotropic) and, for zoom, never flips direction.
            for (k in 0 until p.size / FaceWarp.STRIDE) {
                val one = p.copyOfRange(k * FaceWarp.STRIDE, (k + 1) * FaceWarp.STRIDE)
                val big = one[3]
                assertTrue(big > 0f)
                if (one[0] == 0f) assertTrue(abs(one[4]) <= 0.35f)
                for (gy in 0..49) for (gx in 0..49) {
                    val u = -0.2f + 1.4f * gx / 49f
                    val v = -0.2f + 1.4f * gy / 49f
                    val (sx, sy) = FaceWarp.apply(one, u, v, aspect)
                    if (u !in 0f..1f || v !in 0f..1f) continue
                    // Clamping to the image only shortens the move.
                    val shift = hypot((sx - u) * aspect, sy - v)
                    if (one[0] == 1f) assertTrue("shift $shift vs R $big", shift <= 0.4f * big + 1e-5f)
                    else assertTrue(shift < big)
                }
            }
        }
        assertTrue(prims(f, e, aspect).isNotEmpty())
    }

    @Test fun `NaN and out of range sliders are repaired`() {
        val p = prims(face(), FaceEdit(slim = Float.NaN, eyeSize = 5f))
        assertTrue(p.all { it.isFinite() })
        assertTrue(p.isNotEmpty())
        val zoom = (0 until p.size / FaceWarp.STRIDE).map { p[it * FaceWarp.STRIDE + 4] }
        assertTrue(zoom.all { abs(it) <= 0.35f })
    }

    @Test fun `two faces keep their own sliders`() {
        val a = face(cx = 0.25f)
        val b = face(cx = 0.75f)
        val p = FaceWarp.primitives(listOf(a, b), listOf(FaceEdit(index = 0), FaceEdit(index = 1, slim = 1f)), 1f)
        for (k in 0 until p.size / FaceWarp.STRIDE) assertTrue(p[k * FaceWarp.STRIDE + 1] > 0.5f)
    }

    @Test fun `primitive count is capped`() {
        val faces = List(8) { face(cx = 0.1f + it * 0.1f) }
        val edits = faces.indices.map { FaceEdit(index = it, slim = 1f, jaw = 1f, eyeSize = 1f) }
        val p = FaceWarp.primitives(faces, edits, 1f)
        assertEquals(FaceWarp.MAX_PRIMS * FaceWarp.STRIDE, p.size)
    }

    @Test fun `hairline 0 adds no primitive`() {
        assertEquals(0, prims(face(), FaceEdit(hairline = 0f)).size)
    }

    @Test fun `positive hairline samples from above and negative from below along the face axis`() {
        val f = face()
        val up = FaceWarp.apply(prims(f, FaceEdit(hairline = 1f)), f.x(10), f.y(10) + 0.004f, 1f)
        assertTrue("sample must come from above: ${up.second}", up.second < f.y(10) + 0.004f - 0.002f)
        val down = FaceWarp.apply(prims(f, FaceEdit(hairline = -1f)), f.x(10), f.y(10) + 0.004f, 1f)
        assertTrue(down.second > f.y(10) + 0.004f + 0.002f)
    }

    @Test fun `hairline follows the face axis on a tilted face`() {
        val f = face(transpose = true)
        // The face's vertical axis is now the image x axis.
        val dir = if (f.x(152) > f.x(10)) 1f else -1f
        val (sx, sy) = FaceWarp.apply(prims(f, FaceEdit(hairline = 1f)), f.x(10) + dir * 0.004f, f.y(10), 1f)
        assertTrue("moved against the chin direction: $sx", (sx - f.x(10) - dir * 0.004f) * dir < -0.002f)
        assertTrue(abs(sy - f.y(10)) < 0.002f)
    }

    @Test fun `NaN hairline is sanitised`() {
        assertEquals(0, prims(face(), FaceEdit(hairline = Float.NaN)).size)
        val p = prims(face(), FaceEdit(hairline = 9f))
        assertTrue(p.isNotEmpty() && p.all { it.isFinite() })
    }
}
