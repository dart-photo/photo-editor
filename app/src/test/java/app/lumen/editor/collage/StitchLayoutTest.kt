package app.lumen.editor.collage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StitchLayoutTest {
    @Test fun verticalScalesToCommonWidth() {
        val r = StitchLayout.compute(listOf(1000 to 500, 500 to 500), vertical = true, crossSide = 1000, spacing = 10)
        assertEquals(1000, r.width); assertEquals(500 + 10 + 1000, r.height)
        assertEquals(StitchLayout.Cell(0, 0, 1000, 500), r.cells[0]); assertEquals(StitchLayout.Cell(0, 510, 1000, 1510), r.cells[1])
    }
    @Test fun horizontalScalesToCommonHeight() {
        val r = StitchLayout.compute(listOf(500 to 1000, 500 to 500), vertical = false, crossSide = 1000, spacing = 0)
        assertEquals(1000, r.height); assertEquals(500 + 1000, r.width)
    }
    @Test fun longSideIsCapped() {                               // Review Focus 5
        val r = StitchLayout.compute(List(20) { 3000 to 8000 }, vertical = true, crossSide = 3000, spacing = 0)
        assertTrue(r.height <= StitchLayout.MAX_LONG_SIDE); assertEquals(20, r.cells.size)
        assertEquals(r.height, r.cells.last().bottom)
        assertEquals(3000f / 8000f, r.width.toFloat() / (r.cells[0].bottom - r.cells[0].top), 0.01f) // aspect kept
    }
    @Test fun emptyInput() { val r = StitchLayout.compute(emptyList(), true, 1000, 0); assertEquals(0, r.cells.size) }
}
