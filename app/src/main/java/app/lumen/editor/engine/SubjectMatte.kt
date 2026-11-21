package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.CropState
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Sau chủ thể" (13 C4): the cutout mask (SOURCE uv) laid out on the OUTPUT image, where layers live. LayerRenderer cuts it
 * out of a layer with DST_OUT, so the layer looks behind the person.
 */
object SubjectMatte {
    const val MAX_SIDE = 1024

    /** Grid for an output of [outW] × [outH]: same aspect, long side at most [maxSide], never below 1 px. */
    fun gridSize(outW: Int, outH: Int, maxSide: Int = MAX_SIDE): Pair<Int, Int> {
        if (outW <= 0 || outH <= 0) return 1 to 1
        val k = min(1f, maxSide.toFloat() / max(outW, outH))
        return max(1, (outW * k).roundToInt()) to max(1, (outH * k).roundToInt())
    }

    /** Mask value -> matte: zero up to the 50 % line, full at 255, so the soft edge lies inside the subject (no halo). */
    fun inward(a: Int): Int = ((a - 128) * 255f / 127f).roundToInt().coerceIn(0, 255)

    /** Matte on a [gw] × [gh] OUTPUT grid for a source of [srcW] × [srcH] seen through [crop]; outside the source = 0. */
    fun toOutput(mask: Mask, srcW: Int, srcH: Int, crop: CropState, gw: Int, gh: Int): ByteArray {
        val out = ByteArray(gw * gh)
        if (srcW <= 0 || srcH <= 0) return out
        for (y in 0 until gh) {
            val oy = (y + 0.5f) / gh
            for (x in 0 until gw) {
                val (u, v) = Geometry.outputToSource((x + 0.5f) / gw, oy, srcW, srcH, crop)
                if (!(u in 0f..1f && v in 0f..1f)) continue
                out[y * gw + x] = inward(sample(mask, u * mask.width - 0.5f, v * mask.height - 0.5f)).toByte()
            }
        }
        return out
    }

    // Bilinear, edge-clamped, at mask pixel coordinates.
    internal fun sample(m: Mask, x: Float, y: Float): Int {
        val fx = x.coerceIn(0f, (m.width - 1).toFloat())
        val fy = y.coerceIn(0f, (m.height - 1).toFloat())
        val x0 = floor(fx).toInt()
        val y0 = floor(fy).toInt()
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
