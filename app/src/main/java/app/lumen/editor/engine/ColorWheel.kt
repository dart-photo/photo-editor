package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/** Pure maths of the midtone colour wheel (01 §1.5); applyMid mirrors wheelFx in the develop shader. */
object ColorWheel {
    private const val LR = 0.2126f
    private const val LG = 0.7152f
    private const val LB = 0.0722f

    /** Bell centred at 0.5, 0 at both ends; squared so the band is narrow and pure black/white stay untouched. */
    fun midWeight(luma: Float): Float {
        val l = luma.coerceIn(0f, 1f)
        val w = 4f * l * (1f - l)
        return w * w
    }

    private fun fract(x: Float) = x - floor(x)

    // Same formula as hsv2rgb in the shader, at full saturation and value.
    private fun hueColor(hue: Float): FloatArray {
        val k = floatArrayOf(1f, 2f / 3f, 1f / 3f)
        return FloatArray(3) { i ->
            val p = abs(fract(hue + k[i]) * 6f - 3f)
            (p - 1f).coerceIn(0f, 1f)
        }
    }

    fun applyMid(r: Float, g: Float, b: Float, hue: Float, amount: Float): FloatArray {
        if (amount == 0f) return floatArrayOf(r, g, b)
        val l0 = LR * r + LG * g + LB * b
        val hc = hueColor(hue)
        val hl = LR * hc[0] + LG * hc[1] + LB * hc[2]
        val k = amount * 0.3f * midWeight(l0)
        val nr = r + (hc[0] - hl) * k
        val ng = g + (hc[1] - hl) * k
        val nb = b + (hc[2] - hl) * k
        // The offset has zero luma by construction; this restores it exactly against float error.
        val d = l0 - (LR * nr + LG * ng + LB * nb)
        return floatArrayOf((nr + d).coerceIn(0f, 1f), (ng + d).coerceIn(0f, 1f), (nb + d).coerceIn(0f, 1f))
    }

    /** x right, y up, unit radius. Angle -> hue (0 = +x, counter-clockwise), distance -> amount. */
    fun fromWheel(x: Float, y: Float): Pair<Float, Float> {
        val amount = hypot(x, y).coerceAtMost(1f)
        var h = atan2(y, x) / (2f * PI.toFloat())
        if (h < 0f) h += 1f
        return Pair(h.coerceIn(0f, 1f), amount)
    }

    fun toWheel(hue: Float, amount: Float): Pair<Float, Float> {
        val a = hue * 2.0 * PI
        return Pair((cos(a) * amount).toFloat(), (sin(a) * amount).toFloat())
    }
}
