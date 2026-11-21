package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Sản phẩm" (13 C6): the cut-out subject centred in a square with an 8 % margin on its long side, over a plain or
 * gradient background, with a soft contact shadow (an ellipse under the bottom of the subject box). Pure pixels.
 */
object ProductShot {
    const val MARGIN = 0.08f
    const val MIN_SIDE = 512
    const val MAX_SIDE = 2048
    /** Shadow darkness at its centre. */
    const val SHADOW_PEAK = 0.35f
    private const val SHADOW_RX = 0.42f
    // Half-height as a fraction of the square, so a tall narrow product still gets a visible shadow.
    private const val SHADOW_RY = 0.025f

    /** Vertical gradient from [top] to [bottom] (equal = plain); alpha 0 = transparent. */
    class Background(val top: Long, val bottom: Long)

    /** "Nhiều nền": the backgrounds offered side by side, by id. */
    val BACKGROUNDS: List<Pair<String, Background>> = listOf(
        "white" to Background(0xFFFFFFFF, 0xFFFFFFFF),
        "grey" to Background(0xFFEDEDED, 0xFFEDEDED),
        "studio" to Background(0xFFFFFFFF, 0xFFCFCFCF),
        "warm" to Background(0xFFFFF3E0, 0xFFFFCCBC),
        "cool" to Background(0xFFE3F2FD, 0xFFB3D4F5),
        "clear" to Background(0, 0),
    )

    /** Square side for a subject box of [boxW] × [boxH] photo px: about 1:1 with the photo, within [MIN_SIDE]..[MAX_SIDE]. */
    fun side(boxW: Int, boxH: Int): Int = (max(boxW, boxH) / (1f - 2f * MARGIN)).roundToInt().coerceIn(MIN_SIDE, MAX_SIDE)

    /** Where a [boxW] × [boxH] subject goes in a [side] square: left, top, right, bottom in output px. */
    fun place(boxW: Int, boxH: Int, side: Int): FloatArray {
        val s = side * (1f - 2f * MARGIN) / max(1, max(boxW, boxH))
        val w = boxW * s
        val h = boxH * s
        val l = (side - w) / 2f
        val t = (side - h) / 2f
        return floatArrayOf(l, t, l + w, t + h)
    }

    /** Shadow alpha at squared normalised ellipse distance [d2]: peak at the centre, a smooth fall that reaches 0 at the edge. */
    fun shadowAlpha(d2: Float): Float {
        if (d2 >= 1f) return 0f
        val k = 1f - d2
        return SHADOW_PEAK * k * k
    }

    /** ARGB pixels ([side]²) of the product shot of [photo] ([pw] × [ph]) cut by [mask]; null when the mask is empty. */
    fun compose(photo: IntArray, pw: Int, ph: Int, mask: Mask, side: Int, bg: Background, shadow: Boolean): IntArray? {
        if (pw <= 0 || ph <= 0 || side <= 0 || photo.size < pw * ph) return null
        val b = CutoutSticker.bounds(mask.alpha, mask.width, mask.height) ?: return null
        val mx = pw.toFloat() / mask.width
        val my = ph.toFloat() / mask.height
        val bx0 = b[0] * mx
        val by0 = b[1] * my
        val bw = max(1, ((b[2] - b[0]) * mx).roundToInt())
        val bh = max(1, ((b[3] - b[1]) * my).roundToInt())
        val r = place(bw, bh, side)
        val s = (r[2] - r[0]) / bw
        val pw2 = r[2] - r[0]
        val scx = (r[0] + r[2]) / 2f
        val scy = r[3]
        val rx = max(1f, SHADOW_RX * pw2)
        val ry = max(1f, min(SHADOW_RY * side, 0.5f * rx))
        val out = IntArray(side * side)
        val dst = FloatArray(4)
        for (y in 0 until side) {
            val t = if (side > 1) y / (side - 1f) else 0f
            val row = lerpArgb(bg.top, bg.bottom, t)
            val cy = y + 0.5f
            for (x in 0 until side) {
                unpack(row, dst)
                val cx = x + 0.5f
                if (shadow) {
                    val dx = (cx - scx) / rx
                    val dy = (cy - scy) / ry
                    val a = shadowAlpha(dx * dx + dy * dy)
                    if (a > 0f) over(0f, 0f, 0f, a, dst)
                }
                if (cx >= r[0] && cx < r[2] && cy >= r[1] && cy < r[3]) {
                    // Photo px under this output px, then the same spot on the mask grid.
                    val px = bx0 + (cx - r[0]) / s - 0.5f
                    val py = by0 + (cy - r[1]) / s - 0.5f
                    val a = SubjectMatte.sample(mask, (px + 0.5f) / mx - 0.5f, (py + 0.5f) / my - 0.5f) / 255f
                    if (a > 0f) {
                        val c = samplePhoto(photo, pw, ph, px, py)
                        over(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f, a, dst)
                    }
                }
                out[y * side + x] = pack(dst)
            }
        }
        return out
    }

    private fun lerpArgb(a: Long, b: Long, t: Float): Int {
        fun ch(v: Long, sh: Int) = ((v shr sh) and 255).toFloat()
        var c = 0
        for (sh in intArrayOf(24, 16, 8, 0)) c = c or ((ch(a, sh) + (ch(b, sh) - ch(a, sh)) * t).roundToInt().coerceIn(0, 255) shl sh)
        return c
    }

    private fun unpack(c: Int, d: FloatArray) {
        d[0] = ((c shr 16) and 255) / 255f
        d[1] = ((c shr 8) and 255) / 255f
        d[2] = (c and 255) / 255f
        d[3] = (c ushr 24) / 255f
    }

    private fun pack(d: FloatArray): Int {
        fun q(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)
        return (q(d[3]) shl 24) or (q(d[0]) shl 16) or (q(d[1]) shl 8) or q(d[2])
    }

    // Straight-alpha "source over" into d.
    private fun over(r: Float, g: Float, b: Float, a: Float, d: FloatArray) {
        val da = d[3] * (1f - a)
        val oa = a + da
        if (oa <= 0f) { d[0] = 0f; d[1] = 0f; d[2] = 0f; d[3] = 0f; return }
        d[0] = (r * a + d[0] * da) / oa
        d[1] = (g * a + d[1] * da) / oa
        d[2] = (b * a + d[2] * da) / oa
        d[3] = oa
    }

    // Bilinear RGB at photo pixel coordinates, edge-clamped.
    private fun samplePhoto(p: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val fx = x.coerceIn(0f, (w - 1).toFloat())
        val fy = y.coerceIn(0f, (h - 1).toFloat())
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val tx = fx - x0
        val ty = fy - y0
        var c = 0xFF shl 24
        for (sh in intArrayOf(16, 8, 0)) {
            fun at(xx: Int, yy: Int) = ((p[yy * w + xx] shr sh) and 255).toFloat()
            val top = at(x0, y0) * (1 - tx) + at(x1, y0) * tx
            val bottom = at(x0, y1) * (1 - tx) + at(x1, y1) * tx
            c = c or ((top * (1 - ty) + bottom * ty).roundToInt().coerceIn(0, 255) shl sh)
        }
        return c
    }
}
