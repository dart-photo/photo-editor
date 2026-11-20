package app.lumen.editor.engine.ai

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths for the hair mask (no android.*, so it runs in JVM unit tests). */
object HairMath {
    const val EPS = 1e-3f
    const val MAX_SIDE = 1024

    /**
     * Guided filter (He et al.): [p] (the coarse mask) is re-fitted to [guide] (photo luma) inside (2r+1)² windows, so the mask
     * edge follows strands and the hairline of the photo. Both are w×h; returns unclamped floats. Cost O(w·h).
     */
    fun guidedFilter(guide: FloatArray, p: FloatArray, w: Int, h: Int, r: Int, eps: Float): FloatArray {
        val n = w * h
        require(w > 0 && h > 0 && guide.size >= n && p.size >= n) { "bad sizes" }
        val rr = max(1, r)
        val meanI = SegmenterMath.boxMean(guide, w, h, rr)
        val meanP = SegmenterMath.boxMean(p, w, h, rr)
        val corrIp = SegmenterMath.boxMean(FloatArray(n) { guide[it] * p[it] }, w, h, rr)
        val corrI = SegmenterMath.boxMean(FloatArray(n) { guide[it] * guide[it] }, w, h, rr)
        val a = FloatArray(n)
        val b = FloatArray(n)
        for (k in 0 until n) {
            val varI = corrI[k] - meanI[k] * meanI[k]
            val cov = corrIp[k] - meanI[k] * meanP[k]
            a[k] = cov / (varI + eps)
            b[k] = meanP[k] - a[k] * meanI[k]
        }
        val meanA = SegmenterMath.boxMean(a, w, h, rr)
        val meanB = SegmenterMath.boxMean(b, w, h, rr)
        return FloatArray(n) { meanA[it] * guide[it] + meanB[it] }
    }

    /** Area-average downscale so the long side is at most [maxSide]; never upscales. Returns (pixels, width, height). */
    fun downscale(src: FloatArray, w: Int, h: Int, maxSide: Int): Triple<FloatArray, Int, Int> {
        require(w > 0 && h > 0 && src.size >= w * h) { "bad sizes" }
        val scale = min(1f, maxSide.toFloat() / max(w, h))
        if (scale >= 1f) return Triple(src, w, h)
        val nw = max(1, (w * scale).roundToInt())
        val nh = max(1, (h * scale).roundToInt())
        val out = FloatArray(nw * nh)
        for (y in 0 until nh) {
            val y0 = floor(y.toFloat() * h / nh).toInt()
            val y1 = min(h, max(y0 + 1, ceil((y + 1f) * h / nh).toInt()))
            for (x in 0 until nw) {
                val x0 = floor(x.toFloat() * w / nw).toInt()
                val x1 = min(w, max(x0 + 1, ceil((x + 1f) * w / nw).toInt()))
                var sum = 0f
                for (yy in y0 until y1) for (xx in x0 until x1) sum += src[yy * w + xx]
                out[y * nw + x] = sum / ((y1 - y0) * (x1 - x0))
            }
        }
        return Triple(out, nw, nh)
    }

    /** Guided radius for a grid: about 1 % of its long side. */
    fun refineRadius(w: Int, h: Int): Int = max(1, (max(w, h) * 0.01f).roundToInt())

    /** Refines a coarse hair confidence (0..1) against the photo luma and returns mask bytes. */
    fun refine(conf: FloatArray, luma: FloatArray, w: Int, h: Int): ByteArray {
        val q = guidedFilter(luma, conf, w, h, refineRadius(w, h), EPS)
        return ByteArray(w * h) { (q[it].coerceIn(0f, 1f) * 255f).roundToInt().toByte() }
    }
}
