package app.lumen.editor.engine.ai

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure helpers for face restoration (09 siêu nét khuôn mặt): align a face to the 512 px crop GFPGAN was trained on,
 * convert to / from its [-1, 1] NCHW tensors, and paste the result back with a soft elliptical mask.
 */
object FaceRestoreMath {
    const val SIZE = 512

    /**
     * Five-point FFHQ alignment template at 512 px (left eye, right eye, nose tip, left and right mouth corner, image
     * left to right), the standard one used with GFPGAN (facexlib, MIT).
     */
    val TEMPLATE = floatArrayOf(
        192.98138f, 239.94708f, 318.90277f, 240.1936f, 256.63416f, 314.01935f, 201.26117f, 371.41043f, 313.08905f, 371.15118f,
    )

    // MediaPipe Face Landmarker indices: iris centres, nose tip, mouth corners.
    private const val IRIS_A = 468
    private const val IRIS_B = 473
    private const val NOSE_TIP = 1
    private const val MOUTH_A = 61
    private const val MOUTH_B = 291

    /** Eye distance under which a face is too small to restore (pixels of the photo). */
    const val MIN_EYE_PX = 6f

    /** Largest patch side, so a big face does not make a huge PNG. */
    const val MAX_PATCH_SIDE = 1536

    /** The five template points of [face] in pixels of a [w] × [h] photo, each pair ordered image left to right. */
    fun landmarks5(face: Face, w: Int, h: Int): FloatArray {
        fun px(i: Int) = floatArrayOf(face.x(i) * w, face.y(i) * h)
        val (le, re) = listOf(px(IRIS_A), px(IRIS_B)).sortedBy { it[0] }
        val nose = px(NOSE_TIP)
        val (lm, rm) = listOf(px(MOUTH_A), px(MOUTH_B)).sortedBy { it[0] }
        return floatArrayOf(le[0], le[1], re[0], re[1], nose[0], nose[1], lm[0], lm[1], rm[0], rm[1])
    }

    fun eyeDistance(p: FloatArray): Float {
        val dx = p[2] - p[0]
        val dy = p[3] - p[1]
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Least-squares similarity (rotation, uniform scale, translation) taking [src] points onto [dst] points (x, y pairs):
     * returns (a, b, tx, ty) for x' = a·x − b·y + tx, y' = b·x + a·y + ty.
     */
    fun similarity(src: FloatArray, dst: FloatArray): FloatArray {
        require(src.size == dst.size && src.size >= 4 && src.size % 2 == 0) { "need matching point pairs" }
        val n = src.size / 2
        var sx = 0.0; var sy = 0.0; var dx = 0.0; var dy = 0.0
        for (i in 0 until n) { sx += src[2 * i]; sy += src[2 * i + 1]; dx += dst[2 * i]; dy += dst[2 * i + 1] }
        sx /= n; sy /= n; dx /= n; dy /= n
        var num1 = 0.0; var num2 = 0.0; var den = 0.0
        for (i in 0 until n) {
            val x = src[2 * i] - sx
            val y = src[2 * i + 1] - sy
            val u = dst[2 * i] - dx
            val v = dst[2 * i + 1] - dy
            num1 += x * u + y * v
            num2 += x * v - y * u
            den += x * x + y * y
        }
        require(den > 1e-9) { "points coincide" }
        val a = num1 / den
        val b = num2 / den
        val tx = dx - (a * sx - b * sy)
        val ty = dy - (b * sx + a * sy)
        return floatArrayOf(a.toFloat(), b.toFloat(), tx.toFloat(), ty.toFloat())
    }

    /** The inverse of a [similarity] transform. */
    fun invert(m: FloatArray): FloatArray {
        val (a, b, tx, ty) = m.let { listOf(it[0], it[1], it[2], it[3]) }
        val s = a * a + b * b
        require(s > 1e-12f) { "degenerate transform" }
        val ia = a / s
        val ib = -b / s
        return floatArrayOf(ia, ib, -(ia * tx - ib * ty), -(ib * tx + ia * ty))
    }

    fun apply(m: FloatArray, x: Float, y: Float): FloatArray = floatArrayOf(m[0] * x - m[1] * y + m[2], m[1] * x + m[0] * y + m[3])

    /** Pixels of the crop per pixel of the photo. */
    fun scale(m: FloatArray): Float = sqrt(m[0] * m[0] + m[1] * m[1])

    /**
     * The aligned [SIZE]² crop of [argb] (w × h) as NCHW RGB in [-1, 1]; [toCrop] maps photo pixels to crop pixels.
     * Bilinear, with edge pixels repeated outside the photo.
     */
    fun crop(argb: IntArray, w: Int, h: Int, toCrop: FloatArray): FloatArray {
        val inv = invert(toCrop)
        val plane = SIZE * SIZE
        val out = FloatArray(3 * plane)
        for (cy in 0 until SIZE) for (cx in 0 until SIZE) {
            val p = apply(inv, cx + 0.5f, cy + 0.5f)
            val c = bilinear(argb, w, h, p[0] - 0.5f, p[1] - 0.5f)
            val i = cy * SIZE + cx
            out[i] = c[0] / 127.5f - 1f
            out[plane + i] = c[1] / 127.5f - 1f
            out[2 * plane + i] = c[2] / 127.5f - 1f
        }
        return out
    }

    /** The model's NCHW [-1, 1] output as RGB floats 0..255, interleaved (r, g, b per pixel). */
    fun toRgb(nchw: FloatArray): FloatArray {
        val plane = SIZE * SIZE
        require(nchw.size >= 3 * plane) { "output must be 3 × $SIZE²" }
        val out = FloatArray(3 * plane)
        for (i in 0 until plane) for (c in 0 until 3) {
            out[i * 3 + c] = ((nchw[c * plane + i].coerceIn(-1f, 1f) + 1f) * 127.5f)
        }
        return out
    }

    /**
     * Soft face mask in crop pixels: 1 inside an ellipse around the template face, fading to 0 at its rim, so hair and
     * background around the face are left as they were.
     */
    fun maskAt(cx: Float, cy: Float): Float {
        val nx = (cx - MASK_CX) / MASK_RX
        val ny = (cy - MASK_CY) / MASK_RY
        val r = sqrt(nx * nx + ny * ny)
        val t = ((1f - r) / MASK_FEATHER).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private const val MASK_CX = 256f
    private const val MASK_CY = 276f
    private const val MASK_RX = 226f
    private const val MASK_RY = 262f
    private const val MASK_FEATHER = 0.22f

    /**
     * The patch rectangle in photo pixels (x0, y0, x1, y1), clamped to the photo, that holds the masked face of the crop
     * placed by [toCrop]; null when it falls outside the photo.
     */
    fun patchBounds(toCrop: FloatArray, w: Int, h: Int): IntArray? {
        val inv = invert(toCrop)
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        // The ellipse's bounding box corners in crop space bound the mask.
        for ((cx, cy) in listOf(
            MASK_CX - MASK_RX to MASK_CY - MASK_RY, MASK_CX + MASK_RX to MASK_CY - MASK_RY,
            MASK_CX - MASK_RX to MASK_CY + MASK_RY, MASK_CX + MASK_RX to MASK_CY + MASK_RY,
        )) {
            val p = apply(inv, cx, cy)
            x0 = min(x0, p[0]); y0 = min(y0, p[1]); x1 = max(x1, p[0]); y1 = max(y1, p[1])
        }
        val l = floor(x0).toInt().coerceIn(0, w)
        val t = floor(y0).toInt().coerceIn(0, h)
        val r = ceil(x1).toInt().coerceIn(0, w)
        val b = ceil(y1).toInt().coerceIn(0, h)
        return if (r - l < 1 || b - t < 1) null else intArrayOf(l, t, r, b)
    }

    /**
     * Patch resolution per photo pixel: a small face keeps the crop's extra detail (up to 4×), within [MAX_PATCH_SIDE].
     */
    fun patchScale(toCrop: FloatArray, box: IntArray): Float {
        val side = max(box[2] - box[0], box[3] - box[1]).coerceAtLeast(1)
        return scale(toCrop).coerceIn(1f, 4f).coerceAtMost(MAX_PATCH_SIDE.toFloat() / side)
    }

    /**
     * The restored face as an ARGB patch (pw × ph) covering [box] (photo pixels) at [k] patch pixels per photo pixel; alpha
     * is the soft mask, colour comes from [rgb] (the 512² crop result, see [toRgb]).
     */
    fun patch(rgb: FloatArray, toCrop: FloatArray, box: IntArray, k: Float, pw: Int, ph: Int): IntArray {
        val out = IntArray(pw * ph)
        for (py in 0 until ph) for (px in 0 until pw) {
            // Centre of the patch pixel in photo pixels, then in crop pixels.
            val sx = box[0] + (px + 0.5f) / k
            val sy = box[1] + (py + 0.5f) / k
            val c = apply(toCrop, sx, sy)
            val a = maskAt(c[0], c[1])
            if (a <= 0f) continue
            val col = bilinearRgb(rgb, c[0] - 0.5f, c[1] - 0.5f)
            val ai = (a * 255f + 0.5f).toInt().coerceIn(0, 255)
            out[py * pw + px] = (ai shl 24) or (clamp8(col[0]) shl 16) or (clamp8(col[1]) shl 8) or clamp8(col[2])
        }
        return out
    }

    /** Patch size for [box] at scale [k], at least 1 × 1. */
    fun patchSize(box: IntArray, k: Float): IntArray =
        intArrayOf(max(1, (((box[2] - box[0]) * k) + 0.5f).toInt()), max(1, (((box[3] - box[1]) * k) + 0.5f).toInt()))

    private fun clamp8(v: Float) = (v + 0.5f).toInt().coerceIn(0, 255)

    private fun bilinear(argb: IntArray, w: Int, h: Int, x: Float, y: Float): FloatArray {
        val xf = x.coerceIn(0f, (w - 1).toFloat())
        val yf = y.coerceIn(0f, (h - 1).toFloat())
        val x0 = xf.toInt(); val y0 = yf.toInt()
        val x1 = min(x0 + 1, w - 1); val y1 = min(y0 + 1, h - 1)
        val fx = xf - x0; val fy = yf - y0
        val out = FloatArray(3)
        val p00 = argb[y0 * w + x0]; val p10 = argb[y0 * w + x1]; val p01 = argb[y1 * w + x0]; val p11 = argb[y1 * w + x1]
        for (c in 0 until 3) {
            val sh = 16 - c * 8
            val top = ((p00 shr sh) and 255) * (1 - fx) + ((p10 shr sh) and 255) * fx
            val bot = ((p01 shr sh) and 255) * (1 - fx) + ((p11 shr sh) and 255) * fx
            out[c] = top * (1 - fy) + bot * fy
        }
        return out
    }

    private fun bilinearRgb(rgb: FloatArray, x: Float, y: Float): FloatArray {
        val last = (SIZE - 1).toFloat()
        val xf = x.coerceIn(0f, last)
        val yf = y.coerceIn(0f, last)
        val x0 = xf.toInt(); val y0 = yf.toInt()
        val x1 = min(x0 + 1, SIZE - 1); val y1 = min(y0 + 1, SIZE - 1)
        val fx = xf - x0; val fy = yf - y0
        val out = FloatArray(3)
        for (c in 0 until 3) {
            val top = rgb[(y0 * SIZE + x0) * 3 + c] * (1 - fx) + rgb[(y0 * SIZE + x1) * 3 + c] * fx
            val bot = rgb[(y1 * SIZE + x0) * 3 + c] * (1 - fx) + rgb[(y1 * SIZE + x1) * 3 + c] * fx
            out[c] = top * (1 - fy) + bot * fy
        }
        return out
    }
}
