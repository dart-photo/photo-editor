package app.lumen.editor.collage

import app.lumen.editor.model.ShotCrop
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Grey (0..255) pixels, row-major; plain ints so unit tests need no Android. */
class GrayImage(val width: Int, val height: Int, val data: IntArray) {
    init {
        require(width > 0 && height >= 0 && data.size >= width * height)
    }
}

/**
 * Screenshot stitching (13 E2): drops the status / navigation bands every shot shares and the part of each
 * shot that repeats the end of the previous one, found by row matching (mean absolute row difference). Pure.
 */
object ScreenshotStitch {
    /** A band row matches when at most this share of its pixels differ, so a changed clock still counts as the same bar. */
    private const val BAND_PIXEL_DIFF = 16
    private const val BAND_MAX_DIFFERING = 0.15f
    /** Bands never take more than this share of a shot (fixed app bars are fine, a blank page is not). */
    private const val BAND_MAX_SHARE = 0.2f
    private const val MIN_OVERLAP = 8
    /** Mean absolute difference per pixel (0..255) below which an offset counts as a match. */
    private const val MATCH_COST = 6f
    /** Rows flatter than this carry no evidence: blank areas match at any offset. */
    private const val TEXTURE = 3f
    private const val MIN_TEXTURED = 8
    /** Rows compared per candidate overlap; longer overlaps are sampled with a stride. */
    private const val SAMPLE_ROWS = 96

    /** Rows at the top and bottom that match the first shot in every shot; (0, 0) for fewer than two shots. */
    fun sharedBands(shots: List<GrayImage>): Pair<Int, Int> {
        if (shots.size < 2) return 0 to 0
        val first = shots[0]
        val minH = shots.minOf { it.height }
        val cap = (minH * BAND_MAX_SHARE).toInt()
        val sameWidth = shots.all { it.width == first.width }
        if (!sameWidth) return 0 to 0
        var top = 0
        while (top < cap && shots.all { bandRowMatches(first, top, it, top) }) top++
        var bottom = 0
        while (bottom < cap && shots.all { bandRowMatches(first, first.height - 1 - bottom, it, it.height - 1 - bottom) }) bottom++
        return top to bottom
    }

    /**
     * Rows of [b]'s content (rows [bTop]..[bBottom]) that repeat the end of [a]'s content ([aTop]..[aBottom]):
     * the length L whose mean row difference is lowest, if it is a real match; 0 when nothing overlaps.
     */
    fun overlap(a: GrayImage, b: GrayImage, aTop: Int, aBottom: Int, bTop: Int, bBottom: Int): Int {
        if (a.width != b.width) return 0
        val maxL = min(aBottom - aTop, bBottom - bTop)
        val textured0 = BooleanArray(a.height) { rowTexture(a, it) > TEXTURE }
        var best = 0
        var bestCost = Float.MAX_VALUE
        for (len in MIN_OVERLAP..maxL) {
            val step = max(1, len / SAMPLE_ROWS)
            var sum = 0L
            var rows = 0
            var textured = 0
            var i = 0
            while (i < len) {
                val ya = aBottom - len + i
                val yb = bTop + i
                sum += rowDiff(a, ya, b, yb)
                if (textured0[ya]) textured++
                rows++
                i += step
            }
            val cost = sum.toFloat() / (rows * a.width)
            // Ties go to the longer overlap; flat stretches prove nothing.
            if (cost <= bestCost && textured >= min(MIN_TEXTURED, rows)) {
                if (cost < bestCost || len > best) { bestCost = cost; best = len }
            }
        }
        return if (bestCost <= MATCH_COST) best else 0
    }

    /** Per shot, the visible part (fractions of its height) once bands and overlaps are removed. */
    fun plan(shots: List<GrayImage>): List<ShotCrop> {
        if (shots.isEmpty()) return emptyList()
        if (shots.size == 1) return listOf(ShotCrop(0f, 1f))
        val (top, bottom) = sharedBands(shots)
        return shots.indices.map { i ->
            val s = shots[i]
            val h = s.height.coerceAtLeast(1)
            // Each later shot drops its status band and what repeats the previous shot; each earlier one its nav band.
            val start = if (i == 0) 0 else top + shots[i - 1].let { p -> overlap(p, s, top, p.height - bottom, top, s.height - bottom) }
            val end = if (i == shots.lastIndex) s.height else s.height - bottom
            ShotCrop(start.toFloat() / h, max(end, start + 1).coerceAtMost(s.height).toFloat() / h)
        }
    }

    private fun rowDiff(a: GrayImage, ya: Int, b: GrayImage, yb: Int): Long {
        var sum = 0L
        val oa = ya * a.width
        val ob = yb * b.width
        for (x in 0 until a.width) sum += abs(a.data[oa + x] - b.data[ob + x])
        return sum
    }

    private fun rowTexture(img: GrayImage, y: Int): Float {
        val o = y * img.width
        var mean = 0L
        for (x in 0 until img.width) mean += img.data[o + x]
        val m = mean.toFloat() / img.width
        var dev = 0f
        for (x in 0 until img.width) dev += abs(img.data[o + x] - m)
        return dev / img.width
    }

    private fun bandRowMatches(a: GrayImage, ya: Int, b: GrayImage, yb: Int): Boolean {
        if (ya !in 0 until a.height || yb !in 0 until b.height) return false
        var differing = 0
        val oa = ya * a.width
        val ob = yb * b.width
        for (x in 0 until a.width) if (abs(a.data[oa + x] - b.data[ob + x]) > BAND_PIXEL_DIFF) differing++
        return differing <= a.width * BAND_MAX_DIFFERING
    }
}
