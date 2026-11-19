package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Pure geometry for shape layers, blend names and the tiled watermark grid; free of Android types. */
object ShapeMath {
    val SHAPES = listOf("rect", "ellipse", "star", "heart", "arrow", "line")
    val BLENDS = listOf("normal", "multiply", "screen", "overlay", "softlight", "darken", "lighten")

    private const val MAX_TILES = 400
    private const val DEFAULT_GAP = 0.15f
    // Grid reaches a little past the frame so a rotated or wide block still covers the edges.
    private const val MARGIN = 0.1f

    /** Old drafts may carry a name this build does not know; fall back so they still render. */
    fun blendOrNormal(name: String): String = if (name in BLENDS) name else "normal"

    private val RECT = floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f)
    private val LINE = floatArrayOf(-0.5f, -0.01f, 0.5f, -0.01f, 0.5f, 0.01f, -0.5f, 0.01f)
    private val ARROW = floatArrayOf(
        -0.5f, -0.15f, 0.1f, -0.15f, 0.1f, -0.5f, 0.5f, 0f, 0.1f, 0.5f, 0.1f, 0.15f, -0.5f, 0.15f,
    )
    private val STAR: FloatArray by lazy {
        val out = FloatArray(20)
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 0.5 else 0.2
            // Start at the top so the star stands upright.
            val a = -PI / 2 + i * PI / 5
            out[i * 2] = (r * cos(a)).toFloat().coerceIn(-0.5f, 0.5f)
            out[i * 2 + 1] = (r * sin(a)).toFloat().coerceIn(-0.5f, 0.5f)
        }
        out
    }
    private val HEART: FloatArray by lazy {
        val n = 32
        val xs = DoubleArray(n)
        val ys = DoubleArray(n)
        for (i in 0 until n) {
            val t = 2 * PI * i / n
            val s = sin(t)
            xs[i] = 16 * s * s * s
            ys[i] = -(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t))
        }
        // Fit the curve into the unit box, keeping its proportions.
        val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
        val span = max(maxX - minX, maxY - minY)
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            out[i * 2] = ((xs[i] - (minX + maxX) / 2) / span).toFloat().coerceIn(-0.5f, 0.5f)
            out[i * 2 + 1] = ((ys[i] - (minY + maxY) / 2) / span).toFloat().coerceIn(-0.5f, 0.5f)
        }
        out
    }

    /** Closed outline in a unit box (-0.5..0.5 on both axes) as x0,y0,x1,y1…; "ellipse" and "rect" return 4 corner points. */
    fun outline(shape: String): FloatArray = when (shape) {
        "star" -> STAR.copyOf()
        "heart" -> HEART.copyOf()
        "arrow" -> ARROW.copyOf()
        "line" -> LINE.copyOf()
        // Drafts from a newer build may name a sticker we lack; rect keeps them drawable.
        else -> (if (shape.startsWith("sticker:")) StickerPack.byId(shape.removePrefix("sticker:"))?.outline?.copyOf() else null) ?: RECT.copyOf()
    }

    /** Centres (x, y in 0..1) of a staggered watermark grid covering the output; always contains at least one point. */
    fun tileCentres(gap: Float, aspect: Float): List<Pair<Float, Float>> {
        var g = if (gap.isNaN() || gap <= 0f) DEFAULT_GAP else gap.coerceIn(0.02f, 2f)
        val a = if (aspect.isNaN() || aspect <= 0f) 1f else aspect.coerceIn(0.1f, 10f)
        var result = build(g, a)
        // A tiny gap could mean thousands of repeats; widen it until the count is sane.
        while (result.size > MAX_TILES) {
            g *= 1.15f
            result = build(g, a)
        }
        return result
    }

    private fun build(gap: Float, aspect: Float): List<Pair<Float, Float>> {
        // Gap is relative to the short side, so convert to each axis' own unit.
        val stepX = if (aspect >= 1f) gap / aspect else gap
        val stepY = if (aspect >= 1f) gap else gap * aspect
        val out = ArrayList<Pair<Float, Float>>()
        var row = 0
        var y = 0f
        while (y <= 1f + MARGIN) {
            var x = if (row % 2 == 1) stepX / 2f else 0f
            while (x <= 1f + MARGIN) {
                out.add(x to y)
                x += stepX
            }
            row++
            y += stepY
        }
        if (out.isEmpty()) out.add(0.5f to 0.5f)
        return out
    }
}
