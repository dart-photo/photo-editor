package app.lumen.editor.engine

import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.MagnifierLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerMathTest {
    private val t = TextLayer(id = "t", text = "A")
    private val ext: (Layer) -> LayerMath.Extent = { LayerMath.Extent(0.1f, 0.05f) }

    @Test fun moveClampsCentreInsideImage() {
        val m = LayerMath.move(t, 2f, -3f); assertEquals(1f, m.cx); assertEquals(0f, m.cy)
    }
    @Test fun clampRepairsNaNAndOutOfRange() {          // Review Focus 4
        val c = LayerMath.clamp(t.copy(cx = Float.NaN, scale = 9f, opacity = -1f)) as TextLayer
        assertEquals(0.5f, c.cx); assertEquals(0.5f, c.scale); assertEquals(0f, c.opacity)
    }
    @Test fun imageScaleRange() {
        assertEquals(0.05f, LayerMath.clamp(ImageLayer(id = "i", source = "/x", scale = 0f)).scale)
        assertEquals(3f, LayerMath.clamp(ImageLayer(id = "i", source = "/x", scale = 10f)).scale)
    }
    @Test fun rotationSnapsNearRightAngles() {
        assertEquals(90f, LayerMath.transform(t.copy(rotation = 86f), 1f, 2f).rotation)
        assertEquals(45f, LayerMath.transform(t.copy(rotation = 40f), 1f, 5f).rotation)
    }
    @Test fun hitTestReturnsTopmostAndRespectsRotation() {
        val a = t.copy(id = "a"); val b = t.copy(id = "b")
        assertEquals("b", LayerMath.hitTest(listOf(a, b), 0.5f, 0.5f, 1f, ext))
        assertNull(LayerMath.hitTest(listOf(a), 0.5f, 0.62f, 1f, ext))
        assertEquals("a", LayerMath.hitTest(listOf(a.copy(rotation = 90f)), 0.5f, 0.58f, 1f, ext))
    }
    @Test fun shapeClampRepairsDegenerateValues() {     // Review Focus 1
        val c = LayerMath.clamp(ShapeLayer(id = "s", aspect = 0f, scale = 99f, strokeWidth = Float.NaN)) as ShapeLayer
        assertEquals(0.2f, c.aspect); assertEquals(2f, c.scale); assertEquals(0f, c.strokeWidth)
    }
    @Test fun shapeMovesAndTransforms() {
        val s = ShapeLayer(id = "s")
        assertEquals(1f, LayerMath.move(s, 2f, 0f).cx)
        val r = LayerMath.transform(s, 2f, 90f) as ShapeLayer
        assertEquals(0.6f, r.scale); assertEquals(90f, r.rotation)
    }
    @Test fun unknownBlendAndTileGapAreRepaired() {
        assertEquals("normal", LayerMath.clamp(t.copy(blend = "bogus")).blend)
        assertEquals(0.5f, (LayerMath.clamp(t.copy(tileGap = 9f)) as TextLayer).tileGap)
        assertEquals(0.15f, (LayerMath.clamp(t.copy(tileGap = Float.NaN)) as TextLayer).tileGap)
    }
    @Test fun reorderMovesAndClampsIndex() {
        val l = listOf(t.copy(id = "a"), t.copy(id = "b"), t.copy(id = "c"))
        assertEquals(listOf("b", "c", "a"), LayerMath.reorder(l, "a", 99).map { it.id })
    }

    @Test fun outlineWidthClamped() {
        val img = ImageLayer(id = "i", source = "/x")
        assertEquals(0f, (LayerMath.clamp(img.copy(outlineWidth = Float.NaN)) as ImageLayer).outlineWidth)
        assertEquals(0.15f, (LayerMath.clamp(img.copy(outlineWidth = 2f)) as ImageLayer).outlineWidth)
        assertEquals(0f, (LayerMath.clamp(img.copy(outlineWidth = -1f)) as ImageLayer).outlineWidth)
    }
    @Test fun withBehindSetsFlagOnEveryType() {
        val img = ImageLayer(id = "i", source = "/x")
        val sh = ShapeLayer(id = "s")
        assertEquals(true, LayerMath.withBehind(t, true).behindSubject)
        assertEquals(true, LayerMath.withBehind(img, true).behindSubject)
        assertEquals(true, LayerMath.withBehind(sh, true).behindSubject)
        assertEquals(false, LayerMath.withBehind(sh.copy(behindSubject = true), false).behindSubject)
    }

    @Test fun batch27TextFieldsClamped() {
        val c = LayerMath.clamp(t.copy(arc = 3f, glow = -1f, tailX = 9f, tailY = Float.NaN, bubble = "blob")) as TextLayer
        assertEquals(1f, c.arc); assertEquals(0f, c.glow); assertEquals(3f, c.tailX); assertEquals(1.6f, c.tailY)
        assertEquals("none", c.bubble)
        val d = LayerMath.clamp(t.copy(arc = Float.NaN, glow = 2f, bubble = "shout")) as TextLayer
        assertEquals(0f, d.arc); assertEquals(1f, d.glow); assertEquals("shout", d.bubble)
    }
    @Test fun magnifierClampedAndMoved() {
        val m = LayerMath.clamp(MagnifierLayer(id = "m", sx = 2f, sy = Float.NaN, zoom = 9f, scale = 0f, cx = -1f, rotation = 30f, blend = "multiply", mask = "heart")) as MagnifierLayer
        assertEquals(1f, m.sx); assertEquals(0.5f, m.sy); assertEquals(4f, m.zoom); assertEquals(0.04f, m.scale); assertEquals(0f, m.cx)
        // A circle has no rotation, blend or mask: they would only confuse the zoomed picture.
        assertEquals(0f, m.rotation); assertEquals("normal", m.blend); assertEquals("none", m.mask)
        assertEquals(1.5f, (LayerMath.clamp(m.copy(zoom = 1f)) as MagnifierLayer).zoom)
        val moved = LayerMath.move(MagnifierLayer(id = "m"), 0.1f, 0f) as MagnifierLayer
        assertEquals(0.85f, moved.cx, 1e-6f); assertEquals(0.5f, moved.sx)
        assertEquals(false, LayerMath.withBehind(MagnifierLayer(id = "m"), true).behindSubject)
        val grown = LayerMath.transform(MagnifierLayer(id = "m"), 2f, 45f) as MagnifierLayer
        assertEquals(0.32f, grown.scale, 1e-6f); assertEquals(0f, grown.rotation)
    }

    // Cut-out eraser: a touch on the output maps into the picture's own 0..1 frame, through move, size, turn and flip.
    @Test fun outputPointMapsIntoTheImageFrame() {
        val l = app.lumen.editor.model.ImageLayer(id = "a", source = "s", cx = 0.5f, cy = 0.5f, scale = 0.5f)
        // 1000 × 800 output, image 2:1 → drawn 500 × 250 px around the centre.
        val (u0, v0) = LayerMath.toImage(l, 2f, 1000f, 800f, 0.5f, 0.5f)
        assertEquals(0.5f, u0, 1e-4f); assertEquals(0.5f, v0, 1e-4f)
        val (u1, v1) = LayerMath.toImage(l, 2f, 1000f, 800f, (500f + 250f) / 1000f, (400f + 125f) / 800f)
        assertEquals(1f, u1, 1e-4f); assertEquals(1f, v1, 1e-4f)
        // Turned 90° clockwise: the image's right edge now points down.
        val turned = l.copy(rotation = 90f)
        val (u2, v2) = LayerMath.toImage(turned, 2f, 1000f, 800f, 0.5f, (400f + 250f) / 800f)
        assertEquals(1f, u2, 1e-4f); assertEquals(0.5f, v2, 1e-4f)
        // Mirrored: the left of the screen is the image's right.
        val flipped = l.copy(flipH = true)
        val (u3, _) = LayerMath.toImage(flipped, 2f, 1000f, 800f, (500f - 250f) / 1000f, 0.5f)
        assertEquals(1f, u3, 1e-4f)
    }

    // The list is drawn first to last, so the last layer is on top; users count from the top.
    @Test fun stackPositionCountsFromTheTop() {
        val l = listOf("a", "b", "c").map { app.lumen.editor.model.TextLayer(id = it, text = it) }
        assertEquals(3 to 3, LayerMath.stackPosition(l, "a"))
        assertEquals(1 to 3, LayerMath.stackPosition(l, "c"))
        assertEquals(null, LayerMath.stackPosition(l, "x"))
        // Raising "a" once puts it in the middle; raising the top layer changes nothing.
        assertEquals(listOf("b", "a", "c"), LayerMath.raise(l, "a").map { it.id })
        assertEquals(listOf("a", "b", "c"), LayerMath.raise(l, "c").map { it.id })
        assertEquals(listOf("a", "c", "b"), LayerMath.lower(l, "c").map { it.id })
        assertEquals(listOf("a", "b", "c"), LayerMath.lower(l, "a").map { it.id })
    }
}
