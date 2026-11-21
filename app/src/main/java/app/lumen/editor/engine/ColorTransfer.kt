package app.lumen.editor.engine

import app.lumen.editor.model.ColorMatch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Colour match to a reference photo (spec 13 A4): statistics transfer in CIE Lab (Reinhard et al.), pure maths.
 *
 * Each Lab channel of a pixel moves as v' = (v − μsrc) × clamp(σref / σsrc, 0.5, 2) + μref, then the result is mixed with
 * the original by [ColorMatch.strength]. The σ ratio is clamped so a flat photo matched to a busy one (or the reverse)
 * does not explode into posterised colour; that keeps results natural. The transfer is baked into the filter LUT
 * ([Looks.composite], before the filters), so preview and export use the same 33³ table.
 */
object ColorTransfer {
    private const val MAX_SIDE = 256
    private const val MIN_RATIO = 0.5f
    private const val MAX_RATIO = 2f
    // D65 white.
    private const val XN = 0.95047f
    private const val ZN = 1.08883f

    private fun toLinear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    private fun toGamma(c: Float): Float = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
    private fun f(t: Float): Float = if (t > 0.008856f) cbrt(t) else 7.787f * t + 16f / 116f
    private fun fInv(t: Float): Float = if (t > 0.206893f) t * t * t else (t - 16f / 116f) / 7.787f

    /** sRGB 0..1 -> (L 0..100, a, b). */
    fun rgbToLab(r: Float, g: Float, b: Float): FloatArray {
        val lr = toLinear(r.coerceIn(0f, 1f)); val lg = toLinear(g.coerceIn(0f, 1f)); val lb = toLinear(b.coerceIn(0f, 1f))
        val x = (0.4124f * lr + 0.3576f * lg + 0.1805f * lb) / XN
        val y = 0.2126f * lr + 0.7152f * lg + 0.0722f * lb
        val z = (0.0193f * lr + 0.1192f * lg + 0.9505f * lb) / ZN
        val fx = f(x); val fy = f(y); val fz = f(z)
        return floatArrayOf(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
    }

    /** (L, a, b) -> sRGB, clamped to 0..1. */
    fun labToRgb(l: Float, a: Float, b: Float): FloatArray {
        val fy = (l + 16f) / 116f
        val x = fInv(fy + a / 500f) * XN
        val y = fInv(fy)
        val z = fInv(fy - b / 200f) * ZN
        val lr = 3.2406f * x - 1.5372f * y - 0.4986f * z
        val lg = -0.9689f * x + 1.8758f * y + 0.0415f * z
        val lb = 0.0557f * x - 0.2040f * y + 1.0570f * z
        return floatArrayOf(toGamma(lr.coerceIn(0f, 1f)), toGamma(lg.coerceIn(0f, 1f)), toGamma(lb.coerceIn(0f, 1f)))
    }

    /** (mean L, a, b, std L, a, b) of ARGB [px], sampled on a grid of at most [MAX_SIDE] per side. */
    fun stats(px: IntArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(6)
        if (w <= 0 || h <= 0 || px.size < w * h) return out
        val step = max(1, max(w, h) / MAX_SIDE)
        val sum = DoubleArray(3)
        val sq = DoubleArray(3)
        var n = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = px[y * w + x]
                val lab = rgbToLab(((p shr 16) and 255) / 255f, ((p shr 8) and 255) / 255f, (p and 255) / 255f)
                for (i in 0..2) { sum[i] += lab[i]; sq[i] += lab[i].toDouble() * lab[i] }
                n++
                x += step
            }
            y += step
        }
        for (i in 0..2) {
            val m = sum[i] / n
            out[i] = m.toFloat()
            out[i + 3] = sqrt(max(0.0, sq[i] / n - m * m)).toFloat()
        }
        return out
    }

    /** True when [m] has both statistics, all finite, and a strength above 0. */
    fun isActive(m: ColorMatch?): Boolean =
        m != null && m.src.size == 6 && m.ref.size == 6 && m.strength.isFinite() && m.strength > 0f &&
            m.src.all { it.isFinite() } && m.ref.all { it.isFinite() }

    /** Transfers [rgb] (0..1, in place, returned); identity when [m] is not active. */
    fun apply(rgb: FloatArray, m: ColorMatch): FloatArray {
        if (!isActive(m)) return rgb
        val k = m.strength.coerceIn(0f, 1f)
        val lab = rgbToLab(rgb[0], rgb[1], rgb[2])
        val moved = FloatArray(3) { i ->
            val ratio = (m.ref[i + 3] / max(m.src[i + 3], 1f)).coerceIn(MIN_RATIO, MAX_RATIO)
            val v = (lab[i] - m.src[i]) * ratio + m.ref[i]
            lab[i] + (v - lab[i]) * k
        }
        val out = labToRgb(moved[0].coerceIn(0f, 100f), moved[1], moved[2])
        rgb[0] = out[0]; rgb[1] = out[1]; rgb[2] = out[2]
        return rgb
    }

    /** Cache key part for [Looks.lutKey]; null when inactive. */
    fun key(m: ColorMatch?): String? = if (!isActive(m)) null else "match:${m!!.src.joinToString(",")};${m.ref.joinToString(",")}@${m.strength.coerceIn(0f, 1f)}"

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt().toByte()

    /** The transfer alone as a [Looks] texture (N*N × N RGBA, texel (r + b*N, g)). */
    fun bake(m: ColorMatch): ByteBuffer {
        val n = Looks.N
        val buf = ByteBuffer.allocateDirect(n * n * n * 4).order(ByteOrder.nativeOrder())
        val c = FloatArray(3)
        for (g in 0 until n) for (b in 0 until n) for (r in 0 until n) {
            c[0] = r / (n - 1f); c[1] = g / (n - 1f); c[2] = b / (n - 1f)
            apply(c, m)
            buf.put(byte(c[0])); buf.put(byte(c[1])); buf.put(byte(c[2])); buf.put(255.toByte())
        }
        buf.position(0)
        return buf
    }

    /** The transfer as an Adobe .cube text (33³, red fastest), for "Trích bộ lọc" into LutStore. */
    fun toCube(m: ColorMatch, title: String): String {
        val n = Looks.N
        val sb = StringBuilder()
        sb.append("TITLE \"").append(title.replace("\"", "'").replace('\n', ' ')).append("\"\n")
        sb.append("LUT_3D_SIZE ").append(n).append('\n')
        val c = FloatArray(3)
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            c[0] = r / (n - 1f); c[1] = g / (n - 1f); c[2] = b / (n - 1f)
            apply(c, m)
            sb.append(String.format(Locale.US, "%.6f %.6f %.6f\n", c[0], c[1], c[2]))
        }
        return sb.toString()
    }
}
