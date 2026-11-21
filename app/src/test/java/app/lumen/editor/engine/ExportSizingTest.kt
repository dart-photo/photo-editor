package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSizingTest {
    @Test fun millimetresToPixels() {
        assertEquals(413, ExportSizing.toPx(35f, SizeUnit.Mm, 300))
        assertEquals(591, ExportSizing.toPx(50f, SizeUnit.Mm, 300))
    }

    @Test fun centimetresToPixels() = assertEquals(1181, ExportSizing.toPx(10f, SizeUnit.Cm, 300))

    @Test fun pixelsStayPixels() = assertEquals(1234, ExportSizing.toPx(1234f, SizeUnit.Px, 72))

    @Test fun toPxIsAtLeastOneAndCapped() {
        assertEquals(1, ExportSizing.toPx(0f, SizeUnit.Mm, 300))
        assertEquals(1, ExportSizing.toPx(Float.NaN, SizeUnit.Px, 300))
        assertEquals(ExportSizing.MAX_SIDE, ExportSizing.toPx(10_000f, SizeUnit.Cm, 1200))
    }

    @Test fun fromPxRoundTrip() {
        assertEquals(35f, ExportSizing.fromPx(ExportSizing.toPx(35f, SizeUnit.Mm, 300), SizeUnit.Mm, 300), 0.1f)
        assertEquals(10f, ExportSizing.fromPx(1181, SizeUnit.Cm, 300), 0.01f)
        assertEquals(800f, ExportSizing.fromPx(800, SizeUnit.Px, 300), 0f)
    }

    @Test fun otherSideKeepsRatio() {
        assertEquals(750, ExportSizing.otherSide(1000, 4f / 3f, widthGiven = true))
        assertEquals(1333, ExportSizing.otherSide(1000, 4f / 3f, widthGiven = false))
        assertEquals(1, ExportSizing.otherSide(1, 100f, widthGiven = true))
    }

    @Test fun fitQualityPicksHighestThatFits() {
        var calls = 0
        // Size grows with quality: 1 KB per quality step.
        val q = ExportSizing.fitQuality(57_500L) { calls++; it * 1000L }
        assertEquals(57, q)
        assertTrue("calls $calls", calls <= 8)
    }

    @Test fun impossibleBudgetGivesMinimum() {
        var calls = 0
        assertEquals(10, ExportSizing.fitQuality(10L) { calls++; 1_000_000L })
        assertTrue(calls <= 8)
    }

    @Test fun generousBudgetGivesMaximum() = assertEquals(100, ExportSizing.fitQuality(Long.MAX_VALUE) { it * 1000L })
}
