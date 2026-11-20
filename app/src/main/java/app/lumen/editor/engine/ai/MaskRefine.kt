package app.lumen.editor.engine.ai

import app.lumen.editor.model.CutoutState
import app.lumen.editor.model.Stroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Applies the user's refinements (strokes, grow/shrink, feather, invert) to the AI mask. Pure. */
object MaskRefine {
    private const val SHIFT_FRACTION = 0.015f
    private const val FEATHER_FRACTION = 0.015f
    private const val MIN_WIDTH = 0.002f
    private const val MAX_WIDTH = 0.5f
    /** Fraction of the dab radius that fades out, so brush edges are soft rather than stair-stepped. */
    private const val SOFT_EDGE = 0.3f

    /**
     * Order: strokes at mask resolution, grow/shrink, feather, invert. Returns [base] itself when nothing applies.
     * [srcAspect] is unused for the maths: the mask is laid out like the source, so its own pixel grid already has that aspect.
     */
    /** [photo] = the photo's ARGB pixels on the mask grid (base.width × base.height), needed by "quick" strokes,
     *  edge smoothing and hair refine; without it those are skipped. */
    @Suppress("UNUSED_PARAMETER")
    fun compose(base: Mask, state: CutoutState, srcAspect: Float, photo: IntArray? = null): Mask {
        val shift = if (state.shift.isNaN()) 0f else state.shift.coerceIn(-1f, 1f)
        val feather = if (state.feather.isNaN()) 0f else state.feather.coerceIn(0f, 1f)
        if (state.strokes.isEmpty() && shift == 0f && feather == 0f && !state.invert) return base

        val w = base.width
        val h = base.height
        val short = min(w, h)
        var a = base.alpha.copyOf()
        for (s in state.strokes) stamp(a, w, h, s)

        if (shift != 0f) {
            val r = max(1, (abs(shift) * SHIFT_FRACTION * short).roundToInt())
            a = morph(a, w, h, r, grow = shift > 0f)
        }
        if (feather > 0f) {
            val r = max(1, (feather * FEATHER_FRACTION * short).roundToInt())
            val f = FloatArray(a.size) { (a[it].toInt() and 255).toFloat() }
            // Two box passes approximate a gaussian.
            val blurred = SegmenterMath.boxMean(SegmenterMath.boxMean(f, w, h, r), w, h, r)
            for (i in a.indices) a[i] = blurred[i].roundToInt().coerceIn(0, 255).toByte()
        }
        if (state.invert) for (i in a.indices) a[i] = (255 - (a[i].toInt() and 255)).toByte()
        return Mask(w, h, a)
    }

    internal fun stamp(a: ByteArray, w: Int, h: Int, s: Stroke) {
        val erase = s.brush == "eraser"
        val wf = if (s.width.isNaN()) 0.05f else s.width.coerceIn(MIN_WIDTH, MAX_WIDTH)
        val r = max(wf * min(w, h) / 2f, 0.75f)
        val step = max(1f, r * 0.4f)
        var px = Float.NaN
        var py = Float.NaN
        var i = 0
        while (i + 1 < s.points.size) {
            val x = s.points[i] * w
            val y = s.points[i + 1] * h
            i += 2
            if (!x.isFinite() || !y.isFinite()) continue
            if (px.isNaN()) {
                dab(a, w, h, x, y, r, erase)
            } else {
                val dx = x - px
                val dy = y - py
                // Cap the dab count so one wild out-of-range point cannot stall the worker.
                val n = min(4096, max(1, ceil(sqrt(dx * dx + dy * dy) / step).toInt()))
                for (k in 1..n) dab(a, w, h, px + dx * k / n, py + dy * k / n, r, erase)
            }
            px = x
            py = y
        }
    }

    internal fun dab(a: ByteArray, w: Int, h: Int, cx: Float, cy: Float, r: Float, erase: Boolean) {
        if (cx < -w.toFloat() || cx > 2f * w || cy < -h.toFloat() || cy > 2f * h) return
        val y0 = max(0, floor(cy - r).toInt())
        val y1 = min(h - 1, ceil(cy + r).toInt())
        val x0 = max(0, floor(cx - r).toInt())
        val x1 = min(w - 1, ceil(cx + r).toInt())
        for (y in y0..y1) {
            for (x in x0..x1) {
                val dx = x + 0.5f - cx
                val dy = y + 0.5f - cy
                val d = sqrt(dx * dx + dy * dy) / r
                if (d > 1f) continue
                val cover = ((1f - d) / SOFT_EDGE).coerceIn(0f, 1f)
                val v = (cover * 255f).roundToInt()
                val idx = y * w + x
                val cur = a[idx].toInt() and 255
                // Solid takes the max, eraser the min against the inverted dab, so soft edges blend with what is there.
                a[idx] = (if (erase) min(cur, 255 - v) else max(cur, v)).toByte()
            }
        }
    }

    /** Separable square max (grow) or min (shrink) filter of radius [r]; reads outside the mask count as 0 for shrink edges only inside it. */
    private fun morph(src: ByteArray, w: Int, h: Int, r: Int, grow: Boolean): ByteArray {
        val tmp = ByteArray(src.size)
        val out = ByteArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var best = if (grow) 0 else 255
            for (k in max(0, x - r)..min(w - 1, x + r)) {
                val v = src[y * w + k].toInt() and 255
                best = if (grow) max(best, v) else min(best, v)
            }
            tmp[y * w + x] = best.toByte()
        }
        for (y in 0 until h) for (x in 0 until w) {
            var best = if (grow) 0 else 255
            for (k in max(0, y - r)..min(h - 1, y + r)) {
                val v = tmp[k * w + x].toInt() and 255
                best = if (grow) max(best, v) else min(best, v)
            }
            out[y * w + x] = best.toByte()
        }
        return out
    }
}
