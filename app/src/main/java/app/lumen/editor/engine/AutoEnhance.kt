package app.lumen.editor.engine

import app.lumen.editor.model.Adjustments
import kotlin.math.max
import kotlin.math.min

/** One-tap analysis of an image into a starting set of adjustments; pure Kotlin so it runs in JVM tests. */
object AutoEnhance {
    private const val MAX_SIDE = 256

    fun analyze(pixels: IntArray, width: Int, height: Int): Adjustments {
        if (width <= 0 || height <= 0 || pixels.size < width.toLong() * height) return Adjustments()
        // Sub-sample with a stride so big previews stay cheap.
        val step = max(1, max(width, height) / MAX_SIDE)
        val lumaHist = IntArray(256)
        var count = 0
        var dark = 0
        var bright = 0
        var satSum = 0.0
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var gwCount = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val p = pixels[y * width + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
                lumaHist[(luma * 255f + 0.5f).toInt().coerceIn(0, 255)]++
                count++
                if (luma < 0.2f) dark++
                if (luma > 0.8f) bright++
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val sat = if (mx == 0) 0f else (mx - mn) / mx.toFloat()
                satSum += sat
                // Gray-world ignores saturated and clipped pixels, which would bias the cast estimate.
                if (sat <= 0.6f && luma in 0.1f..0.9f) {
                    rSum += r; gSum += g; bSum += b; gwCount++
                }
                x += step
            }
            y += step
        }
        if (count == 0) return Adjustments()

        fun percentile(q: Float): Float {
            val target = q * count
            var acc = 0
            for (i in 0..255) {
                acc += lumaHist[i]
                if (acc >= target) return i / 255f
            }
            return 1f
        }

        val low = percentile(0.005f)
        val high = percentile(0.995f)
        val median = percentile(0.5f)

        val blacks = (-low * 2f).coerceIn(-1f, 0f)
        val whites = ((1f - high) * 2f).coerceIn(0f, 1f)
        val exposure = ((0.45f - median) * 2f).coerceIn(-0.5f, 0.5f)
        val backlit = dark > 0.25f * count && bright > 0.10f * count

        var temperature = 0f
        var tint = 0f
        if (gwCount > 0) {
            val r = rSum / gwCount
            val g = gSum / gwCount
            val b = bSum / gwCount
            temperature = ((b - r) / 255.0 * 2.0).toFloat().coerceIn(-0.5f, 0.5f)
            tint = (((r + b) / 2.0 - g) / 255.0 * 2.0).toFloat().coerceIn(-0.5f, 0.5f)
        }
        val vibrance = if (satSum / count < 0.25) 0.15f else 0f

        return Adjustments(
            exposure = fin(exposure), whites = fin(whites), blacks = fin(blacks),
            shadows = if (backlit) 0.4f else 0f, highlights = if (backlit) -0.3f else 0f,
            temperature = fin(temperature), tint = fin(tint), vibrance = vibrance,
        )
    }

    fun merge(current: Adjustments, auto: Adjustments): Adjustments = current.copy(
        exposure = auto.exposure, whites = auto.whites, blacks = auto.blacks,
        shadows = auto.shadows, highlights = auto.highlights,
        temperature = auto.temperature, tint = auto.tint, vibrance = auto.vibrance,
    )

    private fun fin(v: Float) = if (v.isFinite()) v.coerceIn(-1f, 1f) else 0f
}
