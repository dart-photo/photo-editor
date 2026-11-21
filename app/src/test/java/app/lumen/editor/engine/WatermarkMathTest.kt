package app.lumen.editor.engine

import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.TextLayer
import app.lumen.editor.model.Watermark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatermarkMathTest {
    // Text blocks measure 0.1 × 0.02, logos 0.15 × 0.05 (normalised half extents).
    private val measure: (Layer) -> LayerMath.Extent = { if (it is TextLayer) LayerMath.Extent(0.1f, 0.02f) else LayerMath.Extent(0.15f, 0.05f) }
    private var n = 0
    private val ids = { "id${n++}" }

    @Test fun textOnlyAtBottomRightOnASquare() {
        val l = WatermarkMath.layers(Watermark(id = "w", text = "Lumen", margin = 0.04f), null, 1f, ids, measure)
        val t = l.single() as TextLayer
        assertEquals(1f - 0.04f - 0.1f, t.cx, 1e-5f)
        assertEquals(1f - 0.04f - 0.02f, t.cy, 1e-5f)
        assertEquals(2, t.align)
        assertEquals("Lumen", t.text)
    }

    @Test fun marginUsesTheShortSideOnWideOutputs() {
        // 2:1 output: a margin of 0.04 of the short side is 0.02 of the width.
        val t = WatermarkMath.layers(Watermark(id = "w", text = "a", corner = "tl", margin = 0.04f), null, 2f, ids, measure).single()
        assertEquals(0.02f + 0.1f, t.cx, 1e-5f)
        assertEquals(0.04f + 0.02f, t.cy, 1e-5f)
        assertEquals(0, (t as TextLayer).align)
    }

    @Test fun logoSitsAboveTheTextAtBottomCorners() {
        val l = WatermarkMath.layers(Watermark(id = "w", text = "a", logo = "logo.png", corner = "bl"), "/draft/logo", 1f, ids, measure)
        val logo = l.first { it is ImageLayer } as ImageLayer
        val text = l.first { it is TextLayer }
        assertEquals("/draft/logo", logo.source)
        assertTrue(logo.cy + 0.05f < text.cy - 0.02f)
        assertEquals(0.04f + 0.15f, logo.cx, 1e-5f)
        assertEquals(0.04f + 0.1f, text.cx, 1e-5f)
    }

    @Test fun logoSitsAboveTheTextAtTopCornersToo() {
        val l = WatermarkMath.layers(Watermark(id = "w", text = "a", logo = "logo.png", corner = "tr"), "/l", 1f, ids, measure)
        val logo = l.first { it is ImageLayer }
        val text = l.first { it is TextLayer }
        assertEquals(0.04f + 0.05f, logo.cy, 1e-5f)
        assertTrue(text.cy > logo.cy)
        assertEquals(1f - 0.04f - 0.15f, logo.cx, 1e-5f)
    }

    @Test fun centreStacksAroundTheMiddle() {
        val l = WatermarkMath.layers(Watermark(id = "w", text = "a", logo = "logo.png", corner = "center"), "/l", 1f, ids, measure)
        val logo = l.first { it is ImageLayer }
        val text = l.first { it is TextLayer }
        assertEquals(0.5f, logo.cx); assertEquals(0.5f, text.cx)
        assertEquals(1f, (logo.cy - 0.05f) + (text.cy + 0.02f), 1e-5f)
    }

    @Test fun logoOnlyWhenNoText() {
        val l = WatermarkMath.layers(Watermark(id = "w", text = " ", logo = "logo.png"), "/l", 1f, ids, measure)
        assertEquals(1, l.size)
        assertTrue(l.single() is ImageLayer)
        // No logo path (file missing) and no text: nothing to insert.
        assertTrue(WatermarkMath.layers(Watermark(id = "w", text = "", logo = "logo.png"), null, 1f, ids, measure).isEmpty())
    }

    @Test fun opacitySizeAndColourCarryOver() {
        val w = Watermark(id = "w", text = "a", logo = "x", opacity = 0.5f, size = 0.3f, color = 0xFF000000)
        val l = WatermarkMath.layers(w, "/l", 1f, ids, measure)
        assertTrue(l.all { it.opacity == 0.5f })
        assertEquals(0.3f, (l.first { it is ImageLayer } as ImageLayer).scale)
        val t = l.first { it is TextLayer } as TextLayer
        assertEquals(0xFF000000, t.color)
        assertEquals(0.3f * WatermarkMath.TEXT_RATIO, t.scale, 1e-6f)
    }

    @Test fun clampRepairsBadValues() {
        val c = WatermarkMath.clamp(Watermark(id = "w", corner = "middle", opacity = 3f, size = Float.NaN, margin = -1f))
        assertEquals("br", c.corner); assertEquals(1f, c.opacity); assertEquals(0.25f, c.size); assertEquals(0f, c.margin)
    }

    @Test fun layersGetFreshIds() {
        val l = WatermarkMath.layers(Watermark(id = "w", text = "a", logo = "x"), "/l", 1f, ids, measure)
        assertEquals(2, l.map { it.id }.toSet().size)
    }
}
