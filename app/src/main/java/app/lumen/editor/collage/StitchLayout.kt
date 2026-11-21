package app.lumen.editor.collage

import app.lumen.editor.model.ShotCrop
import kotlin.math.roundToInt

/** Long-strip layout: images scaled to one shared cross side and laid end to end. */
object StitchLayout {
    const val MAX_LONG_SIDE = 30_000

    data class Cell(val left: Int, val top: Int, val right: Int, val bottom: Int)   // plain ints so unit tests need no Android
    /** [sourceTop] / [sourceBottom] = per cell, fractions of the photo height where the visible part starts / ends. */
    data class Result(
        val width: Int,
        val height: Int,
        val cells: List<Cell>,
        val sourceTop: List<Float> = cells.map { 0f },
        val sourceBottom: List<Float> = cells.map { 1f },
    )

    /**
     * sizes = each image's (w, h); crossSide = output width (vertical) or height (horizontal); spacing in px.
     * [subtitleBand] > 0 (vertical only): every photo after the first keeps just its bottom band.
     * [crops] (vertical only, screenshot trimming) wins over the band: photo i shows only crops[i].top..bottom.
     */
    fun compute(
        sizes: List<Pair<Int, Int>>,
        vertical: Boolean,
        crossSide: Int,
        spacing: Int,
        subtitleBand: Float = 0f,
        crops: List<ShotCrop> = emptyList(),
    ): Result {
        if (sizes.isEmpty()) return Result(0, 0, emptyList())
        val band = if (vertical && subtitleBand.isFinite() && subtitleBand > 0f) subtitleBand.coerceIn(0.08f, 0.5f) else 0f
        // Both features are a per-photo crop; an unusable crop shows the whole photo.
        val visible = sizes.indices.map { i ->
            val c = if (vertical) crops.getOrNull(i) else null
            when {
                c != null && c.top.isFinite() && c.bottom.isFinite() && c.top >= 0f && c.bottom <= 1f && c.bottom - c.top > 1e-3f -> c.top to c.bottom
                band > 0f && i > 0 -> 1f - band to 1f
                else -> 0f to 1f
            }
        }
        val cross0 = crossSide.coerceAtLeast(1).toFloat()
        val gap0 = spacing.coerceAtLeast(0).toFloat()
        // Length of each image along the stitch axis once its cross side equals the shared one.
        val lengths0 = sizes.mapIndexed { i, (w, h) ->
            val cw = w.coerceAtLeast(1)
            val ch = h.coerceAtLeast(1)
            val full = if (vertical) cross0 * ch / cw else cross0 * cw / ch
            full * (visible[i].second - visible[i].first)
        }
        val total0 = lengths0.sum() + gap0 * (sizes.size - 1)
        // One factor for everything keeps the aspect ratios intact when the strip is too long.
        val f = if (total0 > MAX_LONG_SIDE) MAX_LONG_SIDE / total0 else 1f
        val cross = (cross0 * f).roundToInt().coerceAtLeast(1)
        var cursor = 0f
        val cells = lengths0.mapIndexed { i, len0 ->
            val start = cursor.roundToInt()
            cursor += len0 * f
            val end = cursor.roundToInt()
            if (i < sizes.lastIndex) cursor += gap0 * f
            if (vertical) Cell(0, start, cross, end) else Cell(start, 0, end, cross)
        }
        val long = cells.last().let { if (vertical) it.bottom else it.right }
        val tops = visible.map { it.first }
        val bottoms = visible.map { it.second }
        return if (vertical) Result(cross, long, cells, tops, bottoms) else Result(long, cross, cells, tops, bottoms)
    }
}
