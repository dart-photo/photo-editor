package app.lumen.editor.engine

import app.lumen.editor.engine.ai.SegmenterMath
import kotlin.math.abs
import kotlin.math.max

/** Body-skin smoothing (13 B13 "mờ vết" on the body): weight from the Multiclass Selfie body-skin mask + edge-aware blur. */
object BodySkinMath {
    /** Luma steps (0..255) where the smoothing starts / stops backing off: larger differences are edges, kept. */
    private const val EDGE_LO = 10f
    private const val EDGE_HI = 40f

    /**
     * w × h weight 0..1 from [mask] (> 127 = skin): eroded by [feather] px, then box-blurred by the same radius, so it reaches
     * 1 inside and fades to 0 exactly at the mask edge — never outside it (no halo on clothes or background).
     */
    fun weight(mask: ByteArray, w: Int, h: Int, feather: Int): FloatArray {
        val r = max(1, feather)
        val inside = FloatArray(w * h) { if ((mask[it].toInt() and 255) > 127) 1f else 0f }
        // Erosion = 1 − dilation of the complement.
        val outside = ByteArray(w * h) { if (inside[it] == 0f) 1 else 0 }
        val grown = RepairMath.dilate(outside, w, h, r)
        val eroded = FloatArray(w * h) { if (grown[it].toInt() != 0) 0f else 1f }
        val soft = SegmenterMath.boxMean(eroded, w, h, r)
        for (i in soft.indices) if (inside[i] == 0f) soft[i] = 0f
        return soft
    }

    private fun luma(p: Int) = 0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)

    /**
     * Smooths [px] (w × h ARGB, in place) toward a box blur of [radius] where [weight] > 0, scaled by [amount] and backed off
     * where the pixel differs strongly from the blur (an edge or a fold, not texture). Returns how many pixels changed.
     */
    fun smooth(px: IntArray, w: Int, h: Int, weight: FloatArray, amount: Float, radius: Int): Int {
        val a = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
        if (a <= 0f) return 0
        val blur = RetouchMath.boxBlur(px, w, h, max(1, radius))
        var changed = 0
        for (i in px.indices) {
            val wt = weight[i]
            if (wt <= 0f) continue
            val p = px[i]
            val q = blur[i]
            val d = abs(luma(p) - luma(q))
            val t = ((d - EDGE_LO) / (EDGE_HI - EDGE_LO)).coerceIn(0f, 1f)
            val k = wt * a * (1f - t * t * (3f - 2f * t))
            if (k <= 0f) continue
            fun mix(s: Int): Int {
                val u = (p shr s) and 255
                val v = (q shr s) and 255
                return (u + (v - u) * k + 0.5f).toInt().coerceIn(0, 255)
            }
            val out = (p and (0xFF shl 24)) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
            if (out != p) { px[i] = out; changed++ }
        }
        return changed
    }
}
