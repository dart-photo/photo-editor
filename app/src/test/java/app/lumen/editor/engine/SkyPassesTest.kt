package app.lumen.editor.engine

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.SkyReplace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyPassesTest {
    private val photo = EditState(
        crop = CropState(left = 0.1f),
        adjust = Adjustments(exposure = 0.95f, saturation = 0.2f),
        regions = listOf(MaskedRegion(kind = "sky", exposure = 0.5f)),
        sky = SkyReplace(source = "builtin:sunset", maskId = "m", look = "blue"),
    )

    @Test fun plateKeepsGlobalLookAddsSkyLookAndDropsLocalEdits() {
        val p = SkyPasses.plateState(photo)
        assertEquals(0.85f, p.adjust.exposure, 1e-6f) // 0.95 − 0.1
        assertEquals(0.65f, p.adjust.saturation, 1e-6f) // 0.2 + 0.45
        assertTrue(p.regions.isEmpty())
        assertEquals(CropState(), p.crop)
        assertEquals(SkyReplace(), p.sky)
    }

    @Test fun plateClampsAndIgnoresUnknownLook() {
        val hot = photo.copy(adjust = Adjustments(saturation = 0.9f))
        assertEquals(1f, SkyPasses.plateState(hot).adjust.saturation, 1e-6f)
        val none = photo.copy(sky = photo.sky.copy(look = "nope"))
        assertEquals(photo.adjust, SkyPasses.plateState(none).adjust)
    }

    @Test fun geometryKeepsOnlyCropWarpAndBody() {
        val g = SkyPasses.geometryState(photo)
        assertEquals(photo.crop, g.crop)
        assertEquals(Adjustments(), g.adjust)
        assertTrue(g.regions.isEmpty())
    }
}
