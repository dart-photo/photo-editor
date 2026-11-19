package app.lumen.editor.collage

import kotlin.math.roundToInt

/** Long-strip layout: images scaled to one shared cross side and laid end to end. */
object StitchLayout {
    const val MAX_LONG_SIDE = 30_000

    data class Cell(val left: Int, val top: Int, val right: Int, val bottom: Int)   // plain ints so unit tests need no Android
    data class Result(val width: Int, val height: Int, val cells: List<Cell>)

    /** sizes = each image's (w, h); crossSide = output width (vertical) or height (horizontal); spacing in px. */
    fun compute(sizes: List<Pair<Int, Int>>, vertical: Boolean, crossSide: Int, spacing: Int): Result {
        if (sizes.isEmpty()) return Result(0, 0, emptyList())
        val cross0 = crossSide.coerceAtLeast(1).toFloat()
        val gap0 = spacing.coerceAtLeast(0).toFloat()
        // Length of each image along the stitch axis once its cross side equals the shared one.
        val lengths0 = sizes.map { (w, h) ->
            val cw = w.coerceAtLeast(1)
            val ch = h.coerceAtLeast(1)
            if (vertical) cross0 * ch / cw else cross0 * cw / ch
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
        return if (vertical) Result(cross, long, cells) else Result(long, cross, cells)
    }
}
