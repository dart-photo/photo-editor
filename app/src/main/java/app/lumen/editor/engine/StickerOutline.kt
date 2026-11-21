package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Sticker outline (13 D3): a band of a given width around the alpha edge of an image layer, from a distance field. */
object StickerOutline {
    /** The outline is computed on the layer image shrunk to this long side, then drawn scaled like the image. */
    const val MAX_SIDE = 512

    /** Coverage 0..255 on a grid of the image plus [pad] px on every side. */
    class Outline(val width: Int, val height: Int, val pad: Int, val alpha: ByteArray)

    fun gridScale(w: Int, h: Int, maxSide: Int = MAX_SIDE): Float = if (w <= 0 || h <= 0) 1f else min(1f, maxSide.toFloat() / max(w, h))

    /**
     * Outline of [alpha] ([w] × [h]) for a width of [widthFrac] × the long side; null when there is nothing to draw.
     * Coverage = clamp(width + 0.5 − d, 0, 1), d = distance to the nearest pixel at alpha ≥ 128: the band is full under
     * the sticker's own soft edge (no gap) and its 1 px ramp ends at the nominal width (feathered inward, no halo).
     */
    fun alpha(alpha: ByteArray, w: Int, h: Int, widthFrac: Float): Outline? {
        if (w <= 0 || h <= 0 || alpha.size < w * h || !(widthFrac > 0f)) return null
        val widthPx = widthFrac * max(w, h)
        if (widthPx < 0.5f) return null
        val pad = ceil(widthPx + 0.5f).toInt() + 1
        val pw = w + 2 * pad
        val ph = h + 2 * pad
        val padded = ByteArray(pw * ph)
        for (y in 0 until h) System.arraycopy(alpha, y * w, padded, (y + pad) * pw + pad, w)
        // Range just past the band, so the 255 steps of the field resolve it finely.
        val range = widthPx + 2f
        val dist = CutoutDistance.outside(Mask(pw, ph, padded), range / min(pw, ph))
        val out = ByteArray(pw * ph)
        for (i in out.indices) {
            val d = (dist[i].toInt() and 255) / 255f * range
            out[i] = ((widthPx + 0.5f - d).coerceIn(0f, 1f) * 255f).roundToInt().toByte()
        }
        return Outline(pw, ph, pad, out)
    }
}
