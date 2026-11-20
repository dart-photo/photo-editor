package app.lumen.editor.engine

import app.lumen.editor.model.BokehState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BokehLookTest {
    @Test fun clampRepairsUnknownModeAndShape() {
        val c = BokehLook.clamp(BokehState(mode = "x", shape = "zigzag"))
        assertEquals("dslr", c.mode)
        assertEquals("disc", c.shape)
    }

    @Test fun clampKeepsKnownValues() {
        val c = BokehLook.clamp(BokehState(mode = "classic", shape = "star", amount = 0.7f))
        assertEquals("classic", c.mode)
        assertEquals("star", c.shape)
        assertEquals(0.7f, c.amount, 0f)
    }

    @Test fun clampRepairsNanAndRange() {
        val d = BokehState()
        val c = BokehLook.clamp(BokehState(amount = Float.NaN, range = 5f, feather = -2f, highlight = Float.NaN))
        assertEquals(d.amount, c.amount, 0f)
        assertEquals(1f, c.range, 0f)
        assertEquals(0f, c.feather, 0f)
        assertEquals(d.highlight, c.highlight, 0f)
    }

    @Test fun clampDropsBadFocus() {
        assertNull(BokehLook.clamp(BokehState(focusX = Float.NaN, focusY = 0.5f)).focusX)
        assertNull(BokehLook.clamp(BokehState(focusX = -1f, focusY = 2f)).focusY)
        assertNull(BokehLook.clamp(BokehState(focusX = 0.5f, focusY = 1.5f)).focusX)
        val ok = BokehLook.clamp(BokehState(focusX = 0.25f, focusY = 0.75f))
        assertEquals(0.25f, ok.focusX!!, 0f)
        assertEquals(0.75f, ok.focusY!!, 0f)
    }

    @Test fun identityWithoutFieldOrAmount() {
        assertTrue(BokehLook.isIdentity(BokehState(amount = 0.8f), hasField = false))
        assertTrue(BokehLook.isIdentity(BokehState(amount = 0f), hasField = true))
        assertFalse(BokehLook.isIdentity(BokehState(amount = 0.5f), hasField = true))
    }

    @Test fun shapeCodes() {
        assertEquals(7, BokehLook.SHAPES.size)
        BokehLook.SHAPES.forEachIndexed { i, s -> assertEquals(i, BokehLook.shapeCode(s)) }
        assertEquals(0, BokehLook.shapeCode("nope"))
    }

    @Test fun cocInsideRangeIsSharp() {
        assertEquals(0f, BokehLook.coc(0.55f, 0.5f, 0.2f, 0f, 0f), 0f)
        assertEquals(0f, BokehLook.coc(0.4f, 0.5f, 0.2f, 0f, 0f), 1e-6f)
    }

    @Test fun cocFarIsFullyBlurred() {
        assertEquals(1f, BokehLook.coc(0f, 1f, 0.1f, 0f, 0f), 1e-6f)
    }

    @Test fun cocKeepAndForce() {
        assertEquals(0f, BokehLook.coc(0f, 1f, 0.1f, 1f, 0f), 0f)
        assertEquals(1f, BokehLook.coc(0.5f, 0.5f, 0.1f, 0f, 1f), 0f)
        assertEquals(1f, BokehLook.coc(0.5f, 0.5f, 0.1f, 1f, 1f), 0f)
    }

    @Test fun cocGrowsWithDistance() {
        val a = BokehLook.coc(0.6f, 0.5f, 0.1f, 0f, 0f)
        val b = BokehLook.coc(0.7f, 0.5f, 0.1f, 0f, 0f)
        assertTrue(a in 0f..1f && b > a)
    }

    @Test fun gatherWeightSharpSampleDoesNotBleed() {
        assertEquals(1f, BokehLook.gatherWeight(1f, 0.5f), 1e-6f)
        assertEquals(0f, BokehLook.gatherWeight(0.1f, 1f), 1e-6f)
        assertEquals(1f, BokehLook.gatherWeight(0f, 0f), 1e-6f)
        val mid = BokehLook.gatherWeight(0.925f, 1f)
        assertTrue(mid > 0f && mid < 1f)
    }

    @Test fun insideCentreAlways() {
        for (c in 0 until BokehLook.SHAPES.size) assertTrue("shape $c", BokehLook.inside(c, 0f, 0f))
    }

    @Test fun insideDiscVsStar() {
        val disc = BokehLook.shapeCode("disc")
        val star = BokehLook.shapeCode("star")
        assertTrue(BokehLook.inside(disc, 0.99f, 0f))
        assertFalse(BokehLook.inside(star, 0.99f, 0f))
        assertFalse(BokehLook.inside(disc, 0.8f, 0.8f))
        // The top tip of the star reaches the rim (y points down).
        assertTrue(BokehLook.inside(star, 0f, -0.95f))
    }

    @Test fun insideHeart() {
        val heart = BokehLook.shapeCode("heart")
        assertFalse(BokehLook.inside(heart, 0f, -0.7f)) // above the notch between the lobes
        assertTrue(BokehLook.inside(heart, 0f, -0.4f))
        assertTrue(BokehLook.inside(heart, 0.45f, -0.4f))
        assertTrue(BokehLook.inside(heart, -0.45f, -0.4f))
        assertTrue(BokehLook.inside(heart, 0f, 0.7f)) // lower tip
        assertFalse(BokehLook.inside(heart, 0.8f, 0.6f))
    }

    @Test fun insideHexagon() {
        val hex = BokehLook.shapeCode("hexagon")
        assertTrue(BokehLook.inside(hex, 0.99f, 0f))
        assertFalse(BokehLook.inside(hex, 0.7f, 0.7f))
        assertTrue(BokehLook.inside(hex, 0f, 0.8f))
    }

    @Test
    fun crossesFocusOnlyWhenTheStepSpansTheSharpBand() {
        // Subject at the focus next to a far background: a real edge, stays sharp.
        assertFalse(BokehLook.crossesFocus(lo = 0.1f, hi = 0.8f, focus = 0.8f, range = 0.15f))
        // Near subject next to a far background with the focus in between: the interpolated step must blur.
        assertTrue(BokehLook.crossesFocus(lo = 0.1f, hi = 0.9f, focus = 0.5f, range = 0.15f))
        assertFalse(BokehLook.crossesFocus(lo = 0.45f, hi = 0.55f, focus = 0.5f, range = 0.15f))
    }
}
