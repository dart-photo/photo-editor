package app.lumen.editor.engine

import app.lumen.editor.engine.ai.DepthMath
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.MaskRefine
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.BokehState
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Everything the bokeh shader samples, packed into one RGBA8 texture laid out like the SOURCE image (sampled in source uv):
 * R = depth (255 = nearest; the subject flattened to one depth), G = subject mask (feathered), B = brush "keep sharp",
 * A = brush "force blur". [focusDepth] 0..1 is the depth that stays sharp.
 */
class BokehField(
    val width: Int,
    val height: Int,
    val rgba: ByteArray,
    val focusDepth: Float,
    /** Depth 0..1 the subject was flattened to (classic: 1), or -1 without a subject. */
    val subjectDepth: Float = -1f,
    /** Point lights, [BokehExtras.STRIDE] floats each, depth attached. */
    val lights: FloatArray = FloatArray(0),
    /** The photo on this grid with the subject filled from its surroundings (ARGB), or null. */
    val fill: IntArray? = null,
) {
    init {
        require(width > 0 && height > 0 && rgba.size == width * height * 4) { "bad bokeh field size" }
        require(fill == null || fill.size == width * height) { "bad bokeh fill size" }
    }

    fun withExtras(lights: FloatArray, fill: IntArray?) = BokehField(width, height, rgba, focusDepth, subjectDepth, lights, fill)
}

/** Builds a [BokehField] from the stored masks and the bokeh state. */
object BokehFieldMath {
    private const val MIN_SUBJECT_COVERAGE = 0.005f
    private const val FEATHER_FRACTION = 0.02f

    /** Null when there is nothing to blur with: no depth map and no subject mask. [srcAspect] = source width / height. */
    @Suppress("UNUSED_PARAMETER")
    fun compose(depth: Mask?, subject: Mask?, s: BokehState, srcAspect: Float): BokehField? {
        val w = depth?.width ?: subject?.width ?: return null
        val h = depth?.height ?: subject!!.height
        val n = w * h
        val short = min(w, h)

        // The subject may come from a differently sized run; the field has one grid.
        val subj: ByteArray? = subject?.let {
            if (it.width == w && it.height == h) it.alpha else DepthMath.resize(it.alpha, it.width, it.height, w, h)
        }
        val feather = if (s.feather.isNaN()) 0f else s.feather.coerceIn(0f, 1f)
        val g: ByteArray = if (subj == null) ByteArray(n) else if (feather <= 0f) subj else {
            val r = max(1, (feather * FEATHER_FRACTION * short).roundToInt())
            val f = FloatArray(n) { (subj[it].toInt() and 255).toFloat() }
            // Two box passes approximate a gaussian, like MaskRefine's feather.
            val blurred = SegmenterMath.boxMean(SegmenterMath.boxMean(f, w, h, r), w, h, r)
            ByteArray(n) { blurred[it].roundToInt().coerceIn(0, 255).toByte() }
        }
        val hasSubject = subj != null && SegmenterMath.coverage(subj) >= MIN_SUBJECT_COVERAGE

        val dslr = s.mode != "classic" && depth != null
        var subjectDepth = -1
        val red = ByteArray(n)
        if (dslr) {
            val d = depth.alpha
            if (hasSubject) {
                val hist = IntArray(256)
                var count = 0
                for (i in 0 until n) if ((subj[i].toInt() and 255) > 127) { hist[d[i].toInt() and 255]++; count++ }
                var acc = 0
                subjectDepth = 255
                for (v in 0..255) { acc += hist[v]; if (acc * 2 >= count) { subjectDepth = v; break } }
            }
            for (i in 0 until n) {
                val di = d[i].toInt() and 255
                // The subject counts as flat (06 §6.5 step 1), so it is blurred or kept as one piece.
                red[i] = if (subjectDepth >= 0) {
                    val t = (g[i].toInt() and 255) / 255f
                    (di + (subjectDepth - di) * t).roundToInt().coerceIn(0, 255).toByte()
                } else d[i]
            }
        } else {
            g.copyInto(red)
        }

        val keep = ByteArray(n)
        val force = ByteArray(n)
        for (st in s.strokes) {
            val solid = st.brush != "eraser"
            // Keep-sharp raises B and lowers A; force-blur does the opposite. stamp() maxes for solid and mins for eraser.
            MaskRefine.stamp(keep, w, h, st.copy(brush = if (solid) "solid" else "eraser"))
            MaskRefine.stamp(force, w, h, st.copy(brush = if (solid) "eraser" else "solid"))
        }

        val fx = s.focusX
        val fy = s.focusY
        val focusDepth = if (fx != null && fy != null && fx.isFinite() && fy.isFinite() && fx in 0f..1f && fy in 0f..1f) {
            sample(red, w, h, fx, fy) / 255f
        } else if (hasSubject) {
            if (dslr) subjectDepth / 255f else 1f
        } else {
            percentile98(red) / 255f
        }

        val rgba = ByteArray(n * 4)
        for (i in 0 until n) {
            rgba[i * 4] = red[i]
            rgba[i * 4 + 1] = g[i]
            rgba[i * 4 + 2] = keep[i]
            rgba[i * 4 + 3] = force[i]
        }
        val subjectFlat = when {
            !hasSubject -> -1f
            dslr -> subjectDepth / 255f
            else -> 1f
        }
        return BokehField(w, h, rgba, focusDepth.coerceIn(0f, 1f), subjectFlat)
    }

    internal fun sample(a: ByteArray, w: Int, h: Int, u: Float, v: Float): Float {
        val x = (u * w - 0.5f).coerceIn(0f, (w - 1).toFloat())
        val y = (v * h - 0.5f).coerceIn(0f, (h - 1).toFloat())
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val tx = x - x0
        val ty = y - y0
        fun at(xx: Int, yy: Int) = (a[yy * w + xx].toInt() and 255).toFloat()
        return (at(x0, y0) * (1 - tx) + at(x1, y0) * tx) * (1 - ty) + (at(x0, y1) * (1 - tx) + at(x1, y1) * tx) * ty
    }

    private fun percentile98(a: ByteArray): Int {
        val hist = IntArray(256)
        for (b in a) hist[b.toInt() and 255]++
        val target = ((a.size - 1) * 0.98f).toInt()
        var acc = 0
        for (v in 0..255) { acc += hist[v]; if (acc > target) return v }
        return 255
    }
}
