package app.lumen.editor.engine

import kotlin.math.cbrt
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * sRGB ↔ CIE Lab in OpenCV's float convention (D65, L 0..100, a / b about ±127), as DDColor was trained with, plus the
 * colourise recombination (13 A5). Pure maths; LUTs keep a 12 MP export to a few seconds.
 */
object LabMath {
    private const val XN = 0.950456f
    private const val ZN = 1.088754f

    // sRGB 8-bit → linear.
    private val TO_LINEAR = FloatArray(256) { i ->
        val c = i / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }

    // Linear 0..1 → sRGB 0..255 (float), sampled with linear interpolation.
    private const val LUT = 4096
    private val TO_SRGB = FloatArray(LUT + 1) { i ->
        val c = i.toFloat() / LUT
        255f * (if (c <= 0.0031308f) c * 12.92f else (1.055 * c.toDouble().pow(1.0 / 2.4) - 0.055).toFloat())
    }

    private fun f(t: Float): Float = if (t > 0.008856f) cbrt(t) else 7.787f * t + 16f / 116f
    private fun fInv(t: Float): Float = if (t > 0.206893f) t * t * t else (t - 16f / 116f) / 7.787f

    /** [argb] → out[0] = L, out[1] = a, out[2] = b. */
    fun rgbToLab(argb: Int, out: FloatArray) {
        val r = TO_LINEAR[(argb shr 16) and 255]
        val g = TO_LINEAR[(argb shr 8) and 255]
        val b = TO_LINEAR[argb and 255]
        val x = (0.412453f * r + 0.357580f * g + 0.180423f * b) / XN
        val y = 0.212671f * r + 0.715160f * g + 0.072169f * b
        val z = (0.019334f * r + 0.119193f * g + 0.950227f * b) / ZN
        val fx = f(x)
        val fy = f(y)
        val fz = f(z)
        out[0] = 116f * fy - 16f
        out[1] = 500f * (fx - fy)
        out[2] = 200f * (fy - fz)
    }

    private fun toSrgb(c: Float): Int {
        val p = c.coerceIn(0f, 1f) * LUT
        val i = floor(p).toInt().coerceAtMost(LUT - 1)
        val v = TO_SRGB[i] + (TO_SRGB[i + 1] - TO_SRGB[i]) * (p - i)
        return v.roundToInt().coerceIn(0, 255)
    }

    /** Lab → opaque ARGB, out-of-gamut colours clipped per channel (as OpenCV does). */
    fun labToRgb(l: Float, a: Float, b: Float): Int {
        val fy = (l + 16f) / 116f
        val x = fInv(fy + a / 500f) * XN
        val y = fInv(fy)
        val z = fInv(fy - b / 200f) * ZN
        val r = 3.240479f * x - 1.537150f * y - 0.498535f * z
        val g = -0.969256f * x + 1.875992f * y + 0.041556f * z
        val bl = 0.055648f * x - 0.204043f * y + 1.057311f * z
        return (0xFF shl 24) or (toSrgb(r) shl 16) or (toSrgb(g) shl 8) or toSrgb(bl)
    }

    /** DDColor input: each pixel's L with a = b = 0, back to RGB 0..1, NCHW (three equal planes). */
    fun greyTensor(argb: IntArray, w: Int, h: Int): FloatArray {
        val n = w * h
        val out = FloatArray(3 * n)
        val lab = FloatArray(3)
        for (i in 0 until n) {
            rgbToLab(argb[i], lab)
            val v = ((labToRgb(lab[0], 0f, 0f) and 255) / 255f)
            out[i] = v
            out[n + i] = v
            out[2 * n + i] = v
        }
        return out
    }

    /** ab planes (a then b, w × h each) → ARGB pixels with R = a + 128, G = b + 128 (rounded, clamped), for a PNG. */
    fun encodeAb(ab: FloatArray, w: Int, h: Int): IntArray {
        val n = w * h
        return IntArray(n) { i ->
            val a = (ab[i] + 128f).roundToInt().coerceIn(0, 255)
            val b = (ab[n + i] + 128f).roundToInt().coerceIn(0, 255)
            (0xFF shl 24) or (a shl 16) or (b shl 8)
        }
    }

    fun decodeA(p: Int): Float = ((p shr 16) and 255) - 128f
    fun decodeB(p: Int): Float = ((p shr 8) and 255) - 128f

    /**
     * Colourises [px] (w × h ARGB, in place): keeps every pixel's own L and alpha, ab = lerp(own ab, map ab, [strength]) with
     * the [map] (mw × mh, [encodeAb]) sampled bilinearly at the pixel's uv — the same uv at any resolution, so preview and
     * export match. [px] may be a band of rows starting at row [y0] of a [fullH]-tall image (exports go band by band).
     */
    fun colorize(px: IntArray, w: Int, h: Int, map: IntArray, mw: Int, mh: Int, strength: Float, y0: Int = 0, fullH: Int = h) {
        val s = if (strength.isNaN()) 0f else strength.coerceIn(0f, 1f)
        if (s <= 0f || w <= 0 || h <= 0 || mw <= 0 || mh <= 0) return
        val lab = FloatArray(3)
        for (y in 0 until h) {
            val my = ((y0 + y + 0.5f) / fullH * mh - 0.5f).coerceIn(0f, mh - 1f)
            val y0 = floor(my).toInt().coerceAtMost(mh - 1)
            val y1 = (y0 + 1).coerceAtMost(mh - 1)
            val fy = my - y0
            for (x in 0 until w) {
                val mx = ((x + 0.5f) / w * mw - 0.5f).coerceIn(0f, mw - 1f)
                val x0 = floor(mx).toInt().coerceAtMost(mw - 1)
                val x1 = (x0 + 1).coerceAtMost(mw - 1)
                val fx = mx - x0
                val p00 = map[y0 * mw + x0]; val p10 = map[y0 * mw + x1]
                val p01 = map[y1 * mw + x0]; val p11 = map[y1 * mw + x1]
                val ma = (decodeA(p00) * (1 - fx) + decodeA(p10) * fx) * (1 - fy) + (decodeA(p01) * (1 - fx) + decodeA(p11) * fx) * fy
                val mb = (decodeB(p00) * (1 - fx) + decodeB(p10) * fx) * (1 - fy) + (decodeB(p01) * (1 - fx) + decodeB(p11) * fx) * fy
                val i = y * w + x
                val p = px[i]
                rgbToLab(p, lab)
                val c = labToRgb(lab[0], lab[1] + (ma - lab[1]) * s, lab[2] + (mb - lab[2]) * s)
                px[i] = (p and (0xFF shl 24)) or (c and 0xFFFFFF)
            }
        }
    }
}
