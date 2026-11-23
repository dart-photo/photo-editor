package app.lumen.editor.ui.common

import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ViewZoom
import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomFrameTest {
    @Test fun tallFrameFitsTheHeightOfAWideArea() {
        val f = ZoomFrameMath.fit(360f, 300f, 9f / 16f)
        assertEquals(300f, f.height, 1e-3f); assertEquals(168.75f, f.width, 1e-3f)
        assertEquals((360f - 168.75f) / 2f, f.left, 1e-3f)
    }

    @Test fun badRatioFallsBackToSquare() {
        val f = ZoomFrameMath.fit(360f, 300f, Float.NaN)
        assertEquals(300f, f.width, 1e-3f); assertEquals(300f, f.height, 1e-3f)
    }

    @Test fun layerTransformPutsTheFrameWhereViewZoomSays() {
        // The frame layer scales about its centre and moves by the pan; the drawn box must match ViewZoom.box.
        val fit = ZoomFrameMath.fit(400f, 600f, 1f)
        val z = ViewZoom.step(fit, 400f, 600f, ViewZoom.State(), 2f).copy(panX = 30f, panY = -20f)
        val clamped = ViewZoom.clamp(fit, 400f, 600f, z)
        val (s, tx, ty) = ZoomFrameMath.layer(clamped)
        val cx = fit.left + fit.width / 2f + tx
        val cy = fit.top + fit.height / 2f + ty
        val drawn = Geometry.Box(cx - fit.width * s / 2f, cy - fit.height * s / 2f, fit.width * s, fit.height * s)
        val want = ViewZoom.box(fit, 400f, 600f, clamped)
        assertEquals(want.left, drawn.left, 1e-3f); assertEquals(want.top, drawn.top, 1e-3f)
        assertEquals(want.width, drawn.width, 1e-3f); assertEquals(want.height, drawn.height, 1e-3f)
    }
}
