package app.lumen.editor.camera

import app.lumen.editor.engine.FaceWarp
import app.lumen.editor.engine.SynthFaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Camera face effects "Em bé" (baby) and "Già đi" (older): a face warp, colour and drawn marks. Pure. */
class FaceFxTest {
    private val face = SynthFaces.face()

    @Test fun noneChangesNothing() {
        assertEquals(app.lumen.editor.model.FaceEdit(), FaceFx.shape(FaceFx.NONE))
        assertTrue(FaceFx.marks(FaceFx.NONE, face.points, 1000, 1000).isEmpty())
        assertTrue(FaceFx.prims(FaceFx.NONE, listOf(face.points), 1f).isEmpty())
    }

    @Test fun babyHasBigEyesSmallNoseShortChinAndFullCheeks() {
        val e = FaceFx.shape(FaceFx.BABY)
        assertTrue(e.eyeSize > 0.5f)
        assertTrue(e.nose > 0.3f)
        assertTrue(e.chin < 0f)
        assertTrue(e.cheeks > 0f && e.forehead > 0f)
        assertTrue(FaceFx.prims(FaceFx.BABY, listOf(face.points), 1f).size >= 4 * FaceWarp.STRIDE)
    }

    @Test fun olderHasSmallerEyesAndAWiderJaw() {
        val e = FaceFx.shape(FaceFx.OLD)
        assertTrue(e.eyeSize < 0f)
        assertTrue(e.jaw < 0f)
    }

    @Test fun olderMarksAreWrinklesAndSpotsOnTheFace() {
        val marks = FaceFx.marks(FaceFx.OLD, face.points, 1000, 1000)
        val lines = marks.filterIsInstance<FaceFx.Mark.Line>()
        val spots = marks.filterIsInstance<FaceFx.Mark.Spot>()
        assertTrue("forehead, crow's feet, smile lines, bags", lines.size >= 10)
        assertTrue(spots.size >= 4)
        // Everything sits inside the face's box (with a little margin for crow's feet).
        val xs = (0 until 478).map { face.points[it * 2] * 1000 }
        val ys = (0 until 478).map { face.points[it * 2 + 1] * 1000 }
        val m = 0.15f * (xs.max() - xs.min())
        for (l in lines) for (k in l.xy.indices step 2) {
            assertTrue(l.xy[k] in xs.min() - m..xs.max() + m)
            assertTrue(l.xy[k + 1] in ys.min() - m..ys.max() + m)
        }
        // Crow's feet: some line starts near each outer eye corner.
        for (corner in listOf(33, 263)) {
            val cx = face.points[corner * 2] * 1000; val cy = face.points[corner * 2 + 1] * 1000
            assertTrue(lines.any { kotlin.math.hypot(it.xy[0] - cx, it.xy[1] - cy) < 0.08f * (xs.max() - xs.min()) })
        }
    }

    @Test fun babyMarksAreRosyCheeks() {
        val glows = FaceFx.marks(FaceFx.BABY, face.points, 1000, 1000).filterIsInstance<FaceFx.Mark.Glow>()
        assertEquals(2, glows.size)
    }

    @Test fun previewAndDraftCarryTheEffect() {
        val baby = CameraLook(front = false, ratio = CameraRatio.Full, faceFx = FaceFx.BABY)
        // Baby: smooth bright skin live.
        val (smooth, bright) = CameraLooks.live(baby.copy(smooth = 0.1f, bright = 0f))
        assertTrue(smooth >= 0.8f && bright >= 0.4f)
        // Older: aged colour (less saturated, warmer, more texture) and no live smoothing.
        val old = CameraLook(front = false, ratio = CameraRatio.Full, faceFx = FaceFx.OLD, smooth = 0.6f)
        val s = CameraLooks.previewState(old, 0.75f)
        assertTrue(s.adjust.saturation < 0f && s.adjust.temperature > 0f && s.adjust.clarity > 0f)
        assertEquals(0f, CameraLooks.live(old).first, 1e-6f)
        // The draft has the shape as editable face edits on every face.
        val d = CameraLooks.draftState(baby, 0.75f, "f", 2)
        assertEquals(2, d.face.edits.size)
        d.face.edits.forEach { assertEquals(FaceFx.shape(FaceFx.BABY).eyeSize, it.eyeSize, 1e-6f) }
    }
}
