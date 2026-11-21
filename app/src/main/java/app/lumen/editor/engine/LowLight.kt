package app.lumen.editor.engine

import app.lumen.editor.model.Adjustments
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One-tap low-light / auto-HDR / backlight fix (spec 13 A2): reads the photo's luma histogram and suggests values for the
 * existing sliders plus local tone, so the result stays editable and the shader renders preview and export alike.
 *
 * - need = 1 when the median luma is ≤ 0.12, 0 when it is ≥ 0.45 (smoothstep between).
 * - localTone = 0.25 + 0.6 × need, shadows = 0.1 + 0.25 × need: dark photos get a strong lift, good ones a touch.
 * - more than 2 % clipped (luma > 0.95), e.g. a backlit sky: highlights = −min(0.5, 0.15 + clipped fraction).
 * - denoise = 1 (Thấp): lifting shadows lifts their noise too.
 */
object LowLight {
    data class Fix(val localTone: Float, val shadows: Float, val highlights: Float, val denoise: Int)

    private const val MAX_SIDE = 256

    fun suggest(px: IntArray, w: Int, h: Int): Fix {
        if (w <= 0 || h <= 0 || px.size < w * h) return Fix(0f, 0f, 0f, 0)
        val step = max(1, max(w, h) / MAX_SIDE)
        val hist = IntArray(256)
        var n = 0
        var clipped = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = px[y * w + x]
                val l = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
                hist[(l * 255f).roundToInt().coerceIn(0, 255)]++
                if (l > 0.95f) clipped++
                n++
                x += step
            }
            y += step
        }
        var acc = 0
        var median = 0
        while (median < 255 && acc + hist[median] < (n + 1) / 2) acc += hist[median++]
        val t = ((0.45f - median / 255f) / (0.45f - 0.12f)).coerceIn(0f, 1f)
        val need = t * t * (3f - 2f * t)
        val clip = clipped.toFloat() / n
        return Fix(
            localTone = 0.25f + 0.6f * need,
            shadows = 0.1f + 0.25f * need,
            highlights = if (clip > 0.02f) -minOf(0.5f, 0.15f + clip) else 0f,
            denoise = 1,
        )
    }

    /** Writes the fix into [current]; other sliders are kept and a stronger denoise level the user chose stays. */
    fun merge(current: Adjustments, fix: Fix): Adjustments = current.copy(
        localTone = fix.localTone,
        shadows = fix.shadows,
        highlights = fix.highlights,
        denoise = max(current.denoise, fix.denoise),
    )
}
