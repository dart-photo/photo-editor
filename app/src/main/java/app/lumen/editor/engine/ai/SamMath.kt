package app.lumen.editor.engine.ai

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths for MobileSAM (no android.*, so it runs in JVM unit tests). */
object SamMath {
    const val TARGET = 1024
    private const val SOFT_RANGE = 2f // logits within +-2 of 0 get a partial alpha, so the edge is about one pixel soft

    /** Factor that brings the long side to 1024 (also enlarges small photos, like SAM's own preprocessing). */
    fun resizeScale(w: Int, h: Int): Float {
        require(w > 0 && h > 0) { "bad size" }
        return TARGET.toFloat() / max(w, h)
    }

    /** Size of the resized frame the encoder sees and the prompts live in. */
    fun resizedSize(w: Int, h: Int): Pair<Int, Int> {
        val s = resizeScale(w, h)
        return max(1, (w * s).roundToInt()) to max(1, (h * s).roundToInt())
    }

    /**
     * ARGB pixels -> HWC float 0..255 RGB at the resized size (area average when shrinking, bilinear when enlarging).
     * Returns (data, width, height).
     */
    fun inputImage(argb: IntArray, w: Int, h: Int): Triple<FloatArray, Int, Int> {
        require(w > 0 && h > 0 && argb.size >= w * h) { "bad sizes" }
        val (nw, nh) = resizedSize(w, h)
        val out = FloatArray(nw * nh * 3)
        val sx = w.toFloat() / nw
        val sy = h.toFloat() / nh
        val shrink = sx > 1f || sy > 1f
        for (y in 0 until nh) {
            for (x in 0 until nw) {
                val o = (y * nw + x) * 3
                if (shrink) {
                    val x0 = floor(x * sx).toInt().coerceIn(0, w - 1)
                    val x1 = min(w, max(x0 + 1, ceil((x + 1) * sx).toInt()))
                    val y0 = floor(y * sy).toInt().coerceIn(0, h - 1)
                    val y1 = min(h, max(y0 + 1, ceil((y + 1) * sy).toInt()))
                    var r = 0f
                    var g = 0f
                    var b = 0f
                    for (yy in y0 until y1) for (xx in x0 until x1) {
                        val p = argb[yy * w + xx]
                        r += (p shr 16) and 255
                        g += (p shr 8) and 255
                        b += p and 255
                    }
                    val n = ((y1 - y0) * (x1 - x0)).toFloat()
                    out[o] = r / n
                    out[o + 1] = g / n
                    out[o + 2] = b / n
                } else {
                    // pixel-centre aligned bilinear
                    val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (w - 1).toFloat())
                    val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (h - 1).toFloat())
                    val x0 = fx.toInt()
                    val y0 = fy.toInt()
                    val x1 = min(w - 1, x0 + 1)
                    val y1 = min(h - 1, y0 + 1)
                    val tx = fx - x0
                    val ty = fy - y0
                    for (c in 0..2) {
                        val shift = 16 - 8 * c
                        val a = (argb[y0 * w + x0] shr shift) and 255
                        val b = (argb[y0 * w + x1] shr shift) and 255
                        val cc = (argb[y1 * w + x0] shr shift) and 255
                        val d = (argb[y1 * w + x1] shr shift) and 255
                        out[o + c] = (a * (1 - tx) + b * tx) * (1 - ty) + (cc * (1 - tx) + d * tx) * ty
                    }
                }
            }
        }
        return Triple(out, nw, nh)
    }

    /**
     * (u, v, label) triples in source uv -> point_coords (x, y in the resized frame) + point_labels, with the (0, 0, -1)
     * padding point SAM expects when there is no box. Drops non-finite values, labels other than 0/1 and a trailing partial triple.
     */
    fun prompts(points: List<Float>, srcW: Int, srcH: Int, scale: Float): Pair<FloatArray, FloatArray> {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val ls = ArrayList<Float>()
        var i = 0
        while (i + 2 < points.size) {
            val u = points[i]
            val v = points[i + 1]
            val l = points[i + 2]
            i += 3
            if (!u.isFinite() || !v.isFinite() || !l.isFinite() || (l != 0f && l != 1f)) continue
            xs.add(u.coerceIn(0f, 1f) * srcW * scale)
            ys.add(v.coerceIn(0f, 1f) * srcH * scale)
            ls.add(l)
        }
        xs.add(0f)
        ys.add(0f)
        ls.add(-1f)
        val coords = FloatArray(xs.size * 2)
        for (k in xs.indices) {
            coords[2 * k] = xs[k]
            coords[2 * k + 1] = ys[k]
        }
        return coords to ls.toFloatArray()
    }

    /**
     * Decoder logits (w x h, > 0 = selected) -> mask: 255 inside, 0 outside, a ~1 px partial alpha where |logit| is small,
     * then area-downscaled so the long side is at most [maxSide] (never enlarged).
     */
    fun maskFrom(logits: FloatArray, w: Int, h: Int, maxSide: Int = 1024): Mask {
        require(w > 0 && h > 0 && logits.size >= w * h) { "bad sizes" }
        val alpha = FloatArray(w * h) {
            val l = logits[it]
            (if (l >= SOFT_RANGE) 1f else if (l <= -SOFT_RANGE) 0f else 0.5f + l / (2 * SOFT_RANGE)) * 255f
        }
        val (px, mw, mh) = HairMath.downscale(alpha, w, h, maxSide)
        return Mask(mw, mh, ByteArray(mw * mh) { px[it].roundToInt().coerceIn(0, 255).toByte() })
    }

    /**
     * Mask from the decoder's `low_res_masks` (1×1×256×256 logits over the PADDED 1024 frame). The bundled decoder's own
     * `masks` output crops a fixed 1024×682 window before resizing, which shifts masks on other aspect ratios, so the
     * post-processing is done here: sample the 256 grid bilinearly at each output pixel's place in the 1024 frame (the photo
     * occupies its top-left resizedW × resizedH), then threshold like [maskFrom]. Output long side ≤ [maxSide].
     */
    fun maskFromLowRes(low: FloatArray, srcW: Int, srcH: Int, maxSide: Int = 1024): Mask {
        require(srcW > 0 && srcH > 0 && low.size >= LOW * LOW) { "bad sizes" }
        val k = minOf(1f, maxSide.toFloat() / maxOf(srcW, srcH))
        val mw = maxOf(1, (srcW * k).roundToInt())
        val mh = maxOf(1, (srcH * k).roundToInt())
        val (rw, rh) = resizedSize(srcW, srcH)
        val out = ByteArray(mw * mh)
        for (y in 0 until mh) {
            // Output pixel centre -> 1024 frame -> 256 grid (pixel-centre aligned, like a bilinear upsample).
            val gy = ((y + 0.5f) * rh / mh / 4f - 0.5f).coerceIn(0f, LOW - 1f)
            val y0 = gy.toInt()
            val y1 = minOf(LOW - 1, y0 + 1)
            val ty = gy - y0
            for (x in 0 until mw) {
                val gx = ((x + 0.5f) * rw / mw / 4f - 0.5f).coerceIn(0f, LOW - 1f)
                val x0 = gx.toInt()
                val x1 = minOf(LOW - 1, x0 + 1)
                val tx = gx - x0
                val top = low[y0 * LOW + x0] * (1 - tx) + low[y0 * LOW + x1] * tx
                val bottom = low[y1 * LOW + x0] * (1 - tx) + low[y1 * LOW + x1] * tx
                val l = top * (1 - ty) + bottom * ty
                val a = if (l >= SOFT_RANGE) 1f else if (l <= -SOFT_RANGE) 0f else 0.5f + l / (2 * SOFT_RANGE)
                out[y * mw + x] = (a * 255f).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return Mask(mw, mh, out)
    }

    private const val LOW = 256
}
