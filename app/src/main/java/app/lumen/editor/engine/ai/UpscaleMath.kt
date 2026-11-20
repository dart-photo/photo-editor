package app.lumen.editor.engine.ai

import kotlin.math.max
import kotlin.math.min

/**
 * Tiling for the fixed-size super-resolution model: TILE×TILE input tiles overlapping by OVERLAP pixels, each upscaled ×4
 * by the model, reduced to the requested factor, and written into the output with a linear cross-fade where a tile overlaps
 * the tiles above / to its left (already written, raster order). Pure Kotlin, unit-tested.
 */
object UpscaleMath {
    const val TILE = 128
    const val OVERLAP = 16
    const val MODEL_SCALE = 4

    /** Tile origins along one axis of length [n]: step TILE − OVERLAP, the last tile flush with the edge (0 when n ≤ TILE). */
    fun origins(n: Int): IntArray {
        if (n <= TILE) return intArrayOf(0)
        val out = ArrayList<Int>()
        var p = 0
        while (true) {
            if (p + TILE >= n) { out += n - TILE; break }
            out += p
            p += TILE - OVERLAP
        }
        return out.distinct().toIntArray()
    }

    /** NCHW float 0..1 RGB of the TILE×TILE window at (x0, y0); pixels past the image repeat the edge. */
    fun extract(argb: IntArray, w: Int, h: Int, x0: Int, y0: Int): FloatArray {
        val plane = TILE * TILE
        val out = FloatArray(3 * plane)
        for (y in 0 until TILE) {
            val sy = min(h - 1, y0 + y)
            for (x in 0 until TILE) {
                val p = argb[sy * w + min(w - 1, x0 + x)]
                val i = y * TILE + x
                out[i] = ((p shr 16) and 255) / 255f
                out[plane + i] = ((p shr 8) and 255) / 255f
                out[2 * plane + i] = (p and 255) / 255f
            }
        }
        return out
    }

    /** Model output (NCHW 0..1, (TILE·4)²) reduced to [factor] (1, 2 or 4 per input pixel) by box averaging, as ARGB. */
    fun reduce(nchw: FloatArray, factor: Int): IntArray {
        val big = TILE * MODEL_SCALE
        val plane = big * big
        val k = MODEL_SCALE / factor
        val side = TILE * factor
        val out = IntArray(side * side)
        val n = (k * k).toFloat()
        for (y in 0 until side) for (x in 0 until side) {
            var r = 0f; var g = 0f; var b = 0f
            for (dy in 0 until k) for (dx in 0 until k) {
                val i = (y * k + dy) * big + (x * k + dx)
                r += nchw[i]; g += nchw[plane + i]; b += nchw[2 * plane + i]
            }
            out[y * side + x] = argbOf(r / n, g / n, b / n)
        }
        return out
    }

    /**
     * Writes [tile] (side = TILE·factor) whose input origin is (x0, y0) into [out] (ow × oh = input size · factor). Columns
     * / rows that overlap the previous tile on the left / above fade in linearly; parts past the image are dropped.
     */
    fun place(out: IntArray, ow: Int, oh: Int, tile: IntArray, x0: Int, y0: Int, factor: Int, fadeLeft: Int, fadeTop: Int) {
        val side = TILE * factor
        val ox = x0 * factor
        val oy = y0 * factor
        val fl = fadeLeft * factor
        val ft = fadeTop * factor
        for (y in 0 until side) {
            val ty = oy + y
            if (ty >= oh) break
            val wy = if (ft > 0 && y < ft) (y + 0.5f) / ft else 1f
            for (x in 0 until side) {
                val tx = ox + x
                if (tx >= ow) break
                val wx = if (fl > 0 && x < fl) (x + 0.5f) / fl else 1f
                val w = min(wx, wy)
                val o = ty * ow + tx
                val p = tile[y * side + x]
                out[o] = if (w >= 1f) p else mix(out[o], p, w)
            }
        }
    }

    /** Overlap (input pixels) with the previous tile along an axis: origins[i-1] + TILE − origins[i], or 0 for the first. */
    fun overlapBefore(origins: IntArray, i: Int): Int = if (i == 0) 0 else max(0, origins[i - 1] + TILE - origins[i])

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = ((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t
        return argbOf(ch(16) / 255f, ch(8) / 255f, ch(0) / 255f)
    }

    private fun argbOf(r: Float, g: Float, b: Float): Int {
        fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }
}
