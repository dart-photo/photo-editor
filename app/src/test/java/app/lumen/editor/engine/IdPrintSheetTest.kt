package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdPrintSheetTest {
    private fun check(s: IdSheet, pw: Int, ph: Int) {
        for (c in s.cells) {
            assertTrue(c[0] >= 0 && c[1] >= 0 && c[0] + pw <= s.width && c[1] + ph <= s.height)
        }
        for (i in s.cells.indices) for (j in i + 1 until s.cells.size) {
            val a = s.cells[i]
            val b = s.cells[j]
            val overlap = a[0] < b[0] + pw && b[0] < a[0] + pw && a[1] < b[1] + ph && b[1] < a[1] + ph
            assertFalse("cells $i and $j overlap", overlap)
        }
        for (x in s.cutsX) {
            assertTrue(x in 0 until s.width)
            // A guide never crosses the inside of a photo.
            for (c in s.cells) assertFalse(x > c[0] && x < c[0] + pw - 1)
        }
        for (y in s.cutsY) {
            assertTrue(y in 0 until s.height)
            for (c in s.cells) assertFalse(y > c[1] && y < c[1] + ph - 1)
        }
    }

    @Test
    fun threeByFourGivesNineOnAPortraitSheet() {
        val s = IdPrintSheet.layout(354, 472, 300)
        assertEquals(1200, s.width)
        assertEquals(1800, s.height)
        assertEquals(9, s.cells.size)
        check(s, 354, 472)
        // Guides on the pixel just outside every photo edge: 3 columns × 2 sides.
        assertEquals(6, s.cutsX.size)
        assertEquals(6, s.cutsY.size)
    }

    @Test
    fun usTwoByTwoFitsSixWithoutGaps() {
        val s = IdPrintSheet.layout(600, 600, 300)
        assertEquals(6, s.cells.size)
        check(s, 600, 600)
    }

    @Test
    fun fourBySixGivesFour() {
        val s = IdPrintSheet.layout(472, 709, 300)
        assertEquals(4, s.cells.size)
        check(s, 472, 709)
    }

    @Test
    fun blockIsCentred() {
        val s = IdPrintSheet.layout(354, 472, 300)
        val minX = s.cells.minOf { it[0] }
        val maxX = s.cells.maxOf { it[0] } + 354
        assertTrue(kotlin.math.abs(minX - (s.width - maxX)) <= 1)
    }

    @Test
    fun landscapeWinsWhenItHoldsMore() {
        val wide = IdPrintSheet.layout(560, 1000, 300)
        // Portrait: 2 × 1 = 2; landscape: 3 × 1 = 3.
        assertEquals(1800, wide.width)
        assertEquals(3, wide.cells.size)
        check(wide, 560, 1000)
    }

    @Test
    fun photoBiggerThanTheSheetGivesNoCells() {
        assertEquals(0, IdPrintSheet.layout(2000, 2000, 300).cells.size)
    }
}
