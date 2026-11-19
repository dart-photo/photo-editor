package app.lumen.editor.engine.ai

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths around the segmentation models (no android.*, so it runs in JVM unit tests). */
object SegmenterMath {
    class Spec(
        val model: String,
        val inputName: String,
        val outputName: String,
        /** Fixed square input size, or null for "scale by short side". */
        val fixed: Int?,
        val shortSide: Int,
        val multiple: Int,
        val mean: FloatArray,
        val std: FloatArray,
        /** Divide by the image maximum (U²-Net) instead of by 255. */
        val scaleByMax: Boolean,
        /** Stretch the raw output to 0..1 (U²-Net saliency) instead of clamping (MODNet alpha). */
        val minMaxOutput: Boolean,
    )

    /** Longest tensor side for the portrait model, so a 1:100 strip cannot ask for a giant tensor. */
    private const val MAX_SIDE = 2048

    val SUBJECT = Spec(
        "u2netp.onnx", "input.1", "1959", 320, 320, 1,
        floatArrayOf(0.485f, 0.456f, 0.406f), floatArrayOf(0.229f, 0.224f, 0.225f),
        scaleByMax = true, minMaxOutput = true,
    )
    val PORTRAIT = Spec(
        "modnet.onnx", "input", "output", null, 512, 32,
        floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f),
        scaleByMax = false, minMaxOutput = false,
    )

    fun specFor(mode: String): Spec = if (mode == "portrait") PORTRAIT else SUBJECT

    /** Tensor size for a w×h photo; small photos are never upscaled (the model gains nothing) but stay >= one `multiple`. */
    fun inputSize(spec: Spec, w: Int, h: Int): Pair<Int, Int> {
        spec.fixed?.let { return it to it }
        val sw = max(1, w)
        val sh = max(1, h)
        val scale = minOf(1f, spec.shortSide.toFloat() / min(sw, sh), MAX_SIDE.toFloat() / max(sw, sh))
        fun fit(v: Int): Int = max(spec.multiple, (floor(v * scale).toInt() / spec.multiple) * spec.multiple)
        return fit(sw) to fit(sh)
    }

    /** [argb] is already resized to the input size; returns NCHW floats (RGB planes) normalised per [spec]. */
    fun toTensor(argb: IntArray, w: Int, h: Int, spec: Spec): FloatArray {
        val n = w * h
        require(argb.size >= n) { "pixel array too small" }
        var peak = 1f
        if (spec.scaleByMax) {
            var m = 0
            for (i in 0 until n) {
                val p = argb[i]
                m = max(m, max((p shr 16) and 255, max((p shr 8) and 255, p and 255)))
            }
            // An all-black image would divide by zero.
            peak = max(m, 1).toFloat()
        } else {
            peak = 255f
        }
        val out = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = argb[i]
            out[i] = ((((p shr 16) and 255) / peak) - spec.mean[0]) / spec.std[0]
            out[n + i] = ((((p shr 8) and 255) / peak) - spec.mean[1]) / spec.std[1]
            out[2 * n + i] = (((p and 255) / peak) - spec.mean[2]) / spec.std[2]
        }
        return out
    }

    fun toMask(out: FloatArray, w: Int, h: Int, spec: Spec): ByteArray {
        val n = w * h
        require(out.size >= n) { "model output too small" }
        val res = ByteArray(n)
        if (spec.minMaxOutput) {
            var lo = Float.POSITIVE_INFINITY
            var hi = Float.NEGATIVE_INFINITY
            for (i in 0 until n) {
                val v = out[i]
                if (v.isNaN()) continue
                lo = min(lo, v); hi = max(hi, v)
            }
            // Flat output means the model saw nothing; an empty mask is the honest answer.
            if (!(hi - lo > 1e-6f)) return res
            val k = 255f / (hi - lo)
            for (i in 0 until n) {
                val v = out[i]
                res[i] = if (v.isNaN()) 0 else ((v - lo) * k).roundToInt().coerceIn(0, 255).toByte()
            }
        } else {
            for (i in 0 until n) {
                val v = out[i]
                res[i] = if (v.isNaN()) 0 else (v.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
            }
        }
        return res
    }

    fun coverage(alpha: ByteArray): Float {
        if (alpha.isEmpty()) return 0f
        var c = 0
        for (b in alpha) if ((b.toInt() and 255) > 127) c++
        return c.toFloat() / alpha.size
    }

    /**
     * Upsamples [mask] bilinearly to the guide size, then snaps the edge to the photo with a guided filter on [guideLuma]
     * (radius ~0.6 % of the short side, eps 1e-3). Every box sum is a running sum, so the cost is O(pixels), not O(pixels·r²).
     */
    fun guidedUpsample(mask: ByteArray, mw: Int, mh: Int, guideLuma: FloatArray, gw: Int, gh: Int): ByteArray {
        require(mw > 0 && mh > 0 && gw > 0 && gh > 0 && mask.size >= mw * mh && guideLuma.size >= gw * gh) { "bad sizes" }
        val n = gw * gh
        val p = FloatArray(n)
        // Bilinear, pixel-centre aligned.
        for (y in 0 until gh) {
            val fy = ((y + 0.5f) * mh / gh - 0.5f).coerceIn(0f, (mh - 1).toFloat())
            val y0 = fy.toInt(); val y1 = min(mh - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until gw) {
                val fx = ((x + 0.5f) * mw / gw - 0.5f).coerceIn(0f, (mw - 1).toFloat())
                val x0 = fx.toInt(); val x1 = min(mw - 1, x0 + 1); val tx = fx - x0
                val a = (mask[y0 * mw + x0].toInt() and 255) * (1 - tx) + (mask[y0 * mw + x1].toInt() and 255) * tx
                val b = (mask[y1 * mw + x0].toInt() and 255) * (1 - tx) + (mask[y1 * mw + x1].toInt() and 255) * tx
                p[y * gw + x] = (a * (1 - ty) + b * ty) / 255f
            }
        }
        val r = max(1, (min(gw, gh) * 0.006f).roundToInt())
        val eps = 1e-3f
        val i = guideLuma.copyOf(n)
        val meanI = boxMean(i, gw, gh, r)
        val meanP = boxMean(p, gw, gh, r)
        val ip = FloatArray(n) { i[it] * p[it] }
        val ii = FloatArray(n) { i[it] * i[it] }
        val corrIp = boxMean(ip, gw, gh, r)
        val corrI = boxMean(ii, gw, gh, r)
        val a = FloatArray(n)
        val b = FloatArray(n)
        for (k in 0 until n) {
            val varI = corrI[k] - meanI[k] * meanI[k]
            val cov = corrIp[k] - meanI[k] * meanP[k]
            a[k] = cov / (varI + eps)
            b[k] = meanP[k] - a[k] * meanI[k]
        }
        val meanA = boxMean(a, gw, gh, r)
        val meanB = boxMean(b, gw, gh, r)
        val out = ByteArray(n)
        for (k in 0 until n) {
            val q = meanA[k] * i[k] + meanB[k]
            out[k] = (q.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
        }
        return out
    }

    /** Mean over a (2r+1)² window clamped at the borders; separable running sums, O(w·h). */
    fun boxMean(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        // Doubles keep the running sum exact enough over long rows.
        for (y in 0 until h) {
            val row = y * w
            var sum = 0.0
            for (x in 0..min(r, w - 1)) sum += src[row + x]
            for (x in 0 until w) {
                val lo = max(0, x - r)
                val hi = min(w - 1, x + r)
                tmp[row + x] = (sum / (hi - lo + 1)).toFloat()
                if (x + r + 1 <= w - 1) sum += src[row + x + r + 1]
                if (x - r >= 0) sum -= src[row + x - r]
            }
        }
        for (x in 0 until w) {
            var sum = 0.0
            for (y in 0..min(r, h - 1)) sum += tmp[y * w + x]
            for (y in 0 until h) {
                val lo = max(0, y - r)
                val hi = min(h - 1, y + r)
                out[y * w + x] = (sum / (hi - lo + 1)).toFloat()
                if (y + r + 1 <= h - 1) sum += tmp[(y + r + 1) * w + x]
                if (y - r >= 0) sum -= tmp[(y - r) * w + x]
            }
        }
        return out
    }
}
