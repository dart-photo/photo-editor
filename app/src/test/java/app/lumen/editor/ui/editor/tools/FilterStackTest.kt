package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.FilterLayer
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.MaskedRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterStackTest {
    private val base = FilterState(id = "warm")

    @Test fun addAppendsInOrderWithFullStrength() {
        val f = addStacked(addStacked(base, "cool"), "film")
        assertEquals(listOf(FilterLayer("cool", 1f), FilterLayer("film", 1f)), f.stack)
    }

    @Test fun addIsNoOpWithoutMainFilterOrForNone() {
        val none = FilterState()
        assertSame(none, addStacked(none, "cool"))
        assertSame(base, addStacked(base, "none"))
    }

    @Test fun addStopsAtFiveFiltersInTotal() {
        var f = base
        repeat(6) { f = addStacked(f, "cool") }
        assertEquals(MAX_STACKED, f.stack.size)
        assertTrue(!canStack(f))
        assertSame(f, addStacked(f, "film"))
    }

    @Test fun removeDropsOnlyThatLayer() {
        val f = addStacked(addStacked(addStacked(base, "a"), "b"), "c")
        assertEquals(listOf("a", "c"), removeStacked(f, 1).stack.map { it.id })
        assertSame(f, removeStacked(f, 3))
        assertSame(f, removeStacked(f, -1))
    }

    @Test fun intensityIsClampedAndTargetsOneLayer() {
        val f = addStacked(addStacked(base, "a"), "b")
        val g = setStackedIntensity(f, 1, 1.7f)
        assertEquals(1f, g.stack[1].intensity)
        assertEquals(0.25f, setStackedIntensity(f, 0, 0.25f).stack[0].intensity)
        assertEquals(1f, setStackedIntensity(f, 0, 0.25f).stack[1].intensity)
        assertEquals(0f, setStackedIntensity(f, 0, -3f).stack[0].intensity)
        assertSame(f, setStackedIntensity(f, 5, 0.5f))
    }

    @Test fun mainNoneClearsTheStackButOtherIdsKeepIt() {
        val f = addStacked(base, "cool")
        assertTrue(setMainFilter(f, "none").stack.isEmpty())
        assertEquals(1, setMainFilter(f, "film").stack.size)
    }

    @Test fun brushRegionIsCreatedWithFilterMinusOne() {
        val pick = ensureFilterRegion(emptyList(), "brush")!!
        assertEquals(0, pick.index)
        val r = pick.regions[0]
        assertEquals("brush", r.kind)
        assertEquals(-1f, r.filter)
        assertEquals(0f, r.exposure)
    }

    @Test fun brushRegionIsReusedNotDuplicated() {
        val first = ensureFilterRegion(listOf(MaskedRegion()), "brush")!!
        val again = ensureFilterRegion(first.regions, "brush")!!
        assertEquals(1, again.index)
        assertEquals(2, again.regions.size)
    }

    @Test fun adjustedBrushRegionIsNotReused() {
        val adjusted = MaskedRegion(kind = "brush", filter = -1f, exposure = 0.3f)
        val pick = ensureFilterRegion(listOf(adjusted), "brush")!!
        assertEquals(1, pick.index)
    }

    @Test fun subjectAndBackgroundAreSeparateRegions() {
        val subject = ensureFilterRegion(emptyList(), "subject")!!
        val bg = ensureFilterRegion(subject.regions, "subject", invert = true)!!
        assertEquals(1, bg.index)
        assertTrue(bg.regions[1].invert)
        assertEquals(0, ensureFilterRegion(bg.regions, "subject")!!.index)
        assertEquals(1, ensureFilterRegion(bg.regions, "subject", invert = true)!!.index)
    }

    @Test fun fullListReturnsNullOnlyWhenNewRegionNeeded() {
        val full = List(MaskedRegion.MAX) { MaskedRegion() }
        assertNull(ensureFilterRegion(full, "brush"))
        val withBrush = full.dropLast(1) + MaskedRegion(kind = "brush", filter = -1f)
        assertNotNull(ensureFilterRegion(withBrush, "brush"))
        assertEquals(MaskedRegion.MAX - 1, ensureFilterRegion(withBrush, "brush")!!.index)
    }
}
