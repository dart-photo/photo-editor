package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.RemovalPatch
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetouchMathTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun red(p: Int) = (p shr 16) and 0xFF

    @Test fun redEyeFixesRedPupil() {
        val w = 21
        val px = IntArray(w * w) { argb(200, 40, 40) }
        val n = RetouchMath.fixRedEye(px, w, w, 10f, 10f, 8f)
        assertTrue(n > 0)
        assertEquals(40f, red(px[10 * w + 10]).toFloat(), 2f) // centre: R → (G+B)/2
        assertEquals(200, red(px[0])) // corner outside the circle untouched
    }

    @Test fun redEyeReachesPupilWiderThanIrisEstimate() {
        // Flash-dilated pupil: red disc of radius 6 px while the landmark iris radius is only 4 px.
        val w = 31
        val px = IntArray(w * w) { i ->
            val x = i % w; val y = i / w
            if (Math.hypot(x + 0.5 - 15.5, y + 0.5 - 15.5) < 6.0) argb(205, 30, 35) else argb(190, 140, 120)
        }
        RetouchMath.fixRedEye(px, w, w, 15.5f, 15.5f, 4f)
        assertEquals(32f, red(px[15 * w + 20]).toFloat(), 3f) // 5 px from the centre, outside the iris estimate
        assertEquals(190, red(px[15 * w + 25])) // skin 10 px away untouched
    }

    @Test fun redEyeSkipsEyeWithoutRedPupil() {
        // Normal eye (dark pupil) in warm colours that pass a loose red test: nothing may change.
        val w = 31
        for (ring in intArrayOf(argb(110, 65, 35), argb(99, 57, 15), argb(141, 85, 36), argb(198, 134, 66), argb(200, 120, 70))) {
            val px = IntArray(w * w) { i ->
                val d = Math.hypot(i % w + 0.5 - 15.5, i / w + 0.5 - 15.5)
                if (d < 1.5) argb(25, 20, 20) else ring
            }
            val before = px.copyOf()
            assertEquals(0, RetouchMath.fixRedEye(px, w, w, 15.5f, 15.5f, 4f))
            assertTrue(before.contentEquals(px))
        }
    }

    @Test fun redEyeSparesBrownIrisAroundRedPupil() {
        val w = 31
        val px = IntArray(w * w) { i ->
            val d = Math.hypot(i % w + 0.5 - 15.5, i / w + 0.5 - 15.5)
            when { d < 2.5 -> argb(205, 30, 35); d < 4.5 -> argb(110, 65, 35); else -> argb(99, 57, 15) }
        }
        RetouchMath.fixRedEye(px, w, w, 15.5f, 15.5f, 4f)
        assertTrue(red(px[15 * w + 15]) < 60) // pupil fixed
        assertTrue(red(px[15 * w + 19]) >= 105) // brown iris 3.5 px out keeps its red
        assertTrue(red(px[15 * w + 21]) >= 95) // amber 5.5 px out keeps its red
    }

    @Test fun redEyeRespectsAllowMask() {
        val w = 21
        val px = IntArray(w * w) { argb(205, 30, 35) }
        val allow = FloatArray(w * w) { i -> if (i % w < 10) 1f else 0f } // left half is inside the eye opening
        RetouchMath.fixRedEye(px, w, w, 10.5f, 10.5f, 5f, allow)
        assertTrue(red(px[10 * w + 8]) < 60)
        assertEquals(205, red(px[10 * w + 12]))
    }

    @Test fun eyeOpeningCoversEyeNotLid() {
        val f = SynthFaces.face()
        val w = 1000
        val rect = intArrayOf(300, 350, 460, 490)
        val m = RetouchMath.eyeOpening(f, right = false, rect = rect, w = w, h = w)
        fun at(u: Float, v: Float) = m[((v * w).toInt() - rect[1]) * (rect[2] - rect[0]) + ((u * w).toInt() - rect[0])]
        assertEquals(1f, at(f.x(468), f.y(468)), 0f)
        assertEquals(0f, at(f.x(468), f.y(468) - 0.03f), 0f) // 30 px above the iris centre: upper lid / brow
    }

    @Test fun changedOnlyPatchIsTransparentWhereUnchanged() {
        val before = intArrayOf(argb(10, 10, 10), argb(20, 20, 20), argb(30, 30, 30))
        val after = intArrayOf(argb(10, 10, 10), argb(25, 20, 20), argb(30, 30, 30))
        val p = RetouchMath.changedOnly(before, after)
        assertEquals(0, p[0] ushr 24)
        assertEquals(255, p[1] ushr 24)
        assertEquals(25, red(p[1]))
        assertEquals(0, p[2] ushr 24)
    }

    @Test fun retouchIsHiddenUnderFaceRestoration() {
        val patch = RemovalPatch("r", 0f, 0f, 1f, 1f)
        assertTrue(RetouchMath.hiddenByRestore(app.lumen.editor.model.RestoreState(listOf(patch), 1f)))
        assertTrue(!RetouchMath.hiddenByRestore(app.lumen.editor.model.RestoreState(listOf(patch), 0f)))
        assertTrue(!RetouchMath.hiddenByRestore(app.lumen.editor.model.RestoreState()))
    }

    @Test fun redEyeLeavesBrownIris() {
        val w = 21
        for (c in intArrayOf(argb(90, 60, 40), argb(200, 150, 120), argb(30, 30, 30))) { // brown iris, skin, black pupil
            val px = IntArray(w * w) { c }
            assertEquals(0, RetouchMath.fixRedEye(px, w, w, 10f, 10f, 8f))
        }
    }

    @Test fun redEyeHandlesCircleOffPhoto() {
        val px = IntArray(16) { argb(200, 40, 40) }
        assertEquals(0, RetouchMath.fixRedEye(px, 4, 4, -10f, -10f, 3f)) // nothing inside
        assertEquals(0, RetouchMath.fixRedEye(px, 4, 4, 2f, 2f, 0f)) // zero radius
    }

    @Test fun irisCircleUsesRing() {
        val p = FloatArray(Face.COUNT * 2)
        fun put(i: Int, x: Float, y: Float) { p[i * 2] = x; p[i * 2 + 1] = y }
        put(468, 0.5f, 0.5f); put(469, 0.6f, 0.5f); put(470, 0.5f, 0.4f); put(471, 0.4f, 0.5f); put(472, 0.5f, 0.6f)
        val c = RetouchMath.irisCircle(Face(p, 0f, 0f, 1f, 1f), right = false, w = 100, h = 100)
        assertEquals(50f, c[0], 1e-3f)
        assertEquals(50f, c[1], 1e-3f)
        assertEquals(11.5f, c[2], 1e-3f)
    }

    @Test fun irisCircleRightEyeUses473() {
        val f = SynthFaces.face()
        val c = RetouchMath.irisCircle(f, right = true, w = 1000, h = 1000)
        assertEquals(f.x(473) * 1000, c[0], 1e-2f)
        assertEquals(0.012f * 1000 * 1.15f, c[2], 1e-2f)
    }

    @Test fun shineWeightSkipsEyesAndLips() {
        val f = SynthFaces.face()
        val w = 400
        val h = 400
        val rect = RetouchMath.faceRect(f, w, h)
        val wt = RetouchMath.shineWeight(f, rect, w, h)
        assertEquals((rect[2] - rect[0]) * (rect[3] - rect[1]), wt.size)
        fun at(u: Float, v: Float) = wt[((v * h).toInt() - rect[1]) * (rect[2] - rect[0]) + ((u * w).toInt() - rect[0])]
        fun centroid(idx: IntArray) = idx.map { f.x(it) }.average().toFloat() to idx.map { f.y(it) }.average().toFloat()
        val (ex, ey) = centroid(FaceMath.EYE_L)
        assertEquals(0f, at(ex, ey), 0f)
        val (lx, ly) = centroid(FaceMath.LIPS_OUTER)
        assertEquals(0f, at(lx, ly), 0f)
        val (cx, cy) = centroid(FaceMath.OVAL)
        assertEquals(1f, at(cx, cy), 0f) // middle of the face (nose): skin
    }

    @Test fun faceRectStaysInsidePhoto() {
        val r = RetouchMath.faceRect(SynthFaces.face(0.1f, 0.1f), 200, 100)
        assertEquals(0, r[0]); assertEquals(0, r[1])
        assertTrue(r[2] in 1..200 && r[3] in 1..100 && r[2] > r[0] && r[3] > r[1])
    }

    @Test fun reduceShinePullsHotspotOnly() {
        val n = 9
        val px = IntArray(n) { argb(180, 140, 120) }.also { it[4] = argb(250, 245, 240) } // one shiny pixel
        val blur = IntArray(n) { argb(185, 150, 130) }
        val changed = RetouchMath.reduceShine(px, blur, FloatArray(n) { 1f }, 1f)
        assertEquals(1, changed)
        assertTrue(red(px[4]) < 250)
        assertEquals(180, red(px[0]))
        assertEquals(0, RetouchMath.reduceShine(px.copyOf(), blur, FloatArray(n), 1f)) // zero weight: nothing
    }

    @Test fun boxBlurAveragesAndKeepsFlat() {
        val flat = IntArray(25) { argb(100, 100, 100) }
        assertTrue(RetouchMath.boxBlur(flat, 5, 5, 2).all { it == argb(100, 100, 100) })
        val dot = IntArray(9).also { it[4] = argb(90, 90, 90) }.map { if (it == 0) argb(0, 0, 0) else it }.toIntArray()
        assertEquals(10, red(RetouchMath.boxBlur(dot, 3, 3, 1)[4]))
    }

    @Test fun replaceKindSwapsOnlyThatKind() {
        val a = RemovalPatch("a", 0f, 0f, 1f, 1f) // kind "remove"
        val b = RemovalPatch("b", 0f, 0f, 1f, 1f, kind = "shine")
        val c = RemovalPatch("c", 0f, 0f, 1f, 1f, kind = "shine")
        assertEquals(listOf(a, c), RetouchMath.replaceKind(listOf(a, b), "shine", listOf(c)))
        assertEquals(listOf(a), RetouchMath.replaceKind(listOf(a, b), "shine", emptyList()))
    }

    @Test fun oldPatchJsonDefaultsToRemove() {
        val p = Json.decodeFromString<RemovalPatch>("""{"id":"x","left":0,"top":0,"right":1,"bottom":1}""")
        assertEquals("remove", p.kind)
    }
}
