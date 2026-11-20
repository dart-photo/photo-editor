package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Kotlin mirror of the hair block of the develop shader (same maths), for tests. */
object HairLook {
    /** True when the hair block has anything to do: a mask and a colour amount or gloss above 0. */
    fun isActive(s: EditState): Boolean {
        val h = s.hair
        fun pos(v: Float) = !v.isNaN() && v > 0f
        return h.maskId != null && (pos(h.amount) || pos(h.gloss))
    }

    /** 0 solid, 1 gradient, 2 rainbow. */
    fun modeCode(mode: String) = when (mode) { "gradient" -> 1; "rainbow" -> 2; else -> 0 }

    private val LUMA = floatArrayOf(0.2126f, 0.7152f, 0.0722f)
    private fun lum(c: FloatArray) = c[0] * LUMA[0] + c[1] * LUMA[1] + c[2] * LUMA[2]
    private fun smoothstep(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun hsv2rgb(h: Float, s: Float, v: Float): FloatArray {
        // Same closed form as the shader: per channel offset 0, 2/3, 1/3.
        fun ch(o: Float): Float {
            val x = h + o
            val f = x - kotlin.math.floor(x)
            val k = (kotlin.math.abs(f * 6f - 3f) - 1f).coerceIn(0f, 1f)
            return v * (1f + (k - 1f) * s)
        }
        return floatArrayOf(ch(0f), ch(2f / 3f), ch(1f / 3f))
    }

    /** Colour the hair should take at root -> tip position [t] (0..1). [mode] is [modeCode]. */
    fun target(mode: Int, col: FloatArray, col2: FloatArray, t: Float): FloatArray {
        if (mode >= 2) {
            val mx = maxOf(col[0], col[1], col[2])
            val mn = minOf(col[0], col[1], col[2])
            val sat = if (mx > 0f) (mx - mn) / mx else 0f
            return hsv2rgb(0.85f * t, maxOf(0.6f, sat), maxOf(0.5f, mx))
        }
        if (mode >= 1) {
            val k = smoothstep(0.15f, 0.95f, t)
            return FloatArray(3) { col[it] + (col2[it] - col[it]) * k }
        }
        return col.copyOf(3)
    }

    private fun setLum(col: FloatArray, l: Float): FloatArray {
        val d = l - lum(col)
        var c = FloatArray(3) { col[it] + d }
        val ll = lum(c)
        val n = minOf(c[0], c[1], c[2])
        val x = maxOf(c[0], c[1], c[2])
        if (n < 0f) c = FloatArray(3) { ll + (c[it] - ll) * ll / (ll - n) }
        if (x > 1f) c = FloatArray(3) { ll + (c[it] - ll) * (1f - ll) / (x - ll) }
        return c
    }

    /** Recolour with the target's hue and saturation, keeping each strand's light and shade; [amount] = coverage x slider. */
    fun recolour(c: FloatArray, target: FloatArray, meanLuma: Float, amount: Float): FloatArray {
        if (amount <= 0f) return c.copyOf(3)
        val ratio = (lum(target) / maxOf(meanLuma, 0.04f)).coerceIn(0.15f, 4f)
        val nl = (lum(c) * (1f + (ratio - 1f) * 0.85f)).coerceIn(0f, 1f)
        val r = setLum(target, nl)
        return FloatArray(3) { c[it] + (r[it] - c[it]) * amount }
    }

    /** Strand contrast and sheen against a blurred copy; [gloss] = coverage x slider. */
    fun gloss(c: FloatArray, blurred: FloatArray, gloss: Float): FloatArray {
        if (gloss <= 0f) return c.copyOf(3)
        val d = lum(c) - lum(blurred)
        val add = d * 0.8f * gloss + maxOf(d, 0f) * 1.8f * gloss
        return FloatArray(3) { (c[it] + add).coerceIn(0f, 1f) }
    }
}
