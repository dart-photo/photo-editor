package app.lumen.editor.engine

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * Local tone mapping (spec 13 A2), mirrored by the local tone block of Shaders.DEVELOP (keep in sync).
 *
 * The "base" is an edge-aware blur of the toned luma: a 3×3 cross-bilateral over a coarse mip level, each tap weighted by
 * its similarity to a fine-mip centre ([bilateral], σ = [SIGMA]), so the bright side of an edge never lifts or dims the dark
 * side (no halos). The pixel is multiplied by [gain] of its base: a log curve lifts dark neighbourhoods, leaves bright ones
 * alone, and multiplying (instead of replacing) keeps local detail, which gives the HDR look.
 */
object LocalTone {
    const val SIGMA = 0.1f
    /** Curve steepness at amount 1: f(b) = ln(1 + k b) / ln(1 + k). */
    const val K = 12f
    /** The gain never exceeds 1 + [CAP] × amount, so near-black noise is not blown up. */
    const val CAP = 3f

    /** Multiplier for a pixel whose base luma is [base] (0..1) at [amount] 0..1; ≥ 1, 1 at base 1 or amount 0. */
    fun gain(base: Float, amount: Float): Float {
        val a = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
        if (a <= 0f) return 1f
        val k = K * a
        // Floor: f(b) / b tends to k / ln(1 + k) at 0, not to 0.
        val b = base.coerceIn(1e-3f, 1f)
        val f = ln(1f + k * b) / ln(1f + k)
        return (f / b).coerceIn(1f, 1f + CAP * a)
    }

    /** Edge-aware mean of [taps] (luma) around a pixel whose fine luma is [centre]. */
    fun bilateral(centre: Float, taps: FloatArray): Float {
        var sum = 0f
        var wsum = 0f
        for (t in taps) {
            val d = t - centre
            val w = exp(-d * d / (2f * SIGMA * SIGMA))
            sum += w * t
            wsum += w
        }
        return if (wsum > 0f) min(1f, sum / wsum) else centre
    }
}
