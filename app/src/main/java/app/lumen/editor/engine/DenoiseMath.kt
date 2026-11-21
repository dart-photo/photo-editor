package app.lumen.editor.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Denoise (spec 13 A1), pure maths with no android.*.
 *
 * The photo is split into luma Y and chroma (B − Y, R − Y). Luma goes through a self-guided filter (He et al.), which
 * flattens noise in smooth areas but keeps edges whose local variance is well above `eps`. Each chroma channel goes
 * through a luma-guided filter with a 3–4× wider window: colour noise (blotches) is flattened hard, colour edges that sit on
 * luma edges stay put. Radii are fractions of the photo's short side, so the 2048 px preview and a 12 MP export look the
 * same: the filter always runs at the resolution being rendered (see DenoiseBitmap), never as a stretched patch.
 *
 * Box sums are exact (fixed point in Long), so a tile with a margin of [margin] gives bit-identical pixels to the whole
 * photo ([filterTiled]); big exports are filtered tile by tile.
 */
object DenoiseMath {
    /** One chip. Radii: fraction of the short side. eps: variance on 0..1 values. [lumaMix] blends the luma result in. */
    data class Level(val lumaR: Float, val lumaEps: Float, val lumaMix: Float, val chromaR: Float, val chromaEps: Float)

    // Thấp keeps most fine texture (skin pores, foliage), Cao flattens typical phone night noise (sd ≈ 0.05).
    private val LEVELS = listOf(
        Level(0.0012f, 0.020f * 0.020f, 0.7f, 0.004f, 0.02f * 0.02f),
        Level(0.0020f, 0.035f * 0.035f, 0.85f, 0.007f, 0.03f * 0.03f),
        Level(0.0030f, 0.055f * 0.055f, 1.0f, 0.011f, 0.04f * 0.04f),
    )

    /** 1 low, 2 medium, 3 high; anything else is off (null). */
    fun level(n: Int): Level? = LEVELS.getOrNull(n - 1)

    /** (luma radius, chroma radius) in pixels for a photo whose short side is [shortSide]. Chroma at least 2 px. */
    fun radii(l: Level, shortSide: Int): Pair<Int, Int> =
        max(1, (l.lumaR * shortSide).roundToInt()) to max(2, (l.chromaR * shortSide).roundToInt())

    /** Tile margin that makes a tile's core exact: the guided filter reads 2 × radius around a pixel. */
    fun margin(l: Level, shortSide: Int): Int = radii(l, shortSide).let { 2 * max(it.first, it.second) + 1 }

    /** Core rectangle [x0, x1) × [y0, y1) and the extended one read for it, clipped to the photo. */
    data class Tile(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val ex0: Int, val ey0: Int, val ex1: Int, val ey1: Int)

    fun tiles(w: Int, h: Int, tile: Int, margin: Int): List<Tile> {
        val out = ArrayList<Tile>()
        var y = 0
        while (y < h) {
            val y1 = min(h, y + tile)
            var x = 0
            while (x < w) {
                val x1 = min(w, x + tile)
                out += Tile(x, y, x1, y1, max(0, x - margin), max(0, y - margin), min(w, x1 + margin), min(h, y1 + margin))
                x = x1
            }
            y = y1
        }
        return out
    }

    /** Denoises ARGB [px] (w × h) at [level]; [shortSide] is the whole photo's (differs from min(w, h) for a tile). Alpha kept. */
    fun filter(px: IntArray, w: Int, h: Int, level: Int, shortSide: Int = min(w, h)): IntArray {
        val l = level(level) ?: return px
        val n = w * h
        if (n == 0) return px
        val (rl, rc) = radii(l, shortSide)
        val y = FloatArray(n)
        val cb = FloatArray(n)
        val cr = FloatArray(n)
        for (i in 0 until n) {
            val p = px[i]
            val r = ((p shr 16) and 255) / 255f
            val g = ((p shr 8) and 255) / 255f
            val b = (p and 255) / 255f
            val yy = 0.299f * r + 0.587f * g + 0.114f * b
            y[i] = yy; cb[i] = b - yy; cr[i] = r - yy
        }
        val yq = selfGuided(y, w, h, rl, l.lumaEps)
        val meanI = boxMean(y, w, h, rc)
        val corrI = boxMean(FloatArray(n) { y[it] * y[it] }, w, h, rc)
        val cbq = jointGuided(y, cb, meanI, corrI, w, h, rc, l.chromaEps)
        val crq = jointGuided(y, cr, meanI, corrI, w, h, rc, l.chromaEps)
        return IntArray(n) { i ->
            val yy = y[i] + (yq[i] - y[i]) * l.lumaMix
            val r = yy + crq[i]
            val b = yy + cbq[i]
            val g = (yy - 0.299f * r - 0.114f * b) / 0.587f
            (px[i] and 0xFF000000.toInt()) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
        }
    }

    /** Same pixels as [filter], computed tile by tile (what DenoiseBitmap does on a Bitmap). */
    fun filterTiled(px: IntArray, w: Int, h: Int, level: Int, tile: Int = 512): IntArray {
        val l = level(level) ?: return px
        val short = min(w, h)
        val out = IntArray(w * h)
        for (t in tiles(w, h, tile, margin(l, short))) {
            val tw = t.ex1 - t.ex0
            val th = t.ey1 - t.ey0
            val sub = IntArray(tw * th) { px[(t.ey0 + it / tw) * w + t.ex0 + it % tw] }
            val res = filter(sub, tw, th, level, short)
            for (yy in t.y0 until t.y1) for (xx in t.x0 until t.x1) out[yy * w + xx] = res[(yy - t.ey0) * tw + xx - t.ex0]
        }
        return out
    }

    private fun byte(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)

    private fun selfGuided(i: FloatArray, w: Int, h: Int, r: Int, eps: Float): FloatArray {
        val n = w * h
        val mean = boxMean(i, w, h, r)
        val corr = boxMean(FloatArray(n) { i[it] * i[it] }, w, h, r)
        val a = FloatArray(n)
        val b = FloatArray(n)
        for (k in 0 until n) {
            val v = max(0f, corr[k] - mean[k] * mean[k])
            a[k] = v / (v + eps)
            b[k] = mean[k] * (1f - a[k])
        }
        val ma = boxMean(a, w, h, r)
        val mb = boxMean(b, w, h, r)
        return FloatArray(n) { ma[it] * i[it] + mb[it] }
    }

    private fun jointGuided(g: FloatArray, p: FloatArray, meanI: FloatArray, corrI: FloatArray, w: Int, h: Int, r: Int, eps: Float): FloatArray {
        val n = w * h
        val meanP = boxMean(p, w, h, r)
        val corrIp = boxMean(FloatArray(n) { g[it] * p[it] }, w, h, r)
        val a = FloatArray(n)
        val b = FloatArray(n)
        for (k in 0 until n) {
            val v = max(0f, corrI[k] - meanI[k] * meanI[k])
            a[k] = (corrIp[k] - meanI[k] * meanP[k]) / (v + eps)
            b[k] = meanP[k] - a[k] * meanI[k]
        }
        val ma = boxMean(a, w, h, r)
        val mb = boxMean(b, w, h, r)
        return FloatArray(n) { ma[it] * g[it] + mb[it] }
    }

    private const val FIX = 1048576.0 // 2^20

    /**
     * Mean over the (2r+1)² window clamped at the borders. Sums are fixed point Longs, so the result for a pixel depends only
     * on its window, not on where the running sum started: tiles match the whole photo exactly.
     */
    internal fun boxMean(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val q = LongArray(w * h) { (src[it] * FIX).roundToLong() }
        val rows = LongArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0L
            for (x in 0..min(r, w - 1)) sum += q[row + x]
            for (x in 0 until w) {
                rows[row + x] = sum
                if (x + r + 1 <= w - 1) sum += q[row + x + r + 1]
                if (x - r >= 0) sum -= q[row + x - r]
            }
        }
        val out = FloatArray(w * h)
        for (x in 0 until w) {
            val cw = min(w - 1, x + r) - max(0, x - r) + 1
            var sum = 0L
            for (y in 0..min(r, h - 1)) sum += rows[y * w + x]
            for (y in 0 until h) {
                val ch = min(h - 1, y + r) - max(0, y - r) + 1
                out[y * w + x] = (sum / (FIX * cw * ch)).toFloat()
                if (y + r + 1 <= h - 1) sum += rows[(y + r + 1) * w + x]
                if (y - r >= 0) sum -= rows[(y - r) * w + x]
            }
        }
        return out
    }
}
