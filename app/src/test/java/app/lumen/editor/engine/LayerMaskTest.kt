package app.lumen.editor.engine

import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerMaskTest {
    @Test fun unknownNameFallsBackToNone() {           // Review Focus 3
        assertEquals("none", LayerMask.nameOrNone("bogus"))
        assertEquals("heart", LayerMask.nameOrNone("heart"))
    }

    @Test fun noneHasNoOutline() = assertNull(LayerMask.outline("none"))

    @Test fun unknownHasNoOutline() = assertNull(LayerMask.outline("bogus"))

    @Test fun otherMasksHaveValidOutlines() {
        for (n in LayerMask.NAMES.filter { it != "none" }) {
            val o = LayerMask.outline(n)
            assertNotNull(n, o)
            assertEquals("$n even", 0, o!!.size % 2)
            assertTrue("$n has >= 8 floats", o.size >= 8)
            assertTrue("$n in box", o.all { it in -0.5f..0.5f })
        }
    }

    @Test fun clampRepairsMaskOnAllLayerTypes() {
        val layers = listOf(
            TextLayer(id = "t", text = "A", mask = "bogus", maskFeather = 9f),
            ImageLayer(id = "i", source = "/x", mask = "bogus", maskFeather = -1f),
            PaintLayer(id = "p", mask = "bogus", maskFeather = Float.NaN),
            ShapeLayer(id = "s", mask = "bogus", maskFeather = 0.9f),
        )
        for (l in layers) {
            val c = LayerMath.clamp(l)
            assertEquals("none", c.mask)
            assertTrue(c.maskFeather in 0f..0.5f)
        }
        assertEquals(0.5f, LayerMath.clamp(layers[0]).maskFeather)
        assertEquals(0f, LayerMath.clamp(layers[1]).maskFeather)
        assertEquals(0f, LayerMath.clamp(layers[2]).maskFeather)
        assertEquals("star", LayerMath.clamp(ShapeLayer(id = "s", mask = "star")).mask)
    }
}
