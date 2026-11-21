package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectMatteTest {
    private fun at(a: ByteArray, w: Int, x: Int, y: Int) = a[y * w + x].toInt() and 255

    /** 1 where x < half the width (a "left half" subject), 0 elsewhere. */
    private fun leftHalf(w: Int, h: Int) = Mask(w, h, ByteArray(w * h) { if (it % w < w / 2) 255.toByte() else 0 })

    @Test fun gridKeepsAspectAndCapsLongSide() {
        assertEquals(1024 to 512, SubjectMatte.gridSize(4000, 2000))
        assertEquals(300 to 600, SubjectMatte.gridSize(300, 600))
        assertEquals(1 to 1024, SubjectMatte.gridSize(1, 5000))
        assertEquals(1 to 1, SubjectMatte.gridSize(0, 0))
    }

    @Test fun inwardRampEndsAtTheHalfLine() {
        assertEquals(0, SubjectMatte.inward(0))
        assertEquals(0, SubjectMatte.inward(127))
        assertEquals(0, SubjectMatte.inward(128))
        assertEquals(128f, SubjectMatte.inward(192).toFloat(), 1f)
        assertEquals(255, SubjectMatte.inward(255))
    }

    @Test fun identityCropKeepsThePicture() {
        val m = leftHalf(64, 32)
        val out = SubjectMatte.toOutput(m, 640, 320, CropState(), 64, 32)
        assertEquals(255, at(out, 64, 5, 10))
        assertEquals(0, at(out, 64, 60, 10))
        // Never anything above zero outside the subject: the soft edge stays inside.
        for (y in 0 until 32) for (x in 32 until 64) assertEquals(0, at(out, 64, x, y))
    }

    @Test fun quarterTurnMovesLeftHalfToTop() {
        val m = leftHalf(32, 32)
        val out = SubjectMatte.toOutput(m, 320, 320, CropState(quarterTurns = 1), 32, 32)
        assertEquals(255, at(out, 32, 16, 4))
        assertEquals(0, at(out, 32, 16, 28))
    }

    @Test fun cropShowsOnlyTheRightHalf() {
        val m = leftHalf(32, 32)
        val out = SubjectMatte.toOutput(m, 320, 320, CropState(left = 0.5f), 16, 32)
        assertTrue(out.all { (it.toInt() and 255) == 0 })
    }
}
