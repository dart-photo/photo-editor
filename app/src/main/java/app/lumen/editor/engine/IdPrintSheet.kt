package app.lumen.editor.engine

/**
 * A print sheet: [width] × [height] px, photo top-left corners in [cells] (x, y), and cut guides: pixel columns [cutsX]
 * and rows [cutsY], each the pixel just outside a photo edge, drawn across the whole sheet.
 */
class IdSheet(val width: Int, val height: Int, val cells: List<IntArray>, val cutsX: List<Int>, val cutsY: List<Int>)

/** Tiles ID photos on a 4 × 6 in (10 × 15 cm photo-lab) sheet (13 E5). Pure. */
object IdPrintSheet {
    const val SHEET_W_IN = 4f
    const val SHEET_H_IN = 6f
    /** Gap between photos = margin to the sheet edge, tried from roomy to narrow; a narrower gap only when it fits more copies. */
    private val GAPS_MM = floatArrayOf(2f, 1f)
    /** Butting photos edge to edge (a mis-cut shows a sliver of the neighbour) only pays off with this many more copies. */
    private const val NO_GAP_GAIN = 1.5f

    fun layout(photoW: Int, photoH: Int, dpi: Int): IdSheet {
        val shortSide = Math.round(SHEET_W_IN * dpi)
        val longSide = Math.round(SHEET_H_IN * dpi)
        var best: IdSheet? = null
        for (mm in GAPS_MM) {
            val g = Math.round(mm / 25.4f * dpi)
            // Portrait first, so it wins ties.
            for ((w, h) in listOf(shortSide to longSide, longSide to shortSide)) {
                val sheet = grid(w, h, photoW, photoH, g)
                if (best == null || sheet.cells.size > best.cells.size) best = sheet
            }
        }
        val tight = maxOf(grid(shortSide, longSide, photoW, photoH, 0), grid(longSide, shortSide, photoW, photoH, 0), compareBy { it.cells.size })
        return if (tight.cells.size >= NO_GAP_GAIN * best!!.cells.size && tight.cells.size > best.cells.size) tight else best
    }

    private fun fit(side: Int, photo: Int, g: Int): Int {
        val room = side - 2 * g
        return if (photo > room) 0 else (room + g) / (photo + g)
    }

    private fun grid(w: Int, h: Int, pw: Int, ph: Int, g: Int): IdSheet {
        val cols = fit(w, pw, g)
        val rows = fit(h, ph, g)
        if (cols == 0 || rows == 0) return IdSheet(w, h, emptyList(), emptyList(), emptyList())
        val x0 = (w - (cols * pw + (cols - 1) * g)) / 2
        val y0 = (h - (rows * ph + (rows - 1) * g)) / 2
        val xs = List(cols) { x0 + it * (pw + g) }
        val ys = List(rows) { y0 + it * (ph + g) }
        val cells = ys.flatMap { y -> xs.map { x -> intArrayOf(x, y) } }
        fun cuts(starts: List<Int>, size: Int, limit: Int) =
            starts.flatMap { listOf(it - 1, it + size) }.filter { it in 0 until limit }.distinct().sorted()
        return IdSheet(w, h, cells, cuts(xs, pw, w), cuts(ys, ph, h))
    }
}
