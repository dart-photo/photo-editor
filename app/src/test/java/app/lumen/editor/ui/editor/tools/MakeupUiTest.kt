package app.lumen.editor.ui.editor.tools

import app.lumen.editor.R
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupMole
import app.lumen.editor.model.MakeupState
import app.lumen.editor.model.MakeupStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MakeupUiTest {
    private val itemGroups = MakeupGroup.entries.filter { it.get != null }

    @Test fun looksWithDistinctIds() {
        assertEquals(listOf("natural", "sweet", "peach", "classic", "smoky", "fresh", "pink_pearl", "glitter", "douyin"), MAKEUP_LOOKS.map { it.id })
        assertEquals(9, MAKEUP_LOOKS.map { it.label }.toSet().size)
    }

    @Test fun labelsAreStringResourceIds() {
        assertEquals(R.string.tb_makeup_g_looks, MakeupGroup.Looks.label)
        assertEquals(R.string.tb_makeup_look_sweet, MAKEUP_LOOKS.first { it.id == "sweet" }.label)
        assertEquals(listOf(R.string.tb_makeup_slot_main, R.string.tb_makeup_slot_ring), MakeupGroup.Lens.slots)
        assertEquals(R.string.tb_makeup_f_gloss, MakeupGroup.Lips.finishes.first { it.first == "gloss" }.second)
        assertEquals(R.string.tb_eraser, PEN_TYPES.first { it.first == "eraser" }.second)
        assertEquals(MakeupGroup.entries.size, MakeupGroup.entries.map { it.label }.toSet().size)
        assertTrue(MakeupGroup.entries.all { it.label != 0 })
    }

    @Test fun everyLookAtFullLevelHasLipsAndAnotherItem() {
        for (look in MAKEUP_LOOKS) {
            val m = applyLook(Makeup(), look.id, 1f)
            assertTrue(look.id, m.lips.amount > 0f)
            assertTrue(look.id, m.items().count { it.amount > 0f } >= 2)
            assertEquals(look.id, m.look)
            assertEquals(1f, m.lookLevel, 0f)
        }
    }

    @Test fun lookItemsUseKnownStylesFinishesAndColours() {
        for (look in MAKEUP_LOOKS) for (g in itemGroups) {
            val it = g.get!!(look.makeup)
            if (it.style.isNotEmpty()) assertTrue("${look.id} ${g.name} ${it.style}", g.styles.any { s -> s.first == it.style })
            if (it.finish.isNotEmpty()) assertTrue("${look.id} ${g.name} ${it.finish}", g.finishes.any { f -> f.first == it.finish })
            if (it.color != 0L) assertTrue("${look.id} ${g.name}", it.color in g.colors)
        }
    }

    @Test fun levelZeroIsEmptyExceptMoles() {
        val mole = MakeupMole(0.1f, 0.2f)
        for (look in MAKEUP_LOOKS) {
            val m = applyLook(Makeup(moles = listOf(mole)), look.id, 0f)
            assertTrue(look.id, m.items().none { it.amount > 0f })
            assertEquals(listOf(mole), m.moles)
        }
    }

    @Test fun applyLookScalesAmountsAndKeepsMoles() {
        val mole = MakeupMole(0.3f, 0.7f)
        val base = Makeup(lips = MakeupItem(amount = 1f), blush = MakeupItem(amount = 1f), moles = listOf(mole))
        val full = applyLook(base, "classic", 1f)
        val half = applyLook(base, "classic", 0.5f)
        assertEquals(listOf(mole), half.moles)
        assertEquals(full.lips.amount * 0.5f, half.lips.amount, 1e-6f)
        assertEquals("classic", half.look)
        assertEquals(0.5f, half.lookLevel, 0f)
        // Items of the previous makeup that the look does not use are switched off.
        assertEquals(0f, applyLook(base, "smoky", 1f).blush.amount, 0f)
    }

    @Test fun applyLookUnknownIdAndNan() {
        val m = Makeup(look = "x")
        assertSame(m, applyLook(m, "nope", 1f))
        assertEquals(0f, applyLook(Makeup(), "natural", Float.NaN).lips.amount, 0f)
        assertEquals(applyLook(Makeup(), "natural", 1f), applyLook(Makeup(), "natural", 9f))
    }

    @Test fun clearItemsKeepsMoles() {
        val mole = MakeupMole(0f, 0.5f)
        val m = clearItems(applyLook(Makeup(moles = listOf(mole)), "sweet", 1f))
        assertTrue(m.items().none { it.amount > 0f })
        assertEquals("", m.look)
        assertEquals(listOf(mole), m.moles)
    }

    @Test fun applyMakeupToAllKeepsBeautyOfTargets() {
        val own = Makeup(lips = MakeupItem(amount = 0.2f))
        val from = applyLook(Makeup(), "peach", 1f)
        val edits = listOf(FaceEdit(index = 0, smooth = 0.4f, makeup = own), FaceEdit(index = 2, slim = 0.3f))
        val out = applyMakeupToAll(edits, from)
        assertEquals(listOf(0, 2), out.map { it.index })
        assertTrue(out.all { it.makeup == from })
        assertEquals(0.4f, out[0].smooth, 0f)
        assertEquals(0.3f, out[1].slim, 0f)
    }

    @Test fun pickColorOnUnusedItemSetsAmountAndClearsLook() {
        val m = pickColor(applyLook(Makeup(), "natural", 1f).copy(lips = MakeupItem()), MakeupGroup.Lips, 0, 0xFF112233L)
        assertEquals(0.6f, m.lips.amount, 0f)
        assertEquals(0xFF112233L, m.lips.color)
        assertEquals("", m.look)
        assertEquals(0f, m.lookLevel, 0f)
    }

    @Test fun pickKeepsAmountWhenAlreadyShown() {
        val m = pickStyle(Makeup(blush = MakeupItem(amount = 0.3f)), MakeupGroup.Blush, "wide")
        assertEquals(0.3f, m.blush.amount, 0f)
        assertEquals("wide", m.blush.style)
        assertEquals(0.6f, pickFinish(Makeup(), MakeupGroup.Lips, "gloss").lips.amount, 0f)
    }

    @Test fun pickColorSlots() {
        var m = pickColor(Makeup(), MakeupGroup.Shadow, 1, 0xFF0000FFL)
        m = pickColor(m, MakeupGroup.Shadow, 2, 0xFF00FF00L)
        assertEquals(0xFF0000FFL, m.shadow.color2)
        assertEquals(0xFF00FF00L, m.shadow.color3)
        assertEquals(0L, m.shadow.color)
        assertEquals(MakeupCatalog.SHADOW_COLORS[0], slotColor(m.shadow, 0, MakeupGroup.Shadow.colors))
    }

    @Test fun setAmountClampsAndNanIsOff() {
        assertEquals(1f, setAmount(Makeup(), MakeupGroup.Lips, 4f).lips.amount, 0f)
        assertEquals(0f, setAmount(Makeup(), MakeupGroup.Lips, Float.NaN).lips.amount, 0f)
    }

    @Test fun groupStylesCoverTheCatalog() {
        fun ids(g: MakeupGroup) = g.styles.map { it.first }
        assertEquals(MakeupCatalog.BLUSH_STYLES, ids(MakeupGroup.Blush))
        assertEquals(MakeupCatalog.CONTOUR_STYLES, ids(MakeupGroup.Contour))
        assertEquals(MakeupCatalog.HIGHLIGHT_STYLES, ids(MakeupGroup.Highlight))
        assertEquals(MakeupCatalog.BROW_STYLES, ids(MakeupGroup.Brows))
        assertEquals(MakeupCatalog.SHADOW_STYLES, ids(MakeupGroup.Shadow))
        assertEquals(MakeupCatalog.LINER_STYLES, ids(MakeupGroup.Liner))
        assertEquals(MakeupCatalog.LASH_STYLES, ids(MakeupGroup.Lashes))
        assertEquals(MakeupCatalog.LID_STYLES, ids(MakeupGroup.Lid))
        assertEquals(MakeupCatalog.AEGYO_STYLES, ids(MakeupGroup.Aegyo))
        assertEquals(MakeupCatalog.CATCHLIGHT_STYLES, ids(MakeupGroup.Catchlight))
        assertEquals(MakeupCatalog.LENS_STYLES, ids(MakeupGroup.Lens))
        assertEquals(MakeupCatalog.LIP_FINISHES, MakeupGroup.Lips.finishes.map { it.first })
        assertEquals(MakeupCatalog.SHADOW_FINISHES, MakeupGroup.Shadow.finishes.map { it.first })
        assertEquals(MakeupCatalog.HIGHLIGHT_FINISHES, MakeupGroup.Highlight.finishes.map { it.first })
        assertEquals(MakeupCatalog.AEGYO_FINISHES, MakeupGroup.Aegyo.finishes.map { it.first })
        assertTrue(itemGroups.all { g -> (g.styles + g.finishes).all { it.second != 0 } })
    }

    @Test fun everyItemGroupAccessorTargetsItsOwnItem() {
        for (g in itemGroups) {
            val m = g.set!!(Makeup(), MakeupItem(amount = 0.7f))
            assertEquals(g.name, 1, m.items().count { it.amount == 0.7f })
            assertEquals(g.name, 0.7f, g.get!!(m).amount, 0f)
        }
    }

    @Test fun addMoleDefaults() {
        val m = addMole(addMole(Makeup(), "mole"), "freckles")
        assertEquals(MakeupMole(0.35f, 0.75f, 0.04f, "mole"), m.moles[0])
        assertEquals(0f, m.moles[1].x, 0f)
        assertEquals(0.45f, m.moles[1].y, 0f)
        assertEquals(0.9f, m.moles[1].size, 0f)
        assertEquals("freckles", m.moles[1].kind)
    }

    @Test fun moveAndRemoveMole() {
        val m = addMole(addMole(Makeup(), "mole"), "mole")
        val moved = moveMole(m, 1, -0.4f, 0.9f)
        assertEquals(m.moles[0], moved.moles[0])
        assertEquals(-0.4f, moved.moles[1].x, 0f)
        assertEquals(0.9f, moved.moles[1].y, 0f)
        assertSame(m, moveMole(m, 5, 0f, 0f))
        assertSame(m, moveMole(m, 0, Float.NaN, 0f))
        assertEquals(3f, moveMole(m, 0, 99f, 0f).moles[0].x, 0f)
        assertEquals(listOf(m.moles[1]), removeMole(m, 0).moles)
        assertSame(m, removeMole(m, -1))
    }

    @Test fun removeLastStrokeDropsNewestAndIsNoOpWhenEmpty() {
        val empty = MakeupState()
        assertSame(empty, removeLastStroke(empty))
        val a = MakeupStroke(points = listOf(0f, 0f))
        val b = MakeupStroke(pen = "eraser", points = listOf(1f, 1f))
        assertEquals(listOf(a), removeLastStroke(MakeupState(listOf(a, b))).strokes)
        assertTrue(removeLastStroke(MakeupState(listOf(a))).strokes.isEmpty())
    }

    @Test fun averageColorAtCornerClampsTheWindow() {
        // 6x6: the top-left 3x3 is red, everything else blue; at (0,0) with r=2 only the 3x3 window is read.
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val px = IntArray(36) { i -> if (i % 6 < 3 && i / 6 < 3) red else blue }
        assertEquals(red, averageColor(px, 6, 6, 0, 0))
        assertEquals(blue, averageColor(px, 6, 6, 5, 5))
    }

    @Test fun averageColorMixesAndIgnoresAlpha() {
        // Two black and two white pixels at alpha 0: mid grey, opaque.
        val px = intArrayOf(0x00000000, 0x00FFFFFF, 0x00FFFFFF, 0x00000000)
        assertEquals(0xFF7F7F7F.toInt(), averageColor(px, 2, 2, 0, 0, 1))
    }

    @Test fun averageColorBadInputIsOpaqueBlack() {
        assertEquals(0xFF000000.toInt(), averageColor(IntArray(0), 0, 0, 0, 0))
        assertEquals(0xFF000000.toInt(), averageColor(IntArray(3), 2, 2, 0, 0))
    }

    @Test fun defaultPenColors() {
        assertEquals(MakeupStroke().color, defaultPenColor("color"))
        assertEquals(MakeupCatalog.HIGHLIGHT_COLORS[0], defaultPenColor("highlight"))
        assertEquals(MakeupCatalog.CONTOUR_COLORS[0], defaultPenColor("contour"))
        assertEquals(0xFFFFFFFFL, defaultPenColor("eraser"))
        assertEquals("contour", setPenType(MakeupStroke(), "contour").pen)
        assertEquals(MakeupCatalog.CONTOUR_COLORS[0], setPenType(MakeupStroke(), "contour").color)
        assertTrue(penPalette("eraser").isEmpty())
        assertTrue(penPalette("color").contains(MakeupStroke().color))
    }

    @Test fun onlyPenWithoutFaces() {
        assertEquals(MakeupGroup.Pen, MakeupUi(group = MakeupGroup.Lips).activeGroup(false))
        assertEquals(MakeupGroup.Lips, MakeupUi(group = MakeupGroup.Lips).activeGroup(true))
    }

    @Test fun overlayModes() {
        assertEquals(OverlayMode.Faces, overlayMode(MakeupGroup.Lips, false, true, false))
        assertEquals(OverlayMode.Pen, overlayMode(MakeupGroup.Pen, false, false, false))
        assertEquals(OverlayMode.Pick, overlayMode(MakeupGroup.Lips, true, true, false))
        assertEquals(OverlayMode.Pick, overlayMode(MakeupGroup.Pen, true, false, false))
        // A face too small to paint on cannot take the eyedropper for an item.
        assertEquals(OverlayMode.Faces, overlayMode(MakeupGroup.Lips, true, false, false))
        assertEquals(OverlayMode.Mole, overlayMode(MakeupGroup.Moles, false, true, true))
        assertEquals(OverlayMode.Faces, overlayMode(MakeupGroup.Moles, false, true, false))
        assertEquals(OverlayMode.Faces, overlayMode(MakeupGroup.Moles, false, false, true))
    }

    @Test fun faceMakeupOfMissingEditIsEmpty() {
        assertFalse(faceMakeup(listOf(FaceEdit(index = 1)), 0).lips.amount > 0f)
        val mk = Makeup(lips = MakeupItem(amount = 0.4f))
        assertEquals(mk, faceMakeup(listOf(FaceEdit(index = 1, makeup = mk)), 1))
    }

    @Test fun maleModeShowsOnlyFoundationContourBrowsAndThePen() {
        assertEquals(MakeupGroup.entries, makeupGroups(male = false))
        assertEquals(listOf(MakeupGroup.Foundation, MakeupGroup.Contour, MakeupGroup.Brows, MakeupGroup.Pen), makeupGroups(male = true))
    }
}
