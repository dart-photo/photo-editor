package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CloneState
import app.lumen.editor.model.CloneStroke
import app.lumen.editor.model.CropState
import app.lumen.editor.model.CurvePoint
import app.lumen.editor.model.CurvesState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.FrameState
import app.lumen.editor.model.HslState
import app.lumen.editor.model.MosaicState
import app.lumen.editor.model.SelectiveColor
import app.lumen.editor.model.SplitTone
import app.lumen.editor.model.Stroke
import app.lumen.editor.model.TextLayer
import app.lumen.editor.model.WarpState
import app.lumen.editor.model.WarpStroke
import org.junit.Assert.assertEquals
import org.junit.Test

class BatchPlanTest {
    private val busy = EditState(
        crop = CropState(quarterTurns = 1, left = 0.2f),
        adjust = Adjustments(exposure = 0.4f),
        curves = CurvesState(master = listOf(CurvePoint(0f, 0.1f), CurvePoint(1f, 1f))),
        hsl = HslState(hue = List(8) { 0.2f }),
        splitTone = SplitTone(shadowAmount = 0.3f),
        selective = SelectiveColor(active = true, hueShift = 0.5f),
        filter = FilterState("film", 0.7f),
        effect = EffectState("sketch", 0.8f, 0.3f),
        layers = listOf(TextLayer(id = "t", text = "hi")),
        mosaic = MosaicState(strokes = listOf(Stroke())),
        warp = WarpState(strokes = listOf(WarpStroke())),
        clone = CloneState(strokes = listOf(CloneStroke())),
        frame = FrameState(active = true),
    )

    @Test fun stateForKeepsLookGroups() {
        val out = BatchPlan.stateFor(busy)
        assertEquals(busy.adjust, out.adjust)
        assertEquals(busy.curves, out.curves)
        assertEquals(busy.hsl, out.hsl)
        assertEquals(busy.splitTone, out.splitTone)
        assertEquals(busy.selective, out.selective)
        assertEquals(busy.filter, out.filter)
        assertEquals(busy.effect, out.effect)
    }

    @Test fun stateForResetsGeometryAndLocalEdits() {
        val out = BatchPlan.stateFor(busy)
        assertEquals(CropState(), out.crop)
        assertEquals(emptyList<Any>(), out.layers)
        assertEquals(MosaicState(), out.mosaic)
        assertEquals(WarpState(), out.warp)
        assertEquals(CloneState(), out.clone)
        assertEquals(FrameState(), out.frame)
    }

    @Test fun summaryCountsEachStatus() {
        val items = listOf(
            BatchItem("a", "done"), BatchItem("b", "failed"), BatchItem("c"),
            BatchItem("d", "done"), BatchItem("e", "pending"),
        )
        assertEquals(Triple(2, 1, 2), BatchPlan.summary(items))
        assertEquals(Triple(0, 0, 0), BatchPlan.summary(emptyList()))
    }

    @Test fun limitIsFifty() = assertEquals(50, BatchPlan.MAX_PHOTOS)

    @Test fun matchToFirstGivesEachLaterPhotoATransferTowardThePhotoOne() {
        val base = EditState(filter = FilterState(id = "warm", intensity = 0.5f))
        val first = floatArrayOf(60f, 5f, 20f, 18f, 6f, 9f)
        val own = floatArrayOf(45f, -3f, -10f, 22f, 4f, 7f)
        // The first photo is the reference itself: unchanged.
        assertEquals(base, BatchPlan.matchToFirst(base, 0, own, first))
        val s = BatchPlan.matchToFirst(base, 3, own, first)
        assertEquals("warm", s.filter.id)
        assertEquals(own.toList(), s.filter.match!!.src)
        assertEquals(first.toList(), s.filter.match!!.ref)
        assertEquals(1f, s.filter.match!!.strength)
        // A recipe's own match (from another photo) is dropped when matching the batch to its first photo.
        val withMatch = base.copy(filter = base.filter.copy(match = app.lumen.editor.model.ColorMatch(own.toList(), own.toList())))
        assertEquals(null, BatchPlan.matchToFirst(withMatch, 0, own, first).filter.match)
    }

    @Test fun stateForKeepsDenoiseAndLocalTone() {
        val s = BatchPlan.stateFor(EditState(adjust = Adjustments(localTone = 0.5f, denoise = 2)))
        assertEquals(0.5f, s.adjust.localTone)
        assertEquals(2, s.adjust.denoise)
    }

    @Test fun cutoutChoices() {
        assertEquals(null, BatchPlan.cutoutBackground(BatchPlan.CUTOUT_OFF))
        assertEquals(0L, BatchPlan.cutoutBackground("clear"))
        assertEquals(0xFFFFFFFF, BatchPlan.cutoutBackground("white"))
        assertEquals(null, BatchPlan.cutoutBackground("bogus"))
        assertEquals(ExportFormat.Png, BatchPlan.cutoutFormat("clear", ExportFormat.Jpeg))
        assertEquals(ExportFormat.Jpeg, BatchPlan.cutoutFormat("white", ExportFormat.Jpeg))
        assertEquals(ExportFormat.WebP, BatchPlan.cutoutFormat(BatchPlan.CUTOUT_OFF, ExportFormat.WebP))
    }
}
