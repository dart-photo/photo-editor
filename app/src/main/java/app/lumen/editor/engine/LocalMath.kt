package app.lumen.editor.engine

import app.lumen.editor.model.LocalPoint
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Pure helpers for local adjustment points and colour picking. */
object LocalMath {

    private fun fix(v: Float, lo: Float, hi: Float, fallback: Float): Float =
        if (v.isNaN()) fallback else v.coerceIn(lo, hi)

    // Drafts and gestures can hand in out-of-range or NaN values; the shader assumes sane ones.
    fun clamp(p: LocalPoint): LocalPoint = p.copy(
        x = fix(p.x, 0f, 1f, 0.5f),
        y = fix(p.y, 0f, 1f, 0.5f),
        radius = fix(p.radius, 0.05f, 1f, 0.25f),
        exposure = fix(p.exposure, -1f, 1f, 0f),
        contrast = fix(p.contrast, -1f, 1f, 0f),
        saturation = fix(p.saturation, -1f, 1f, 0f),
        temperature = fix(p.temperature, -1f, 1f, 0f),
    )

    fun add(points: List<LocalPoint>, x: Float, y: Float): List<LocalPoint> =
        if (points.size >= LocalPoint.MAX) points else points + clamp(LocalPoint(x = x, y = y))

    fun nearest(points: List<LocalPoint>, x: Float, y: Float, maxDist: Float): Int? {
        var best: Int? = null
        var bestD = maxDist
        points.forEachIndexed { i, p ->
            val d = hypot(p.x - x, p.y - y)
            if (d <= bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    /** Hue 0..1 of an ARGB colour; pure Kotlin so unit tests do not need Android. */
    fun hueOf(argb: Int): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val d = mx - min(r, min(g, b))
        if (d <= 0f) return 0f
        val h = when (mx) {
            r -> ((g - b) / d).mod(6f)
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        }
        return h / 6f
    }
}
