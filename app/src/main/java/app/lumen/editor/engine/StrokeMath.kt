package app.lumen.editor.engine

import app.lumen.editor.model.Layer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.Stroke
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Pure stroke bookkeeping for the paint layer; free of Android types so it stays unit-testable. */
object StrokeMath {
    private const val MIN_WIDTH = 0.0002f
    private const val MAX_WIDTH = 0.1f
    private const val DEFAULT_WIDTH = 0.01f

    // NaN falls back so a corrupt draft can never reach the renderer.
    private fun fix(v: Float, lo: Float, hi: Float, fallback: Float) = if (v.isNaN()) fallback else min(hi, max(lo, v))

    /** Effective stroke width in image space so the brush keeps the same screen size when zoomed in. */
    fun widthForZoom(width: Float, zoom: Float): Float {
        val z = if (zoom.isFinite() && zoom > 1f) zoom else 1f
        return fix(width / z, MIN_WIDTH, MAX_WIDTH, DEFAULT_WIDTH)
    }

    /** Sampling step in image space so strokes stay smooth and continuous in screen pixels at any zoom. */
    fun minDistForZoom(zoom: Float, baseMinDist: Float = 0.0015f): Float {
        val z = if (zoom.isFinite() && zoom > 1f) zoom else 1f
        return (baseMinDist / z).coerceAtLeast(0.0001f)
    }

    fun clamp(s: Stroke): Stroke {
        val pts = ArrayList<Float>(s.points.size)
        var i = 0
        // Pairs are dropped together so x and y never fall out of step.
        while (i + 1 < s.points.size) {
            val x = s.points[i]
            val y = s.points[i + 1]
            if (!x.isNaN() && !y.isNaN()) {
                pts.add(fix(x, 0f, 1f, 0f))
                pts.add(fix(y, 0f, 1f, 0f))
            }
            i += 2
        }
        return s.copy(width = fix(s.width, MIN_WIDTH, MAX_WIDTH, DEFAULT_WIDTH), opacity = fix(s.opacity, 0f, 1f, 1f), points = pts)
    }

    /** Appends a clamped point into a mutable buffer if at least [minDist] from the last point (O(1) amortized). */
    fun appendTo(points: MutableList<Float>, x: Float, y: Float, minDist: Float = 0.0015f): Boolean {
        if (x.isNaN() || y.isNaN()) return false
        val nx = fix(x, 0f, 1f, 0f)
        val ny = fix(y, 0f, 1f, 0f)
        val n = points.size
        if (n >= 2) {
            val dx = nx - points[n - 2]
            val dy = ny - points[n - 1]
            if (dx * dx + dy * dy < minDist * minDist) return false
        }
        points.add(nx)
        points.add(ny)
        return true
    }

    fun append(s: Stroke, x: Float, y: Float, minDist: Float = 0.002f): Stroke {
        val buf = s.points.toMutableList()
        if (!appendTo(buf, x, y, minDist)) return s
        return s.copy(points = buf)
    }

    fun simplify(s: Stroke, maxPoints: Int = 400): Stroke {
        val count = s.points.size / 2
        val keep = max(2, maxPoints)
        if (count <= keep) return s
        val out = ArrayList<Float>(keep * 2)
        for (k in 0 until keep) {
            val src = (k.toLong() * (count - 1) / (keep - 1)).toInt()
            out.add(s.points[src * 2])
            out.add(s.points[src * 2 + 1])
        }
        return s.copy(points = out)
    }

    fun addStroke(layers: List<Layer>, stroke: Stroke, newId: () -> String): List<Layer> {
        val clean = clamp(stroke)
        if (clean.points.isEmpty()) return layers
        val top = layers.lastOrNull()
        if (top is PaintLayer) return layers.dropLast(1) + top.copy(strokes = top.strokes + clean)
        return layers + PaintLayer(id = newId(), strokes = listOf(clean))
    }

    fun undoLastStroke(layers: List<Layer>): List<Layer> {
        val idx = layers.indexOfLast { it is PaintLayer }
        if (idx < 0) return layers
        val layer = layers[idx] as PaintLayer
        val rest = layer.strokes.dropLast(1)
        val out = layers.toMutableList()
        if (rest.isEmpty()) out.removeAt(idx) else out[idx] = layer.copy(strokes = rest)
        return out
    }

    /** True when every point sits on the first one, so a stroked path would draw nothing. */
    fun isDot(s: Stroke): Boolean {
        val n = s.points.size
        if (n < 2) return false
        for (i in 2 until n - 1 step 2) {
            if (abs(s.points[i] - s.points[0]) > 1e-6f || abs(s.points[i + 1] - s.points[1]) > 1e-6f) return false
        }
        return true
    }
}
