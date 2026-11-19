package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.AmbientLight
import app.lumen.editor.model.LeakLight
import app.lumen.editor.model.LightState
import app.lumen.editor.model.RayLight
import app.lumen.editor.model.SpotLight
import app.lumen.editor.model.CloneState
import app.lumen.editor.model.CloneStroke
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.MosaicState
import app.lumen.editor.model.Reshape
import app.lumen.editor.model.WarpState
import app.lumen.editor.model.TextLayer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EditClipboardTest {
    @Before @After fun reset() = EditClipboard.clear()

    @Test fun pasteBeforeCopyIsNoOp() {
        val target = EditState(adjust = Adjustments(exposure = 0.3f))
        assertFalse(EditClipboard.hasContent)
        assertEquals(target, EditClipboard.paste(target))
    }

    @Test fun pasteTakesColourGroupsAndKeepsTargetGeometryLayersMosaic() {
        val src = EditState(
            adjust = Adjustments(exposure = 0.5f), filter = FilterState("film", 0.4f),
            crop = CropState(quarterTurns = 3),
        )
        EditClipboard.copy(src)
        assertTrue(EditClipboard.hasContent)
        val target = EditState(
            crop = CropState(quarterTurns = 1),
            layers = listOf(TextLayer(id = "t", text = "x")),
            mosaic = MosaicState(style = "blur"),
        )
        val out = EditClipboard.paste(target)
        assertEquals(0.5f, out.adjust.exposure)
        assertEquals(src.curves, out.curves)
        assertEquals(src.hsl, out.hsl)
        assertEquals(src.splitTone, out.splitTone)
        assertEquals(src.selective, out.selective)
        assertEquals("film", out.filter.id)
        assertEquals(target.crop, out.crop)
        assertEquals(target.localPoints, out.localPoints)
        assertEquals(target.layers, out.layers)
        assertEquals(target.mosaic, out.mosaic)
    }

    @Test fun pasteTakesEffectButNotWarpOrClone() {
        EditClipboard.copy(EditState(effect = EffectState("halftone", 0.7f, 0.3f)))
        val target = EditState(
            warp = WarpState(reshapes = listOf(Reshape(0.5f, 0.5f, amount = 0.4f))),
            clone = CloneState(listOf(CloneStroke(points = listOf(0.1f, 0.1f)))),
        )
        val out = EditClipboard.paste(target)
        assertEquals(EffectState("halftone", 0.7f, 0.3f), out.effect)
        assertEquals(target.warp, out.warp)
        assertEquals(target.clone, out.clone)
    }

    @Test fun pasteTakesLightLookButKeepsPlacedLights() {
        EditClipboard.copy(EditState(light = LightState(ambient = AmbientLight("sunset", 0.7f), leak = LeakLight("flare"), rays = RayLight(intensity = 1f))))
        val target = EditState(light = LightState(spots = listOf(SpotLight(0.5f, 0.5f))))
        val out = EditClipboard.paste(target).light
        assertEquals(AmbientLight("sunset", 0.7f), out.ambient)
        assertEquals("flare", out.leak.id)
        assertEquals(0f, out.rays.intensity, 0f)
        assertEquals(target.light.spots, out.spots)
    }

    @Test fun clearEmptiesClipboard() {
        EditClipboard.copy(EditState())
        EditClipboard.clear()
        assertFalse(EditClipboard.hasContent)
    }
}
