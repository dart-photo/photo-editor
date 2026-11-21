package app.lumen.editor.collage

import app.lumen.editor.model.ShotCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScreenshotStitchTest {
    private val w = 60

    /** A page with distinct random rows, so every row is unique. */
    private fun page(rows: Int, seed: Int): List<IntArray> {
        val r = Random(seed)
        return List(rows) { IntArray(w) { r.nextInt(256) } }
    }

    private fun shot(status: List<IntArray>, content: List<IntArray>, nav: List<IntArray>): GrayImage {
        val rows = status + content + nav
        val data = IntArray(w * rows.size)
        rows.forEachIndexed { y, row -> row.copyInto(data, y * w) }
        return GrayImage(w, rows.size, data)
    }

    private fun keptRows(shots: List<GrayImage>, crops: List<ShotCrop>): Int =
        shots.indices.sumOf { i -> Math.round((crops[i].bottom - crops[i].top) * shots[i].height) }

    @Test fun reconstructsTallPage() {
        val content = page(900, 1)
        val status = page(40, 2)
        val nav = page(30, 3)
        // Content windows of 300 rows: 0..300, 180..480 (overlap 120), 400..700 (overlap 80).
        val shots = listOf(0, 180, 400).map { shot(status, content.subList(it, it + 300), nav) }
        val crops = ScreenshotStitch.plan(shots)
        assertEquals(3, crops.size)
        // Status bar once at the top, nav bar once at the bottom, content 0..700 exactly once.
        assertEquals(40 + 700 + 30, keptRows(shots, crops))
        assertEquals(0f, crops[0].top, 1e-6f)
        assertEquals(1f, crops[2].bottom, 1e-6f)
        // Second shot starts after its status bar and the 120 overlapping rows.
        assertEquals((40 + 120) / 370f, crops[1].top, 1e-4f)
    }

    @Test fun sharedBandsFindsStatusAndNav() {
        val status = page(40, 2)
        val nav = page(30, 3)
        val shots = listOf(shot(status, page(300, 7), nav), shot(status, page(300, 8), nav))
        assertEquals(40 to 30, ScreenshotStitch.sharedBands(shots))
    }

    @Test fun unrelatedShotsKeepEverything() {
        // Two different apps: nothing shared, nothing overlapping.
        val shots = listOf(shot(emptyList(), page(300, 10), emptyList()), shot(emptyList(), page(300, 11), emptyList()))
        val crops = ScreenshotStitch.plan(shots)
        assertEquals(listOf(ShotCrop(0f, 1f), ShotCrop(0f, 1f)), crops)
    }

    @Test fun clockChangeStillBand() {
        val status = page(40, 2)
        // The clock digits differ in a few pixels of the status bar.
        val status2 = status.map { it.copyOf() }
        for (y in 10..25) for (x in 40..45) status2[y][x] = 255 - status2[y][x]
        val nav = page(30, 3)
        val content = page(600, 4)
        val shots = listOf(shot(status, content.subList(0, 300), nav), shot(status2, content.subList(200, 500), nav))
        val (top, bottom) = ScreenshotStitch.sharedBands(shots)
        assertEquals(40, top)
        assertEquals(30, bottom)
        assertEquals(40 + 500 + 30, keptRows(shots, ScreenshotStitch.plan(shots)))
    }

    @Test fun singleShotIsWhole() {
        assertEquals(listOf(ShotCrop(0f, 1f)), ScreenshotStitch.plan(listOf(shot(emptyList(), page(100, 1), emptyList()))))
        assertTrue(ScreenshotStitch.plan(emptyList()).isEmpty())
    }

    @Test fun uniformPageNoCut() {
        // Two blank shots: every row matches, but a stitch must still keep a real part of each photo.
        val blank = List(200) { IntArray(w) { 240 } }
        val shots = listOf(shot(emptyList(), blank, emptyList()), shot(emptyList(), blank, emptyList()))
        val crops = ScreenshotStitch.plan(shots)
        crops.forEach { assertTrue(it.bottom - it.top >= 0.5f) }
    }

    @Test fun overlapFindsBestOffset() {
        val content = page(500, 5)
        val a = shot(emptyList(), content.subList(0, 300), emptyList())
        val b = shot(emptyList(), content.subList(150, 450), emptyList())
        assertEquals(150, ScreenshotStitch.overlap(a, b, 0, 300, 0, 300))
    }
}
