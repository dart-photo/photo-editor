package app.lumen.editor.engine

import app.lumen.editor.engine.ai.MaskRefine
import app.lumen.editor.engine.ai.SegmenterMath
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** ID photo pixels (13 E5): the person matte and the compositor that places the person on a flat background. Pure. */
object IdPhotoRender {
    /** Feather radius as a share of the matte's short side. */
    private const val FEATHER_FRACTION = 0.0025f

    /**
     * Softens the matte edge INWARD: shrink by 2r, then two box passes of r, so the soft ramp lies entirely inside the
     * original edge and no ring of the old background survives around hair on a white plate. Never exceeds [alpha].
     */
    fun insetMatte(alpha: ByteArray, w: Int, h: Int): ByteArray {
        val r = max(1, (FEATHER_FRACTION * min(w, h)).roundToInt())
        val shrunk = MaskRefine.morph(alpha, w, h, 2 * r, grow = false)
        val f = FloatArray(shrunk.size) { (shrunk[it].toInt() and 255).toFloat() }
        val b = SegmenterMath.boxMean(SegmenterMath.boxMean(f, w, h, r), w, h, r)
        return ByteArray(alpha.size) { min(b[it].roundToInt(), alpha[it].toInt() and 255).coerceIn(0, 255).toByte() }
    }

    /**
     * The output ([outW] × [outH], opaque ARGB): each pixel centre is mapped back through [transform] (source px → output
     * px) into the source; colour is bilinear and edge-clamped, the [matte] (laid out like the source, any grid) is bilinear
     * and 0 outside the photo, and the result is the person over [background].
     */
    fun compose(
        src: IntArray, sw: Int, sh: Int,
        matte: ByteArray, mw: Int, mh: Int,
        transform: FloatArray, outW: Int, outH: Int, background: Int,
    ): IntArray {
        val inv = IdPhotoFrame.invert(transform)
        val br = (background shr 16) and 255
        val bgc = (background shr 8) and 255
        val bb = background and 255
        val out = IntArray(outW * outH)
        val kx = mw.toFloat() / sw
        val ky = mh.toFloat() / sh
        for (y in 0 until outH) {
            val oy = y + 0.5f
            for (x in 0 until outW) {
                val ox = x + 0.5f
                val sx = inv[0] * ox + inv[1] * oy + inv[2]
                val sy = inv[3] * ox + inv[4] * oy + inv[5]
                val t = sampleMatte(matte, mw, mh, sx * kx - 0.5f, sy * ky - 0.5f)
                if (t <= 0f) {
                    out[y * outW + x] = background or (0xFF shl 24)
                    continue
                }
                val c = sampleColour(src, sw, sh, sx - 0.5f, sy - 0.5f)
                fun mix(ch: Int, b: Int) = (((c shr ch) and 255) * t + b * (1f - t)).roundToInt().coerceIn(0, 255)
                out[y * outW + x] = (0xFF shl 24) or (mix(16, br) shl 16) or (mix(8, bgc) shl 8) or mix(0, bb)
            }
        }
        return out
    }

    /** Bilinear matte value 0..1 at grid position (x, y); samples outside the grid count as 0 (no person beyond the photo). */
    private fun sampleMatte(m: ByteArray, w: Int, h: Int, x: Float, y: Float): Float {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        fun at(xx: Int, yy: Int): Float = if (xx < 0 || yy < 0 || xx >= w || yy >= h) 0f else (m[yy * w + xx].toInt() and 255) / 255f
        val top = at(x0, y0) * (1f - fx) + at(x0 + 1, y0) * fx
        val bottom = at(x0, y0 + 1) * (1f - fx) + at(x0 + 1, y0 + 1) * fx
        return top * (1f - fy) + bottom * fy
    }

    /** Bilinear ARGB colour at (x, y), clamped to the edge pixels. */
    private fun sampleColour(px: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val cx = x.coerceIn(0f, (w - 1).toFloat())
        val cy = y.coerceIn(0f, (h - 1).toFloat())
        val x0 = floor(cx).toInt()
        val y0 = floor(cy).toInt()
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val fx = cx - x0
        val fy = cy - y0
        val p00 = px[y0 * w + x0]
        val p10 = px[y0 * w + x1]
        val p01 = px[y1 * w + x0]
        val p11 = px[y1 * w + x1]
        fun ch(s: Int): Int {
            val top = ((p00 shr s) and 255) * (1f - fx) + ((p10 shr s) and 255) * fx
            val bottom = ((p01 shr s) and 255) * (1f - fx) + ((p11 shr s) and 255) * fx
            return (top * (1f - fy) + bottom * fy).roundToInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
