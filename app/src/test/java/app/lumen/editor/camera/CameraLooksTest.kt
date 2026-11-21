package app.lumen.editor.camera

import app.lumen.editor.data.BuiltinPresets
import app.lumen.editor.data.Presets
import app.lumen.editor.model.EditState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLooksTest {
    private val film = Presets.BUILTIN_PREFIX + "film"
    private val bright = Presets.BUILTIN_PREFIX + "bright_skin"

    @Test fun noLookShowsThePlainFrame() {
        assertEquals(EditState(), CameraLooks.previewState(CameraLook(presetId = null, front = false)))
    }

    // The front camera is shown like a mirror; the captured draft keeps that mirror (it can be undone in Crop).
    @Test fun frontCameraIsMirroredInPreviewAndDraft() {
        val look = CameraLook(front = true)
        assertTrue(CameraLooks.previewState(look).crop.flipH)
        assertTrue(CameraLooks.draftState(look, faceDataId = null, faceCount = 0).crop.flipH)
        assertFalse(CameraLooks.previewState(look.copy(front = false)).crop.flipH)
    }

    @Test fun previewUsesThePresetColourButNotItsFacePart() {
        val p = BuiltinPresets.byId(film)!!
        val s = CameraLooks.previewState(CameraLook(presetId = film, front = false))
        assertEquals(p.adjust, s.adjust)
        assertEquals(p.filter, s.filter)
        assertNull(s.face.dataId)
        assertTrue(s.face.edits.isEmpty())
    }

    @Test fun unknownPresetFallsBackToNone() {
        assertEquals(EditState(), CameraLooks.previewState(CameraLook(presetId = "builtin:gone", front = false)))
    }

    @Test fun liveBeautyIsClamped() {
        assertEquals(1f to 0f, CameraLooks.live(CameraLook(smooth = 3f, bright = -1f)))
        assertEquals(0.4f to 0.2f, CameraLooks.live(CameraLook(smooth = 0.4f, bright = 0.2f)))
    }

    // The draft is editable: the colour stays as adjustments and filter, beauty becomes face edits on every detected face.
    @Test fun draftCarriesColourAndBeautyAsEditableValues() {
        val p = BuiltinPresets.byId(film)!!
        val s = CameraLooks.draftState(CameraLook(presetId = film, smooth = 0.6f, bright = 0.3f, front = false), "faces1", faceCount = 2)
        assertEquals(p.adjust, s.adjust)
        assertEquals(p.filter, s.filter)
        assertEquals("faces1", s.face.dataId)
        assertEquals(listOf(0, 1), s.face.edits.map { it.index })
        s.face.edits.forEach {
            assertEquals(0.6f, it.smooth, 1e-6f)
            assertEquals(0.3f, it.tone, 1e-6f)
            // The film preset's own face part (even skin) is kept.
            assertEquals(p.face!!.even, it.even, 1e-6f)
        }
    }

    @Test fun presetBeautyIsNotLoweredByTheLiveSliders() {
        val p = BuiltinPresets.byId(bright)!!
        val s = CameraLooks.draftState(CameraLook(presetId = bright, smooth = 0.1f, bright = 0f, front = false), "f", faceCount = 1)
        val e = s.face.edits.single()
        val face = p.face!!
        assertEquals(face.smooth, e.smooth, 1e-6f)
        assertEquals(face.tone, e.tone, 1e-6f)
        assertEquals(face.slim, e.slim, 1e-6f)
    }

    @Test fun noFacesMeansNoFaceEdits() {
        val s = CameraLooks.draftState(CameraLook(smooth = 0.8f, front = false), faceDataId = null, faceCount = 0)
        assertNull(s.face.dataId)
        assertTrue(s.face.edits.isEmpty())
    }

    @Test fun beautyOffLeavesFacesUntouched() {
        val s = CameraLooks.draftState(CameraLook(smooth = 0f, bright = 0f, front = false), "f", faceCount = 1)
        assertNull(s.face.dataId)
        assertTrue(s.face.edits.isEmpty())
    }
}
