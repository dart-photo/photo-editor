package app.lumen.editor.engine

import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.Stroke
import app.lumen.editor.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeMathTest {
    @Test fun clampRepairs() { // Review Focus 1
        val s = StrokeMath.clamp(Stroke(width = 9f, opacity = -1f, points = listOf(0.5f, Float.NaN, 2f, -1f, 0.3f)))
        assertEquals(0.1f, s.width, 0f); assertEquals(0f, s.opacity, 0f); assertEquals(listOf(1f, 0f), s.points)
    }

    @Test fun clampSurvivesNanWidthAndOpacity() {
        val s = StrokeMath.clamp(Stroke(width = Float.NaN, opacity = Float.NaN))
        assertTrue(s.width.isFinite() && s.opacity.isFinite())
    }

    @Test fun appendSkipsNearDuplicates() {
        var s = Stroke(); s = StrokeMath.append(s, 0.5f, 0.5f); s = StrokeMath.append(s, 0.5005f, 0.5f); s = StrokeMath.append(s, 0.6f, 0.5f)
        assertEquals(4, s.points.size)
    }

    @Test fun appendIgnoresNan() {
        val s = StrokeMath.append(Stroke(), Float.NaN, 0.5f)
        assertTrue(s.points.isEmpty())
    }

    @Test fun simplifyKeepsEnds() {
        val pts = (0 until 2000).flatMap { listOf(it / 2000f, 0.5f) }
        val s = StrokeMath.simplify(Stroke(points = pts), 400)
        assertTrue(s.points.size <= 800); assertEquals(0f, s.points[0], 0f); assertEquals(1999 / 2000f, s.points[s.points.size - 2], 0f)
    }

    @Test fun simplifyLeavesShortStrokesAlone() {
        val s = Stroke(points = listOf(0.1f, 0.1f))
        assertEquals(s, StrokeMath.simplify(s, 400))
    }

    @Test fun addStrokeReusesTopPaintLayer() {
        var l = StrokeMath.addStroke(emptyList(), Stroke(points = listOf(0f, 0f, 1f, 1f))) { "p1" }
        l = StrokeMath.addStroke(l, Stroke(points = listOf(0f, 1f, 1f, 0f))) { "p2" }
        assertEquals(1, l.size); assertEquals(2, (l[0] as PaintLayer).strokes.size)
        l = l + TextLayer(id = "t", text = "x")
        l = StrokeMath.addStroke(l, Stroke(points = listOf(0f, 0f, 1f, 1f))) { "p3" }
        assertEquals(3, l.size); assertEquals("p3", l.last().id)
    }

    @Test fun undoRemovesStrokeThenLayer() {
        var l = StrokeMath.addStroke(emptyList(), Stroke(points = listOf(0f, 0f, 1f, 1f))) { "p" }
        l = StrokeMath.undoLastStroke(l); assertTrue(l.isEmpty()); assertTrue(StrokeMath.undoLastStroke(l).isEmpty())
    }

    @Test fun widthForZoomKeepsScreenSizeConstant() {
        assertEquals(0.01f, StrokeMath.widthForZoom(0.01f, 1f), 1e-6f)
        assertEquals(0.0025f, StrokeMath.widthForZoom(0.01f, 4f), 1e-6f)
        // Minimum slider width (0.002) at 8x zoom stays finer than 0.002 instead of clamping back up.
        assertEquals(0.00025f, StrokeMath.widthForZoom(0.002f, 8f), 1e-6f)
        assertEquals(0.01f, StrokeMath.widthForZoom(0.01f, Float.NaN), 1e-6f)
    }

    @Test fun minDistForZoomTightensWhenZoomedIn() {
        assertEquals(0.0015f, StrokeMath.minDistForZoom(1f), 1e-6f)
        assertEquals(0.000375f, StrokeMath.minDistForZoom(4f), 1e-6f)
    }

    @Test fun appendToBuffersWithoutDuplicates() {
        val pts = ArrayList<Float>()
        assertTrue(StrokeMath.appendTo(pts, 0.2f, 0.3f, 0.002f))
        assertTrue(!StrokeMath.appendTo(pts, 0.2005f, 0.3f, 0.002f))
        assertTrue(StrokeMath.appendTo(pts, 0.25f, 0.3f, 0.002f))
        assertEquals(4, pts.size)
    }
}
