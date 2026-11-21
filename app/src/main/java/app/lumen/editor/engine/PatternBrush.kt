package app.lumen.editor.engine

import app.lumen.editor.model.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pattern ("magic pen") brush (13 D1): shapes stamped along a stroke. Pure, so the stamp layout is unit-tested; the
 * renderer only draws the outline at each stamp.
 */
object PatternBrush {
    val PATTERNS = listOf("heart", "star", "flower", "sparkle", "bubble", "ribbon")

    /** Stamp diameter as a multiple of the stroke width, so the shared size slider gives sensible stamps. */
    const val STAMP_SCALE = 4f
    /** Bounds the draw calls of one stroke (a long scribble with tiny stamps). */
    const val MAX_STAMPS = 1500

    /** One stamp: centre normalised in the output, rotation in degrees, diameter as a fraction of the output short side. */
    data class Stamp(val x: Float, val y: Float, val rotation: Float, val size: Float)

    fun nameOrHeart(name: String): String = if (name in PATTERNS) name else "heart"
    fun clampSpacing(v: Float): Float = if (v.isNaN()) 1.4f else v.coerceIn(0.6f, 4f)
    fun clampJitter(v: Float): Float = if (v.isNaN()) 0.5f else v.coerceIn(0f, 1f)

    /** SplitMix32-style generator: tiny, fully specified here, so a saved seed gives the same stamps on every device. */
    class Rng(seed: Int) {
        private var state = seed

        fun next(): Float {
            state += -0x61c88647 // golden-ratio increment
            var z = state
            z = (z xor (z ushr 16)) * -0x7a143595
            z = (z xor (z ushr 13)) * -0x3d4d51cb
            z = z xor (z ushr 16)
            // Top 24 bits -> [0, 1).
            return (z ushr 8) / 16777216f
        }
    }

    /**
     * Stamps for [s] on an output of [width] × [height]. Distances are measured in output short-side units so the layout is
     * the same at preview, thumbnail and export size; the n-th stamp always takes the n-th pair of random numbers.
     */
    fun stamps(s: Stroke, width: Float, height: Float): List<Stamp> {
        val n = s.points.size / 2
        if (n == 0 || !(width > 0f && height > 0f)) return emptyList()
        val short = min(width, height)
        val kx = width / short
        val ky = height / short
        val size = s.width * STAMP_SCALE
        val step = max(1e-4f, clampSpacing(s.spacing) * size)
        val jitter = clampJitter(s.jitter)
        val rng = Rng(s.seed)
        val out = ArrayList<Stamp>()
        fun add(ux: Float, uy: Float) {
            val rot = (rng.next() * 2f - 1f) * 180f * jitter
            val k = 0.85f + 0.3f * rng.next()
            out.add(Stamp(ux / kx, uy / ky, if (jitter == 0f) 0f else rot, size * k))
        }
        var px = s.points[0] * kx
        var py = s.points[1] * ky
        add(px, py)
        // Distance still to walk before the next stamp.
        var need = step
        for (i in 1 until n) {
            val qx = s.points[i * 2] * kx
            val qy = s.points[i * 2 + 1] * ky
            val dx = qx - px
            val dy = qy - py
            val len = sqrt(dx * dx + dy * dy)
            var t = 0f
            // Small slack so a length that is an exact multiple of the step still gets its last stamp despite rounding.
            while (len - t + 1e-5f >= need) {
                if (out.size >= MAX_STAMPS) return out
                t += need
                val f = min(1f, t / len)
                add(px + dx * f, py + dy * f)
                need = step
            }
            need -= (len - t)
            px = qx
            py = qy
        }
        return out
    }

    private fun fromXY(xs: List<Double>, ys: List<Double>): FloatArray {
        val out = FloatArray(xs.size * 2)
        for (i in xs.indices) {
            out[i * 2] = xs[i].toFloat().coerceIn(-0.5f, 0.5f)
            out[i * 2 + 1] = ys[i].toFloat().coerceIn(-0.5f, 0.5f)
        }
        return out
    }

    // Four-point twinkle: an astroid has the concave sides of a sparkle.
    private val SPARKLE: FloatArray by lazy {
        val n = 48
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        for (i in 0 until n) {
            val t = 2 * PI * i / n
            val c = cos(t)
            val s = sin(t)
            xs.add(0.5 * c * c * c)
            ys.add(0.5 * s * s * s)
        }
        fromXY(xs, ys)
    }

    private val CIRCLE: FloatArray by lazy {
        val n = 40
        fromXY((0 until n).map { 0.5 * cos(2 * PI * it / n) }, (0 until n).map { 0.5 * sin(2 * PI * it / n) })
    }

    // Bow: two loops meeting at a knot, two tails below. Original design.
    private val RIBBON = floatArrayOf(
        0f, -0.08f, -0.42f, -0.36f, -0.5f, -0.3f, -0.5f, 0.16f, -0.42f, 0.2f, -0.1f, 0.04f,
        -0.3f, 0.48f, -0.16f, 0.5f, 0f, 0.1f, 0.16f, 0.5f, 0.3f, 0.48f, 0.1f, 0.04f,
        0.42f, 0.2f, 0.5f, 0.16f, 0.5f, -0.3f, 0.42f, -0.36f,
    )

    /** Closed outline of [pattern] in the unit box; a bubble is drawn as a ring, its outline is the circle. */
    fun outline(pattern: String): FloatArray = when (nameOrHeart(pattern)) {
        "star" -> ShapeMath.outline("star")
        "flower" -> ShapeMath.outline("sticker:flower")
        "sparkle" -> SPARKLE.copyOf()
        "bubble" -> CIRCLE.copyOf()
        "ribbon" -> RIBBON.copyOf()
        else -> ShapeMath.outline("heart")
    }
}
