package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.HairState
import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HairUiTest {
    private fun stroke(vararg pts: Float, brush: String = "solid") = Stroke(brush = brush, width = 0.05f, points = pts.toList())

    @Test fun pickColorSetsSlotZero() {
        val s = pickHairColor(HairState(amount = 0.3f), 0, 0xFF112233L)
        assertEquals(0xFF112233L, s.color)
        assertEquals(HairState().color2, s.color2)
        assertEquals(0.3f, s.amount, 0f)
    }

    @Test fun pickColorSetsSlotOne() {
        val s = pickHairColor(HairState(amount = 0.3f), 1, 0xFF445566L)
        assertEquals(0xFF445566L, s.color2)
        assertEquals(HairState().color, s.color)
    }

    @Test fun pickColorFromZeroAmountTurnsItOn() {
        assertEquals(HAIR_PICK_AMOUNT, pickHairColor(HairState(amount = 0f), 0, 0xFFFF0000L).amount, 0f)
        assertEquals(HAIR_PICK_AMOUNT, pickHairColor(HairState(amount = 0f), 1, 0xFFFF0000L).amount, 0f)
    }

    @Test fun pickColorKeepsOtherFields() {
        val base = HairState(maskId = "m", mode = "gradient", gloss = 0.4f, amount = 0.9f, strokes = listOf(stroke(0.1f, 0.1f)))
        assertEquals(base.copy(color = 0xFF00FF00L), pickHairColor(base, 0, 0xFF00FF00L))
    }

    @Test fun pickColorUnknownSlotActsAsColour() {
        assertEquals(0xFFAAAAAAL, pickHairColor(HairState(amount = 1f), 7, 0xFFAAAAAAL).color)
    }

    @Test fun pickModeKnownAndUnknown() {
        assertEquals("rainbow", pickMode(HairState(), "rainbow").mode)
        assertEquals("gradient", pickMode(HairState(), "gradient").mode)
        val base = HairState(mode = "gradient")
        assertSame(base, pickMode(base, "bogus"))
    }

    @Test fun pickModeKeepsOtherFields() {
        val base = HairState(maskId = "m", amount = 0.5f, gloss = 0.2f)
        assertEquals(base.copy(mode = "rainbow"), pickMode(base, "rainbow"))
    }

    @Test fun addStrokeAppends() {
        val a = stroke(0.1f, 0.1f, 0.2f, 0.2f)
        val b = stroke(0.3f, 0.3f, brush = "eraser")
        val s = addHairStroke(addHairStroke(HairState(), a), b)
        assertEquals(listOf(a, b), s.strokes)
    }

    @Test fun addStrokeIgnoresEmptyStroke() {
        val base = HairState()
        assertSame(base, addHairStroke(base, stroke()))
    }

    @Test fun removeLastDropsOnlyTheLast() {
        val a = stroke(0.1f, 0.1f)
        val b = stroke(0.2f, 0.2f)
        assertEquals(listOf(a), removeLastHairStroke(HairState(strokes = listOf(a, b))).strokes)
    }

    @Test fun removeLastOnEmptyIsNoOp() {
        val base = HairState(amount = 0.4f)
        assertSame(base, removeLastHairStroke(base))
    }

    @Test fun pickStyleTogglesAndKeepsAmount() {
        val a = pickHairStyle(HairState(), "curls")
        assertEquals("curls", a.style)
        assertEquals(0.6f, a.styleAmount, 0f)
        assertEquals("none", pickHairStyle(a, "curls").style)
        assertEquals("fluffy", pickHairStyle(a.copy(styleAmount = 0.3f), "fluffy").style)
        assertEquals(0.3f, pickHairStyle(a.copy(styleAmount = 0.3f), "fluffy").styleAmount, 0f)
        // A zero amount comes back at the default so the pick is visible.
        assertEquals(0.6f, pickHairStyle(a.copy(style = "none", styleAmount = 0f), "straight").styleAmount, 0f)
        assertSame(a, pickHairStyle(a, "bogus"))
    }

    @Test fun removeLastGrowStrokeLeavesCloneStrokes() {
        val heal = app.lumen.editor.model.CloneStroke(mode = "heal", points = listOf(0.1f, 0.1f))
        val grow = app.lumen.editor.model.CloneStroke(mode = "hair", points = listOf(0.5f, 0.5f), seed = 3)
        val c = app.lumen.editor.model.CloneState(listOf(grow, heal))
        assertEquals(listOf(heal), removeLastGrowStroke(c).strokes)
        val none = app.lumen.editor.model.CloneState(listOf(heal))
        assertSame(none, removeLastGrowStroke(none))
        assertEquals(true, hasGrowStrokes(c))
        assertEquals(false, hasGrowStrokes(none))
    }
}
