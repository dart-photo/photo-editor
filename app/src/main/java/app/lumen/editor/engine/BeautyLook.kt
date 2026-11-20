package app.lumen.editor.engine

import app.lumen.editor.model.FaceEdit
import kotlin.math.abs
import kotlin.math.exp

/** Pure rules for the beauty look; the formulas here are mirrored 1:1 in the beauty block of the develop shader. */
object BeautyLook {
    // A draft from disk may hold anything; NaN would poison every uniform and mask it reaches.
    private fun fix(v: Float, lo: Float, hi: Float): Float = if (v.isNaN()) 0f else v.coerceIn(lo, hi)

    /** Repairs a FaceEdit: colour sliders and auto 0..1, tone and reshape −1..1, NaN -> 0. */
    fun clamp(e: FaceEdit): FaceEdit = e.copy(
        auto = fix(e.auto, 0f, 1f),
        smooth = fix(e.smooth, 0f, 1f),
        even = fix(e.even, 0f, 1f),
        tone = fix(e.tone, -1f, 1f),
        eyeBright = fix(e.eyeBright, 0f, 1f),
        darkCircles = fix(e.darkCircles, 0f, 1f),
        teeth = fix(e.teeth, 0f, 1f),
        wrinkles = fix(e.wrinkles, 0f, 1f),
        smileLines = fix(e.smileLines, 0f, 1f),
        mouthLines = fix(e.mouthLines, 0f, 1f),
        texture = fix(e.texture, 0f, 1f),
        slim = fix(e.slim, -1f, 1f),
        jaw = fix(e.jaw, -1f, 1f),
        chin = fix(e.chin, -1f, 1f),
        forehead = fix(e.forehead, -1f, 1f),
        eyeSize = fix(e.eyeSize, -1f, 1f),
        eyeDistance = fix(e.eyeDistance, -1f, 1f),
        nose = fix(e.nose, -1f, 1f),
        mouth = fix(e.mouth, -1f, 1f),
    )

    /** True when no edit changes colour (smooth, even, tone, eyeBright, darkCircles, teeth, lines, texture, foundation all 0); reshape does not count. */
    fun isIdentity(edits: List<FaceEdit>): Boolean = edits.all {
        val e = clamp(it)
        e.smooth == 0f && e.even == 0f && e.tone == 0f && e.eyeBright == 0f && e.darkCircles == 0f && e.teeth == 0f &&
            e.wrinkles == 0f && e.smileLines == 0f && e.mouthLines == 0f && e.texture == 0f &&
            !(e.makeup.foundation.amount > 0f)
    }

    /** Edge-preserving weight of the low-pass sample: exp(-(Δluma / 0.08)²), so real edges (eyelashes, hair) are not blurred. */
    fun smoothWeight(dLuma: Float): Float {
        val x = dLuma / 0.08f
        return exp(-x * x)
    }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Teeth whitening on one RGB pixel (0..1). Weighted to bright, low-saturation pixels so lips and gums stay put;
     * pulls the colour toward its own grey (less yellow, same luma) and then lifts lightness.
     */
    fun whitenTeeth(r: Float, g: Float, b: Float, amount: Float): FloatArray {
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        val sat = (mx - mn) / (mx + 1e-6f)
        val w = amount * smoothstep(0.4f, 0.7f, mx) * (1f - smoothstep(0.35f, 0.65f, sat))
        val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val k = 0.6f * w
        val lift = 0.25f * w
        fun f(v: Float): Float {
            val d = v + (l - v) * k
            return (d + (1f - d) * lift).coerceIn(0f, 1f)
        }
        return floatArrayOf(f(r), f(g), f(b))
    }

    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    /**
     * Crease smoothing on one RGB pixel: d = luma(mid) − luma(low) is how far the fine band sits from its surroundings;
     * a dark crease (d < 0) is lifted fully, a bright ridge (d > 0) only flattened by 30 %. Luma only, so colour stays.
     * [mid] / [low] are the blurred samples at 0.3 % / 1.2 % of the short side, [w] the line weight (maskB.a).
     */
    fun smoothLines(c: FloatArray, low: FloatArray, mid: FloatArray, w: Float): FloatArray {
        val d = luma(mid) - luma(low)
        val k = -d * (if (d < 0f) 1f else 0.3f) * w
        return floatArrayOf((c[0] + k).coerceIn(0f, 1f), (c[1] + k).coerceIn(0f, 1f), (c[2] + k).coerceIn(0f, 1f))
    }

    /** Gives back 60 % of the fine detail the smoothing took out: [c0] entered the beauty block, [fine] is its 0.25 % blur, [w] = skin × texture. */
    fun addTexture(c: FloatArray, c0: FloatArray, fine: FloatArray, w: Float): FloatArray =
        FloatArray(3) { (c[it] + (c0[it] - fine[it]) * 0.6f * w).coerceIn(0f, 1f) }
}
