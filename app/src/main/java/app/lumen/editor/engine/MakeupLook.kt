package app.lumen.editor.engine

import app.lumen.editor.model.EditState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Kotlin mirror of the makeup block of the develop shader (same maths), for tests; colours are rgb 0..1. */
object MakeupLook {
    private val LUMA = floatArrayOf(0.2126f, 0.7152f, 0.0722f)

    fun luma(c: FloatArray) = c[0] * LUMA[0] + c[1] * LUMA[1] + c[2] * LUMA[2]

    /** True when the state has any makeup to draw (per-face makeup or pen strokes). */
    fun isActive(s: EditState): Boolean =
        s.makeup.strokes.any { it.pen != "eraser" && it.points.size >= 2 } || s.face.edits.any { !BeautyLook.visibleMakeup(it).isEmpty() }

    /** Colour [col] with luma [l], out-of-gamut values pulled back toward the grey of the same luma (W3C SetLum + ClipColor). */
    fun setLum(col: FloatArray, l: Float): FloatArray {
        val d = l - luma(col)
        val c = floatArrayOf(col[0] + d, col[1] + d, col[2] + d)
        val ll = luma(c)
        val n = min(c[0], min(c[1], c[2]))
        val x = max(c[0], max(c[1], c[2]))
        for (i in 0..2) {
            if (n < 0f) c[i] = ll + (c[i] - ll) * ll / (ll - n)
            if (x > 1f) c[i] = ll + (c[i] - ll) * (1f - ll) / (x - ll)
        }
        return c
    }

    /**
     * Tint: hue and saturation of [col]; the pixel keeps its own light and shade, scaled by how light the colour is
     * (a deep red darkens, a pale pink lightens a little). Mixed in by [a].
     */
    fun tint(c: FloatArray, col: FloatArray, a: Float): FloatArray {
        val l = luma(c)
        val target = (l * (0.25f + 1.5f * luma(col)).coerceIn(0.3f, 1.15f)).coerceIn(0f, 1f)
        val t = setLum(col, target)
        return FloatArray(3) { c[it] + (t[it] - c[it]) * a }
    }

    /** W3C soft light of source [s] over backdrop [b], mixed in by [a]. */
    fun softLight(b: FloatArray, s: FloatArray, a: Float): FloatArray = FloatArray(3) { i ->
        val bb = b[i]
        val ss = s[i]
        val r = if (ss <= 0.5f) {
            bb - (1f - 2f * ss) * bb * (1f - bb)
        } else {
            val d = if (bb <= 0.25f) ((16f * bb - 12f) * bb + 4f) * bb else sqrt(bb)
            bb + (2f * ss - 1f) * (d - bb)
        }
        bb + (r - bb) * a
    }

    /** Premultiplied [o] (rgba) over [c]. */
    fun over(c: FloatArray, o: FloatArray): FloatArray = FloatArray(3) { o[it] + c[it] * (1f - o[3]) }
}
