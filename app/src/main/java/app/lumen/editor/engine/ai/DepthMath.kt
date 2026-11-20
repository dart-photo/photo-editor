package app.lumen.editor.engine.ai

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths around Depth Anything V2 Small: tensor layout, depth normalisation, 8-bit resize (06 §6.5). */
object DepthMath {
    const val MODEL = "depth_anything_v2_small_fp16.onnx"
    const val INPUT = "pixel_values"
    const val OUTPUT = "predicted_depth"
    private const val LONG_SIDE = 518
    private const val PATCH = 14
    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    /**
     * Long side -> 518 keeping aspect, both sides rounded to the nearest multiple of 14, each >= 14.
     * Never upscales: a photo smaller than 518 keeps its size (so a 1x1 image gives 14x14, not a 518x518 blow-up).
     */
    fun inputSize(w: Int, h: Int): Pair<Int, Int> {
        val sw = max(1, w)
        val sh = max(1, h)
        val scale = min(1f, LONG_SIDE.toFloat() / max(sw, sh))
        fun snap(v: Int) = max(PATCH, (v * scale / PATCH).roundToInt() * PATCH)
        return snap(sw) to snap(sh)
    }

    /** argb already resized to inputSize; NCHW float, /255 then ImageNet mean/std. */
    fun toTensor(argb: IntArray, w: Int, h: Int): FloatArray {
        val n = w * h
        val out = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = argb[i]
            out[i] = (((p shr 16) and 255) / 255f - MEAN[0]) / STD[0]
            out[n + i] = (((p shr 8) and 255) / 255f - MEAN[1]) / STD[1]
            out[2 * n + i] = ((p and 255) / 255f - MEAN[2]) / STD[2]
        }
        return out
    }

    /** Maps the 2nd..98th percentile of [out] to 0..255 (255 = nearest), clamped; a flat or NaN-only map -> all 128. */
    fun normalize(out: FloatArray, w: Int, h: Int): ByteArray {
        val n = w * h
        val flat = ByteArray(n) { 128.toByte() }
        val finite = FloatArray(min(n, out.size))
        var m = 0
        for (i in finite.indices) if (out[i].isFinite()) finite[m++] = out[i]
        if (m == 0) return flat
        finite.sort(0, m)
        val lo = finite[((m - 1) * 0.02f).toInt()]
        val hi = finite[((m - 1) * 0.98f).toInt()]
        // A range this small is noise; stretching it would paint a fake depth.
        if (!(hi - lo > 1e-6f)) return flat
        val res = ByteArray(n)
        for (i in 0 until n) {
            val v = if (i < out.size) out[i] else Float.NaN
            res[i] = if (v.isFinite()) (((v - lo) / (hi - lo)) * 255f).roundToInt().coerceIn(0, 255).toByte() else 128.toByte()
        }
        return res
    }

    /** Bilinear, pixel-centre aligned resize of an 8-bit map. */
    fun resize(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        if (sw == dw && sh == dh) return src.copyOf()
        val out = ByteArray(dw * dh)
        for (y in 0 until dh) {
            val fy = ((y + 0.5f) * sh / dh - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val y0 = floor(fy).toInt()
            val y1 = min(sh - 1, y0 + 1)
            val ty = fy - y0
            for (x in 0 until dw) {
                val fx = ((x + 0.5f) * sw / dw - 0.5f).coerceIn(0f, (sw - 1).toFloat())
                val x0 = floor(fx).toInt()
                val x1 = min(sw - 1, x0 + 1)
                val tx = fx - x0
                val top = (src[y0 * sw + x0].toInt() and 255) * (1 - tx) + (src[y0 * sw + x1].toInt() and 255) * tx
                val bot = (src[y1 * sw + x0].toInt() and 255) * (1 - tx) + (src[y1 * sw + x1].toInt() and 255) * tx
                out[y * dw + x] = (top * (1 - ty) + bot * ty).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }
}
