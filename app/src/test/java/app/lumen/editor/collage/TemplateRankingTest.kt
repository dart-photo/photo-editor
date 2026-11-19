package app.lumen.editor.collage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateRankingTest {
    @Test fun portraitPhotosPreferColumns() {
        val t = CollageTemplates.forCount(2)                     // contains a side-by-side and a stacked template
        val best = TemplateRanking.rank(t, listOf(0.5f, 0.5f), canvasAspect = 1f).first()
        val cells = CollageLayout.compute(best.root).cells
        assertTrue(cells.all { it.height > it.width })
    }
    @Test fun keepsAllTemplates() {
        val t = CollageTemplates.forCount(4); assertEquals(t.size, TemplateRanking.rank(t, List(4) { 1f }, 1f).size)
    }
}
