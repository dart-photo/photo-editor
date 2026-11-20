package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.Stroke
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionMaskTest {
    private fun px(mask: ByteArray, ch: Int, u: Float, v: Float): Int {
        val x = (u * RegionMask.TEX).toInt().coerceIn(0, RegionMask.TEX - 1)
        val y = (v * RegionMask.TEX).toInt().coerceIn(0, RegionMask.TEX - 1)
        return mask[(y * RegionMask.TEX + x) * 4 + ch].toInt() and 0xFF
    }

    @Test fun clampAllKeepsFirstFour() {
        val nine = List(9) { MaskedRegion(x = it / 10f) }
        val out = RegionMask.clampAll(nine)
        assertEquals(MaskedRegion.MAX, out.size)
        assertEquals(0f, out[0].x, 0f)
        assertEquals(0.3f, out[3].x, 1e-6f)
    }

    @Test fun clampRepairsCorruptValues() {
        val c = RegionMask.clamp(
            MaskedRegion(
                kind = "from-the-future", x = Float.NaN, y = 9f, x2 = Float.POSITIVE_INFINITY, rx = 0f, ry = Float.NaN,
                rotation = Float.NaN, feather = 5f, exposure = Float.NaN, contrast = 7f, clarity = -7f,
            ),
        )
        assertEquals("radial", c.kind)
        assertEquals(MaskedRegion().x, c.x, 0f)
        assertEquals(1.5f, c.y, 0f)
        assertEquals(MaskedRegion().x2, c.x2, 0f)
        assertEquals(0.02f, c.rx, 0f)
        assertEquals(MaskedRegion().ry, c.ry, 0f)
        assertEquals(0f, c.rotation, 0f)
        assertEquals(1f, c.feather, 0f)
        assertEquals(0f, c.exposure, 0f)
        assertEquals(1f, c.contrast, 0f)
        assertEquals(-1f, c.clarity, 0f)
    }

    @Test fun clampKeepsKnownKinds() {
        for (k in listOf("radial", "linear", "brush")) assertEquals(k, RegionMask.clamp(MaskedRegion(kind = k)).kind)
    }

    @Test fun radialCentreIsOneFarIsZeroAndZeroRadiusIsFinite() {
        val r = MaskedRegion(kind = "radial", x = 0.5f, y = 0.5f, rx = 0.2f, ry = 0.2f, feather = 0.5f)
        assertEquals(1f, RegionMask.weight(r, 0.5f, 0.5f, 1.5f), 1e-6f)
        assertEquals(0f, RegionMask.weight(r, 0.99f, 0.99f, 1.5f), 1e-6f)
        val flat = RegionMask.clamp(r.copy(rx = 0f, ry = 0f, feather = 0f))
        for (u in listOf(0f, 0.3f, 0.5f, 1f)) assertFalse(RegionMask.weight(flat, u, u, 1f).isNaN())
    }

    @Test fun radialIsRoundOnWideSource() {
        // 2:1 source, radius 0.25 of the short side: horizontally that is 0.125 uv, vertically 0.25 uv.
        val r = MaskedRegion(kind = "radial", x = 0.5f, y = 0.5f, rx = 0.25f, ry = 0.25f, feather = 0.1f)
        assertEquals(1f, RegionMask.weight(r, 0.5f + 0.1f, 0.5f, 2f), 1e-6f)
        assertEquals(0f, RegionMask.weight(r, 0.5f + 0.2f, 0.5f, 2f), 1e-6f)
        assertEquals(1f, RegionMask.weight(r, 0.5f, 0.5f + 0.2f, 2f), 1e-6f)
    }

    @Test fun linearIsOneBeforeZeroAfterAndMonotonic() {
        val r = MaskedRegion(kind = "linear", x = 0.5f, y = 0.3f, x2 = 0.5f, y2 = 0.7f)
        assertEquals(1f, RegionMask.weight(r, 0.5f, 0.1f, 1f), 1e-6f)
        assertEquals(0f, RegionMask.weight(r, 0.5f, 0.9f, 1f), 1e-6f)
        var prev = 1f
        var v = 0.3f
        while (v <= 0.7f) {
            val w = RegionMask.weight(r, 0.5f, v, 1f)
            assertTrue(w <= prev + 1e-6f)
            prev = w
            v += 0.02f
        }
        val mid = RegionMask.weight(r, 0.5f, 0.5f, 1f)
        assertTrue(mid > 0f && mid < 1f)
    }

    @Test fun invertIsTheComplement() {
        val rnd = Random(7)
        for (kind in listOf("radial", "linear")) {
            val r = MaskedRegion(kind = kind, x = 0.4f, y = 0.4f, x2 = 0.7f, y2 = 0.8f, rotation = 30f)
            repeat(20) {
                val u = rnd.nextFloat()
                val v = rnd.nextFloat()
                val a = RegionMask.weight(r, u, v, 1.3f)
                val b = RegionMask.weight(r.copy(invert = true), u, v, 1.3f)
                assertEquals(1f, a + b, 1e-6f)
            }
        }
        val mask = FloatArray(RegionMask.TEX * RegionMask.TEX) { rnd.nextFloat() }
        val br = MaskedRegion(kind = "brush")
        repeat(20) {
            val u = rnd.nextFloat()
            val v = rnd.nextFloat()
            assertEquals(1f, RegionMask.weight(br, u, v, 1f, mask) + RegionMask.weight(br.copy(invert = true), u, v, 1f, mask), 1e-6f)
        }
    }

    @Test fun brushWithoutMaskIsZero() {
        assertEquals(0f, RegionMask.weight(MaskedRegion(kind = "brush"), 0.5f, 0.5f, 1f, null), 0f)
    }

    @Test fun rasterizeStrokePaintsOwnChannelOnly() {
        val stroke = Stroke(width = 0.1f, points = listOf(0.3f, 0.5f, 0.7f, 0.5f))
        val regions = listOf(MaskedRegion(kind = "brush", strokes = listOf(stroke)), MaskedRegion(kind = "radial"))
        val m = RegionMask.rasterize(regions, 1f)
        assertEquals(RegionMask.TEX * RegionMask.TEX * 4, m.size)
        assertTrue(px(m, 0, 0.5f, 0.5f) > 0)
        assertEquals(0, px(m, 0, 0.02f, 0.02f))
        assertEquals(0, px(m, 1, 0.5f, 0.5f))
    }

    @Test fun eraserStrokeRemovesPaint() {
        val paint = Stroke(width = 0.1f, points = listOf(0.3f, 0.5f, 0.7f, 0.5f))
        val erase = paint.copy(brush = "eraser")
        val m = RegionMask.rasterize(listOf(MaskedRegion(kind = "brush", strokes = listOf(paint, erase))), 1f)
        assertEquals(0, px(m, 0, 0.5f, 0.5f))
    }

    @Test fun rasterizeSurvivesCorruptStrokes() {
        val bad = Stroke(width = Float.NaN, points = listOf(Float.NaN, 0.5f, 0.5f, Float.POSITIVE_INFINITY, 0.5f, 0.5f))
        val m = RegionMask.rasterize(listOf(MaskedRegion(kind = "brush", strokes = listOf(bad))), Float.NaN)
        assertEquals(RegionMask.TEX * RegionMask.TEX * 4, m.size)
    }

    @Test fun weightSamplesRasterisedMask() {
        val stroke = Stroke(width = 0.2f, points = listOf(0.5f, 0.5f, 0.5f, 0.5f))
        val r = MaskedRegion(kind = "brush", strokes = listOf(stroke))
        val ch = RegionMask.channel(RegionMask.rasterize(listOf(r), 1f), 0)
        assertTrue(RegionMask.weight(r, 0.5f, 0.5f, 1f, ch) > 0.9f)
        assertEquals(0f, RegionMask.weight(r, 0.05f, 0.05f, 1f, ch), 1e-6f)
    }

    @Test fun brushFollowsSourceWhenCropChanges() {
        // The same output-space stroke lands on different source pixels per crop; the mask stays in source uv.
        val out = Stroke(width = 0.05f, points = listOf(0f, 0f, 0.02f, 0.02f))
        val crop = CropState(left = 0.5f, top = 0.5f, right = 1f, bottom = 1f)
        val src = MosaicMask.toSource(out, 1000, 1000, crop)
        val m = RegionMask.rasterize(listOf(MaskedRegion(kind = "brush", strokes = listOf(src))), 1f)
        assertTrue(px(m, 0, 0.51f, 0.51f) > 0)
        assertEquals(0, px(m, 0, 0.05f, 0.05f))
    }

    @Test fun subjectKindSurvivesClamp() {
        assertEquals("subject", RegionMask.clamp(MaskedRegion(kind = "subject")).kind)
    }

    @Test fun filterIsClamped() {
        assertEquals(1f, RegionMask.clamp(MaskedRegion(filter = 4f)).filter, 0f)
        assertEquals(-1f, RegionMask.clamp(MaskedRegion(filter = -4f)).filter, 0f)
        assertEquals(0f, RegionMask.clamp(MaskedRegion(filter = Float.NaN)).filter, 0f)
        assertEquals(0.3f, RegionMask.clamp(MaskedRegion(filter = 0.3f)).filter, 0f)
    }

    @Test fun subjectWeightReadsTheMask() {
        val r = MaskedRegion(kind = "subject")
        assertEquals(0.7f, RegionMask.weight(r, 0.5f, 0.5f, 1f, subject = 0.7f), 1e-6f)
        assertEquals(0.3f, RegionMask.weight(r.copy(invert = true), 0.5f, 0.5f, 1f, subject = 0.7f), 1e-6f)
    }

    @Test fun subjectWithoutMaskHasNoWeight() {
        val r = MaskedRegion(kind = "subject")
        assertEquals(0f, RegionMask.weight(r, 0.5f, 0.5f, 1f), 0f)
        assertEquals(0f, RegionMask.weight(r.copy(invert = true), 0.5f, 0.5f, 1f), 0f)
    }

    @Test fun filterScaleMaths() {
        assertEquals(1f, RegionMask.filterScale(emptyList(), 0.5f, 0.5f, 1f), 0f)
        val off = MaskedRegion(kind = "radial", x = 0.5f, y = 0.5f, rx = 1f, ry = 1f, filter = -1f)
        assertEquals(0f, RegionMask.filterScale(listOf(off), 0.5f, 0.5f, 1f), 1e-6f)
        assertEquals(0.5f, RegionMask.filterScale(listOf(off.copy(filter = -0.5f)), 0.5f, 0.5f, 1f), 1e-6f)
        assertEquals(2f, RegionMask.filterScale(listOf(off.copy(filter = 1f), off.copy(filter = 1f)), 0.5f, 0.5f, 1f), 1e-6f)
        // Outside the region (weight 0) nothing changes.
        val far = off.copy(rx = 0.02f, ry = 0.02f, feather = 0f)
        assertEquals(1f, RegionMask.filterScale(listOf(far), 0.95f, 0.95f, 1f), 1e-6f)
        // Subject regions use the given mask value; no mask means no weight.
        val subj = MaskedRegion(kind = "subject", filter = -1f)
        assertEquals(0.25f, RegionMask.filterScale(listOf(subj), 0.5f, 0.5f, 1f, subject = 0.75f), 1e-6f)
        assertEquals(1f, RegionMask.filterScale(listOf(subj), 0.5f, 0.5f, 1f, subject = null), 0f)
    }
}
