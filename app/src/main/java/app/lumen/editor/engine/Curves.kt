package app.lumen.editor.engine

import app.lumen.editor.model.CurvePoint
import app.lumen.editor.model.CurvesState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.sqrt

object Curves {

    /**
     * Monotone cubic (Fritsch–Carlson) interpolation through [points]: smooth like a
     * photo-editor curve, and never overshoots between points.
     */
    fun evaluator(points: List<CurvePoint>): (Float) -> Float {
        val p = points.sortedBy { it.x }
        val n = p.size
        if (n < 2) return { it }
        val xs = FloatArray(n) { p[it].x }
        val ys = FloatArray(n) { p[it].y }
        val d = FloatArray(n - 1) { i ->
            val dx = xs[i + 1] - xs[i]
            if (dx < 1e-6f) 0f else (ys[i + 1] - ys[i]) / dx
        }
        val m = FloatArray(n)
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) m[i] = if (d[i - 1] * d[i] <= 0f) 0f else (d[i - 1] + d[i]) / 2f
        for (i in 0 until n - 1) {
            if (d[i] == 0f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val a = m[i] / d[i]
                val b = m[i + 1] / d[i]
                val s = a * a + b * b
                if (s > 9f) {
                    val t = 3f / sqrt(s)
                    m[i] = t * a * d[i]
                    m[i + 1] = t * b * d[i]
                }
            }
        }
        return fn@{ x ->
            if (x <= xs[0]) return@fn ys[0]
            if (x >= xs[n - 1]) return@fn ys[n - 1]
            var i = 0
            while (i < n - 2 && x > xs[i + 1]) i++
            val h = xs[i + 1] - xs[i]
            if (h < 1e-6f) return@fn ys[i]
            val t = (x - xs[i]) / h
            val t2 = t * t
            val t3 = t2 * t
            val y = (2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m[i] +
                (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m[i + 1]
            y.coerceIn(0f, 1f)
        }
    }

    /** 256x1 RGBA table: channel = channelCurve(masterCurve(v)). */
    fun table(state: CurvesState): ByteBuffer {
        val master = evaluator(state.master)
        val r = evaluator(state.red)
        val g = evaluator(state.green)
        val b = evaluator(state.blue)
        val buf = ByteBuffer.allocateDirect(256 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until 256) {
            val v = master(i / 255f)
            buf.put((r(v) * 255f).roundToInt().toByte())
            buf.put((g(v) * 255f).roundToInt().toByte())
            buf.put((b(v) * 255f).roundToInt().toByte())
            buf.put(255.toByte())
        }
        buf.position(0)
        return buf
    }
}
