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
        assertEquals(EditState(), CameraLooks.previewState(CameraLook(presetId = null, front = false, ratio = CameraRatio.Full), 0.75f))
    }

    // The front camera is shown like a mirror; the captured draft keeps that mirror (it can be undone in Crop).
    @Test fun frontCameraIsMirroredInPreviewAndDraft() {
        val look = CameraLook(front = true)
        assertTrue(CameraLooks.previewState(look, 0.75f).crop.flipH)
        assertTrue(CameraLooks.draftState(look, 0.75f, faceDataId = null, faceCount = 0).crop.flipH)
        assertFalse(CameraLooks.previewState(look.copy(front = false), 0.75f).crop.flipH)
    }

    @Test fun previewUsesThePresetColourButNotItsFacePart() {
        val p = BuiltinPresets.byId(film)!!
        val s = CameraLooks.previewState(CameraLook(presetId = film, front = false, ratio = CameraRatio.Full), 0.75f)
        assertEquals(p.adjust, s.adjust)
        assertEquals(p.filter, s.filter)
        assertNull(s.face.dataId)
        assertTrue(s.face.edits.isEmpty())
    }

    @Test fun unknownPresetFallsBackToNone() {
        assertEquals(EditState(), CameraLooks.previewState(CameraLook(presetId = "builtin:gone", front = false, ratio = CameraRatio.Full), 0.75f))
    }

    @Test fun liveBeautyIsClamped() {
        assertEquals(1f to 0f, CameraLooks.live(CameraLook(smooth = 3f, bright = -1f)))
        assertEquals(0.4f to 0.2f, CameraLooks.live(CameraLook(smooth = 0.4f, bright = 0.2f)))
    }

    // The draft is editable: the colour stays as adjustments and filter, beauty becomes face edits on every detected face.
    @Test fun draftCarriesColourAndBeautyAsEditableValues() {
        val p = BuiltinPresets.byId(film)!!
        val s = CameraLooks.draftState(CameraLook(presetId = film, smooth = 0.6f, bright = 0.3f, front = false), 0.75f, "faces1", faceCount = 2)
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
        val s = CameraLooks.draftState(CameraLook(presetId = bright, smooth = 0.1f, bright = 0f, front = false), 0.75f, "f", faceCount = 1)
        val e = s.face.edits.single()
        val face = p.face!!
        assertEquals(face.smooth, e.smooth, 1e-6f)
        assertEquals(face.tone, e.tone, 1e-6f)
        assertEquals(face.slim, e.slim, 1e-6f)
    }

    @Test fun noFacesMeansNoFaceEdits() {
        val s = CameraLooks.draftState(CameraLook(smooth = 0.8f, front = false), 0.75f, faceDataId = null, faceCount = 0)
        assertNull(s.face.dataId)
        assertTrue(s.face.edits.isEmpty())
    }

    @Test fun beautyOffLeavesFacesUntouched() {
        val s = CameraLooks.draftState(CameraLook(smooth = 0f, bright = 0f, front = false), 0.75f, "f", faceCount = 1)
        assertNull(s.face.dataId)
        assertTrue(s.face.edits.isEmpty())
    }

    // A filter look and a fun effect work alone or on top of a preset, and are editable in the draft.
    @Test fun filterAndEffectGoToPreviewAndDraft() {
        val look = CameraLook(filterId = "kodak", effectId = "vhs", effectAmount = 0.7f, front = false)
        val p = CameraLooks.previewState(look, 0.75f)
        assertEquals("kodak", p.filter.id)
        assertEquals("vhs", p.effect.id)
        assertEquals(0.7f, p.effect.amount, 1e-6f)
        val d = CameraLooks.draftState(look, 0.75f, null, 0)
        assertEquals(p.filter, d.filter)
        assertEquals(p.effect, d.effect)
        // The filter replaces the preset's own filter but keeps its light and colour.
        val withPreset = CameraLooks.previewState(look.copy(presetId = film), 0.75f)
        assertEquals(BuiltinPresets.byId(film)!!.adjust, withPreset.adjust)
        assertEquals("kodak", withPreset.filter.id)
    }

    // Ratio is a centred crop of the frame, the same in preview and draft (still editable in Crop).
    @Test fun ratioCropsTheMiddleOfTheFrame() {
        val square = CameraLooks.previewState(CameraLook(front = false, ratio = CameraRatio.Square), 0.75f).crop
        assertEquals(0f, square.left, 1e-6f); assertEquals(1f, square.right, 1e-6f)
        assertEquals(0.125f, square.top, 1e-4f); assertEquals(0.875f, square.bottom, 1e-4f)
        val tall = CameraLooks.previewState(CameraLook(front = false, ratio = CameraRatio.Tall), 0.75f).crop
        // 9:16 out of 3:4 trims the sides: width share 0.5625 / 0.75 = 0.75.
        assertEquals(0.125f, tall.left, 1e-4f); assertEquals(0.875f, tall.right, 1e-4f)
        assertEquals(0f, tall.top, 1e-6f)
        val full = CameraLooks.previewState(CameraLook(front = false, ratio = CameraRatio.Full), 0.75f).crop
        assertEquals(0f, full.left); assertEquals(1f, full.bottom)
        assertEquals(square, CameraLooks.draftState(CameraLook(front = false, ratio = CameraRatio.Square), 0.75f, null, 0).crop)
        // A 3:4 frame at 3:4 is uncropped.
        assertEquals(0f, CameraLooks.previewState(CameraLook(front = false, ratio = CameraRatio.Classic), 0.75f).crop.top, 1e-6f)
    }

    // Every photo preset works in the camera: the built-in ones, the user's own, at any strength; filters too.
    @Test fun userPresetsAndStrengthsReachPreviewAndDraft() {
        val mine = app.lumen.editor.data.Preset("mine-1", "Mine", app.lumen.editor.model.Adjustments(exposure = 0.4f), app.lumen.editor.model.CurvesState(),
            app.lumen.editor.model.HslState(), app.lumen.editor.model.SplitTone(), app.lumen.editor.model.FilterState("film", 1f))
        val look = CameraLook(front = false, ratio = CameraRatio.Full, presetId = mine.id, userPreset = mine, presetStrength = 0.5f)
        val s = CameraLooks.previewState(look, 0.75f)
        assertEquals(0.2f, s.adjust.exposure, 1e-6f)
        assertEquals("film", s.filter.id)
        assertEquals(0.5f, s.filter.intensity, 1e-6f)
        assertEquals(0.2f, CameraLooks.draftState(look, 0.75f, null, 0).adjust.exposure, 1e-6f)
        // A built-in preset at a lower strength, and a filter at its own strength.
        val p = BuiltinPresets.byId(film)!!
        val b = CameraLooks.previewState(CameraLook(front = false, ratio = CameraRatio.Full, presetId = film, presetStrength = 0f), 0.75f)
        assertEquals(0f, b.adjust.fade, 1e-6f)
        assertTrue(p.adjust.fade > 0f)
        val f = CameraLooks.previewState(CameraLook(front = false, ratio = CameraRatio.Full, filterId = "warm", filterStrength = 0.3f), 0.75f)
        assertEquals(0.3f, f.filter.intensity, 1e-6f)
    }
}
