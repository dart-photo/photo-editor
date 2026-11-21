package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Geometry of text bent along a circular arc (13 D2); pure so the renderer and the hit box agree. */
object ArcMath {
    const val MAX_SWEEP_DEG = 300f
    // Glyph band around the baseline as fractions of the text size: ascent on one side, descent on the other.
    private const val ASCENT = 0.95f
    private const val DESCENT = 0.3f

    /**
     * Baseline circle of [radius] centred at (0, 0); the text runs from [startDeg] over [signedSweepDeg] (Path.addArc
     * convention, y down). The box (minX..maxX, minY..maxY) bounds the glyph band, relative to the circle centre.
     */
    data class Arc(
        val radius: Float,
        val sweepDeg: Float,
        val startDeg: Float,
        val signedSweepDeg: Float,
        val upward: Boolean,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
    ) {
        val boxW: Float get() = maxX - minX
        val boxH: Float get() = maxY - minY
    }

    /** Null when the text should be drawn straight (|arc| < 0.01 or nothing to draw). */
    fun geometry(textWidth: Float, textSize: Float, arc: Float): Arc? {
        if (arc.isNaN() || abs(arc) < 0.01f || !(textWidth > 0f) || !(textSize > 0f)) return null
        val sweepDeg = min(1f, abs(arc)) * MAX_SWEEP_DEG
        val sweep = sweepDeg / 180f * PI.toFloat()
        // The baseline arc is exactly as long as the text, so drawTextOnPath needs no offset.
        val r = textWidth / sweep
        val upward = arc > 0f
        val mid = if (upward) -90f else 90f
        val start = if (upward) mid - sweepDeg / 2f else mid + sweepDeg / 2f
        val inner = max(0f, r - (if (upward) DESCENT else ASCENT) * textSize)
        val outer = r + (if (upward) ASCENT else DESCENT) * textSize
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        // Sampled densely: the band's extremes sit at the ends or where the arc crosses an axis.
        val steps = 96
        for (i in 0..steps) {
            val a = ((mid - sweepDeg / 2f) + sweepDeg * i / steps) / 180f * PI.toFloat()
            for (rad in floatArrayOf(inner, outer)) {
                val x = rad * cos(a)
                val y = rad * sin(a)
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
            }
        }
        return Arc(r, sweepDeg, start, if (upward) sweepDeg else -sweepDeg, upward, minX, minY, maxX, maxY)
    }
}
