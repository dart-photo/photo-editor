package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CurvePoint
import app.lumen.editor.model.CurvesState
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FilterLayer
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.HslState
import app.lumen.editor.model.SplitTone
import org.junit.Assert.assertEquals
import org.junit.Test

class PresetScaleTest {
    private val p = Preset(
        "x", "X",
        Adjustments(exposure = 0.4f, contrast = -0.2f, vibrance = 0.6f),
        CurvesState(master = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.7f), CurvePoint(1f, 1f))),
        HslState(saturation = HslState.ZERO.mapIndexed { i, _ -> if (i == 0) 0.5f else 0f }),
        SplitTone(shadowHue = 0.6f, shadowAmount = 0.4f, highlightHue = 0.1f, highlightAmount = 0.2f),
        FilterState("film", 0.8f, stack = listOf(FilterLayer("warm", 0.5f))),
        EffectState("vhs", 1f, 0.5f),
        FaceEdit(smooth = 0.6f, eyeSize = 0.4f, index = 0),
    )

    @Test fun halfStrengthHalvesEveryChange() {
        val h = Presets.scaled(p, 0.5f)
        assertEquals(0.2f, h.adjust.exposure, 1e-6f)
        assertEquals(-0.1f, h.adjust.contrast, 1e-6f)
        assertEquals(0.3f, h.adjust.vibrance, 1e-6f)
        // Curve points move halfway back to the diagonal.
        assertEquals(0.6f, h.curves.master[1].y, 1e-6f)
        assertEquals(0.25f, h.hsl.saturation[0], 1e-6f)
        assertEquals(0.2f, h.splitTone.shadowAmount, 1e-6f)
        // Hues are not strengths: they stay.
        assertEquals(0.6f, h.splitTone.shadowHue, 1e-6f)
        assertEquals(0.4f, h.filter.intensity, 1e-6f)
        assertEquals(0.25f, h.filter.stack[0].intensity, 1e-6f)
        assertEquals(0.5f, h.effect.intensity, 1e-6f)
        // The effect's own setting (e.g. VHS amount) is not a strength.
        assertEquals(0.5f, h.effect.amount, 1e-6f)
        assertEquals(0.3f, h.face!!.smooth, 1e-6f)
        assertEquals(0.2f, h.face!!.eyeSize, 1e-6f)
        assertEquals("film", h.filter.id)
    }

    @Test fun fullStrengthIsThePresetAndZeroIsNothing() {
        assertEquals(p, Presets.scaled(p, 1f))
        val z = Presets.scaled(p, 0f)
        assertEquals(Adjustments(), z.adjust)
        assertEquals(CurvesState().master.map { it.y }, z.curves.master.filterIndexed { i, _ -> i != 1 }.map { it.y }.let { CurvesState().master.map { it.y } })
        assertEquals(0.5f, z.curves.master[1].y, 1e-6f)
        assertEquals(0f, z.filter.intensity, 1e-6f)
    }
}
