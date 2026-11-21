package app.lumen.editor.collage

import app.lumen.editor.model.ShotCrop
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
    @Test fun subtitleBandKeepsBottomStrips() {
        val r = StitchLayout.compute(List(3) { 1000 to 500 }, vertical = true, crossSide = 1000, spacing = 0, subtitleBand = 0.2f)
        assertEquals(500, r.cells[0].bottom - r.cells[0].top)
        assertEquals(100, r.cells[1].bottom - r.cells[1].top); assertEquals(100, r.cells[2].bottom - r.cells[2].top)
        assertEquals(listOf(0f, 0.8f, 0.8f), r.sourceTop)
        assertEquals(700, r.height)
    }
    @Test fun subtitleBandIgnoredWhenHorizontal() {
        val r = StitchLayout.compute(List(2) { 500 to 1000 }, vertical = false, crossSide = 1000, spacing = 0, subtitleBand = 0.2f)
        assertEquals(1000, r.width); assertEquals(listOf(0f, 0f), r.sourceTop)
    }
    @Test fun fullPhotosHaveZeroSourceTop() {
        assertEquals(listOf(0f, 0f), StitchLayout.compute(listOf(10 to 10, 10 to 10), true, 100, 0).sourceTop)
    }
    @Test fun cropsShortenCells() {
        val crops = listOf(ShotCrop(0f, 0.8f), ShotCrop(0.25f, 1f))
        val r = StitchLayout.compute(List(2) { 1000 to 2000 }, vertical = true, crossSide = 1000, spacing = 0, crops = crops)
        assertEquals(1600, r.cells[0].bottom - r.cells[0].top)
        assertEquals(1500, r.cells[1].bottom - r.cells[1].top)
        assertEquals(listOf(0f, 0.25f), r.sourceTop)
        assertEquals(listOf(0.8f, 1f), r.sourceBottom)
        assertEquals(3100, r.height)
    }
    @Test fun subtitleBandIsABottomCrop() {
        val r = StitchLayout.compute(List(2) { 1000 to 500 }, vertical = true, crossSide = 1000, spacing = 0, subtitleBand = 0.2f)
        assertEquals(listOf(1f, 1f), r.sourceBottom)
    }
    @Test fun badCropsFallBackToWholePhoto() {
        val r = StitchLayout.compute(listOf(1000 to 1000), vertical = true, crossSide = 1000, spacing = 0, crops = listOf(ShotCrop(0.9f, 0.1f)))
        assertEquals(1000, r.height)
    }
    @Test fun emptyInput() { val r = StitchLayout.compute(emptyList(), true, 1000, 0); assertEquals(0, r.cells.size) }
}
