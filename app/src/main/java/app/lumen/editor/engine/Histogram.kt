package app.lumen.editor.engine

/** 256-bin RGB and luma counts of an image. */
class Histogram(
    val r: IntArray,
    val g: IntArray,
    val b: IntArray,
    val luma: IntArray,
    val total: Int,
) {
    /** Fraction of pixels with luma bin 0. */
    val clippedShadows: Float get() = if (total == 0) 0f else luma[0].toFloat() / total

    /** Fraction of pixels with luma bin 255. */
    val clippedHighlights: Float get() = if (total == 0) 0f else luma[255].toFloat() / total

    companion object {
        /** ARGB pixels; alpha is ignored. Empty input gives all zeros (no division by zero later). */
        fun of(argb: IntArray): Histogram {
            val r = IntArray(256)
            val g = IntArray(256)
            val b = IntArray(256)
            val l = IntArray(256)
            for (p in argb) {
                val rr = (p shr 16) and 0xFF
                val gg = (p shr 8) and 0xFF
                val bb = p and 0xFF
                r[rr]++; g[gg]++; b[bb]++
                // Round-to-nearest; weights sum to 1 so the result stays within 0..255.
                l[(0.2126f * rr + 0.7152f * gg + 0.0722f * bb + 0.5f).toInt().coerceIn(0, 255)]++
            }
            return Histogram(r, g, b, l, argb.size)
        }
    }
}
