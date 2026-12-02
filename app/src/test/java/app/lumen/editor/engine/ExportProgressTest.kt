package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportProgressTest {
    private var now = 0L
    private fun sec(s: Double) { now += (s * 1e9).toLong() }

    @Test fun percentFollowsTilesAndNeverReaches100BeforeSaving() {
        val p = ExportProgress(totalTiles = 10) { now }
        assertEquals(3, p.status().percent)
        repeat(5) { p.tileDone() }
        assertEquals(49, p.status().percent) // 3 % + 93 % × 5/10
        repeat(5) { p.tileDone() }
        assertEquals(96, p.status().percent)
        p.saving()
        assertEquals(96, p.status().percent)
        repeat(3) { p.tileDone() } // extra calls cannot pass the total
        assertTrue(p.status().percent <= 99)
    }

    @Test fun timeLeftIsMeasuredFromTheSecondTileOn() {
        val p = ExportProgress(totalTiles = 11) { now }
        sec(20.0); p.tileDone() // first tile includes loading the model: not timed
        assertNull(p.status().remainingSeconds)
        sec(3.0); p.tileDone()
        sec(3.0); p.tileDone()
        // 3 s per tile × 8 tiles left + 2 s to save
        assertEquals(26, p.status().remainingSeconds)
    }

    @Test fun savingLeavesOnlyTheSaveTime() {
        val p = ExportProgress(totalTiles = 2) { now }
        p.tileDone(); sec(1.0); p.tileDone()
        p.saving()
        assertEquals(2, p.status().remainingSeconds)
    }

    @Test fun noTilesStillReportsSomething() {
        val s = ExportProgress(totalTiles = 0) { now }.status()
        assertEquals(3, s.percent)
        assertNull(s.remainingSeconds)
    }
}
