package app.lumen.editor.engine

import app.lumen.editor.model.FrameState
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure geometry for the single-photo frame: canvas size and where the image sits on it. */
object FrameMath {
    const val MAX_SIDE = 8192

    private val BACKGROUNDS = setOf("color", "gradient", "blur")

    data class Layout(val canvasW: Int, val canvasH: Int, val left: Int, val top: Int, val imageW: Int, val imageH: Int)

    private fun safe(v: Float, lo: Float, hi: Float, fallback: Float): Float =
        if (v.isNaN()) fallback else v.coerceIn(lo, hi)

    fun clamp(f: FrameState): FrameState {
        // One zero side makes the ratio meaningless, so both fall back to "same as the image".
        val ratioOk = f.aspectW > 0 && f.aspectH > 0
        return f.copy(
            aspectW = if (ratioOk) f.aspectW else 0,
            aspectH = if (ratioOk) f.aspectH else 0,
            padding = safe(f.padding, 0f, 0.3f, 0.05f),
            cornerRadius = safe(f.cornerRadius, 0f, 0.2f, 0f),
            background = if (f.background in BACKGROUNDS) f.background else "color",
        )
    }

    /** Canvas and image placement: the image keeps its aspect, is centred, and is inset by the padding. */
    fun layout(imageW: Int, imageH: Int, f: FrameState): Layout {
        val c = clamp(f)
        val iw = max(imageW, 1)
        val ih = max(imageH, 1)
        val p = c.padding.toDouble()
        var w: Int
        var h: Int
        if (c.aspectW > 0 && c.aspectH > 0) {
            val r = c.aspectW.toDouble() / c.aspectH
            // Smallest side S so that the image plus margins (p x short side) fits a canvas of ratio r.
            val s = if (r >= 1.0) {
                max(iw / (r - 2 * p), ih / (1 - 2 * p))
            } else {
                max(iw / (1 - 2 * p), ih / (1 / r - 2 * p))
            }
            val side = ceil(s).coerceAtLeast(1.0)
            if (r >= 1.0) {
                h = side.toInt()
                w = ceil(side * r).toInt()
            } else {
                w = side.toInt()
                h = ceil(side / r).toInt()
            }
            w = max(w, iw)
            h = max(h, ih)
        } else {
            // Canvas follows the image; margin is an integer so both axes grow by the same pixels.
            val shortSide = min(iw, ih)
            val m = (p * shortSide / (1 - 2 * p)).roundToInt()
            w = iw + 2 * m
            h = ih + 2 * m
        }
        val k = min(1.0, MAX_SIDE.toDouble() / max(w, h))
        val cw = max(1, (w * k).roundToInt())
        val ch = max(1, (h * k).roundToInt())
        val dw = if (k < 1.0) (iw * k).roundToInt().coerceIn(1, cw) else min(iw, cw)
        val dh = if (k < 1.0) (ih * k).roundToInt().coerceIn(1, ch) else min(ih, ch)
        return Layout(cw, ch, (cw - dw) / 2, (ch - dh) / 2, dw, dh)
    }
}
