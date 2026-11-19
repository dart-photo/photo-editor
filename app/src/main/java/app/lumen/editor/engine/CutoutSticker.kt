package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure pixel work for "Thành sticker": crop the photo to the subject and apply the mask as alpha. */
object CutoutSticker {
    private const val EDGE = 8

    /** Bounding box (x0, y0, x1, y1 exclusive) of alpha > 8 in [alpha] (w×h); null when empty. */
    fun bounds(alpha: ByteArray, w: Int, h: Int): IntArray? {
        var x0 = w
        var y0 = h
        var x1 = -1
        var y1 = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((alpha[row + x].toInt() and 0xFF) > EDGE) {
                    if (x < x0) x0 = x
                    if (x > x1) x1 = x
                    if (y < y0) y0 = y
                    if (y > y1) y1 = y
                }
            }
        }
        return if (x1 < 0) null else intArrayOf(x0, y0, x1 + 1, y1 + 1)
    }

    /** ARGB pixels of the photo cut to the box with alpha from the mask sampled bilinearly at photo resolution; a small transparent margin (2 % of the box). */
    fun cut(photo: IntArray, pw: Int, ph: Int, mask: Mask): Pair<IntArray, IntArray>? {
        if (pw <= 0 || ph <= 0 || photo.size < pw * ph) return null
        val b = bounds(mask.alpha, mask.width, mask.height) ?: return null
        val sx = pw.toFloat() / mask.width
        val sy = ph.toFloat() / mask.height
        // Mask box -> photo box; clamped because rounding can push the edge one pixel out.
        val bx0 = floor(b[0] * sx).toInt().coerceIn(0, pw - 1)
        val by0 = floor(b[1] * sy).toInt().coerceIn(0, ph - 1)
        val bx1 = max(bx0 + 1, min(pw, (b[2] * sx).roundToInt()))
        val by1 = max(by0 + 1, min(ph, (b[3] * sy).roundToInt()))
        val bw = bx1 - bx0
        val bh = by1 - by0
        // One margin for both axes so the sticker never looks cropped at the subject's edge.
        val margin = max(1, (0.02f * max(bw, bh)).roundToInt())
        val ow = bw + 2 * margin
        val oh = bh + 2 * margin
        val out = IntArray(ow * oh)
        for (oy in 0 until oh) {
            val py = by0 - margin + oy
            if (py < 0 || py >= ph) continue
            for (ox in 0 until ow) {
                val px = bx0 - margin + ox
                if (px < 0 || px >= pw) continue
                val a = sampleAlpha(mask, (px + 0.5f) / sx - 0.5f, (py + 0.5f) / sy - 0.5f)
                if (a == 0) continue
                out[oy * ow + ox] = (a shl 24) or (photo[py * pw + px] and 0xFFFFFF)
            }
        }
        return out to intArrayOf(ow, oh)
    }

    // Bilinear sample at mask pixel coordinates, edge-clamped.
    private fun sampleAlpha(m: Mask, x: Float, y: Float): Int {
        val fx = x.coerceIn(0f, (m.width - 1).toFloat())
        val fy = y.coerceIn(0f, (m.height - 1).toFloat())
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = min(x0 + 1, m.width - 1)
        val y1 = min(y0 + 1, m.height - 1)
        val tx = fx - x0
        val ty = fy - y0
        fun at(xx: Int, yy: Int) = (m.alpha[yy * m.width + xx].toInt() and 0xFF).toFloat()
        val top = at(x0, y0) * (1 - tx) + at(x1, y0) * tx
        val bottom = at(x0, y1) * (1 - tx) + at(x1, y1) * tx
        return (top * (1 - ty) + bottom * ty).roundToInt().coerceIn(0, 255)
    }
}
