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
    /** Quick brush: colour distance (luma-weighted RGB, 0..255) and local luma gradient above which growth stops. */
    private const val QUICK_COLOR_TOL = 36f
    private const val QUICK_EDGE_GRAD = 16f
    /** Growth never reaches further than this many stroke widths from the stroke. */
    private const val QUICK_REACH = 3f
    private const val SMOOTH_FRACTION = 0.006f
    /** Re-threshold slope after the smoothing blur: steeper than 1 so the edge stays crisp, not blurred. */
    private const val SMOOTH_SLOPE = 3f
    private const val HAIR_BAND_LOW = 10
    private const val HAIR_BAND_HIGH = 245
    private const val HAIR_BAND_FRACTION = 0.01f
    private const val HAIR_RADIUS_FRACTION = 0.0075f
    private const val HAIR_EPS = 4e-3f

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
        val smooth = if (state.edgeSmooth.isNaN()) 0f else state.edgeSmooth.coerceIn(0f, 1f)
        val hair = if (state.hairRefine.isNaN()) 0f else state.hairRefine.coerceIn(0f, 1f)
        val usePhoto = photo != null && photo.size >= base.width * base.height
        val doHair = hair > 0f && usePhoto
        if (state.strokes.isEmpty() && shift == 0f && feather == 0f && !state.invert && smooth == 0f && !doHair) return base

        val w = base.width
        val h = base.height
        val short = min(w, h)
        var a = base.alpha.copyOf()
        var luma: FloatArray? = null
        for (s in state.strokes) {
            if (s.brush == "quick" && usePhoto) {
                val l = luma ?: lumaOf(photo!!, w * h).also { luma = it }
                quickStroke(a, w, h, s, photo!!, l)
            } else {
                stamp(a, w, h, s)
            }
        }

        if (shift != 0f) {
            val r = max(1, (abs(shift) * SHIFT_FRACTION * short).roundToInt())
            a = morph(a, w, h, r, grow = shift > 0f)
        }
        if (smooth > 0f) a = smoothEdges(a, w, h, smooth)
        if (doHair) a = refineHair(a, w, h, hair, luma ?: lumaOf(photo!!, w * h))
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

    private fun lumaOf(px: IntArray, n: Int) = FloatArray(n) {
        val c = px[it]
        0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)
    }

    /**
     * Magic-wand stroke: pixels under the stroke are seeds; the region grows over 4-neighbours that stay close to the seeds'
     * mean colour and off strong luma gradients, within [QUICK_REACH] stroke widths. Ends with a 1 px soft rim.
     */
    internal fun quickStroke(a: ByteArray, w: Int, h: Int, s: Stroke, photo: IntArray, luma: FloatArray) {
        val seedMask = ByteArray(w * h)
        stamp(seedMask, w, h, s.copy(brush = "solid"))
        var n = 0
        var sr = 0.0
        var sg = 0.0
        var sb = 0.0
        for (i in 0 until w * h) {
            if ((seedMask[i].toInt() and 255) >= 128) {
                val c = photo[i]
                sr += (c shr 16) and 255
                sg += (c shr 8) and 255
                sb += c and 255
                n++
            }
        }
        if (n == 0) return
        val mr = (sr / n).toFloat()
        val mg = (sg / n).toFloat()
        val mb = (sb / n).toFloat()
        fun colourOk(i: Int): Boolean {
            val c = photo[i]
            val dr = ((c shr 16) and 255) - mr
            val dg = ((c shr 8) and 255) - mg
            val db = (c and 255) - mb
            return sqrt(0.299f * dr * dr + 0.587f * dg * dg + 0.114f * db * db) < QUICK_COLOR_TOL
        }
        fun gradient(x: Int, y: Int): Float {
            val gx = luma[y * w + min(w - 1, x + 1)] - luma[y * w + max(0, x - 1)]
            val gy = luma[min(h - 1, y + 1) * w + x] - luma[max(0, y - 1) * w + x]
            return max(abs(gx), abs(gy)) / 2f
        }
        val wf = if (s.width.isNaN()) 0.05f else s.width.coerceIn(MIN_WIDTH, MAX_WIDTH)
        val reach = max(2, ceil(QUICK_REACH * wf * min(w, h)).toInt())
        val region = BooleanArray(w * h)
        val depth = IntArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        for (i in 0 until w * h) {
            if ((seedMask[i].toInt() and 255) >= 128) {
                region[i] = true
                queue[tail++] = i
            }
        }
        while (head < tail) {
            val i = queue[head++]
            val d = depth[i]
            if (d >= reach) continue
            val x = i % w
            val y = i / w
            for (k in 0 until 4) {
                val nx = x + (if (k == 0) 1 else if (k == 1) -1 else 0)
                val ny = y + (if (k == 2) 1 else if (k == 3) -1 else 0)
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                if (region[j] || !colourOk(j) || gradient(nx, ny) >= QUICK_EDGE_GRAD) continue
                region[j] = true
                depth[j] = d + 1
                queue[tail++] = j
            }
        }
        // The gradient test leaves out the last pixel before an edge; take one ring of same-colour neighbours back.
        val rim = region.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (region[i] || !colourOk(i)) continue
            if ((x > 0 && region[i - 1]) || (x < w - 1 && region[i + 1]) || (y > 0 && region[i - w]) || (y < h - 1 && region[i + w])) rim[i] = true
        }
        val soft = SegmenterMath.boxMean(FloatArray(w * h) { if (rim[it]) 255f else 0f }, w, h, 1)
        for (i in 0 until w * h) {
            val v = if (rim[i]) 255 else soft[i].roundToInt()
            if (v > (a[i].toInt() and 255)) a[i] = v.coerceIn(0, 255).toByte()
        }
    }

    /** Rounds jagged edges and drops specks smaller than the radius: blur, then a steep ramp around 128. */
    internal fun smoothEdges(a: ByteArray, w: Int, h: Int, amount: Float): ByteArray {
        val r = max(1, (amount * SMOOTH_FRACTION * min(w, h)).roundToInt())
        val f = FloatArray(a.size) { (a[it].toInt() and 255).toFloat() }
        val b = SegmenterMath.boxMean(SegmenterMath.boxMean(f, w, h, r), w, h, r)
        return ByteArray(a.size) { (128f + (b[it] - 128f) * SMOOTH_SLOPE).roundToInt().coerceIn(0, 255).toByte() }
    }

    /** Guided filter on the photo's luma, applied only in the soft boundary band so solid parts stay untouched. */
    internal fun refineHair(a: ByteArray, w: Int, h: Int, amount: Float, luma: FloatArray): ByteArray {
        val short = min(w, h)
        val band = ByteArray(a.size) {
            val v = a[it].toInt() and 255
            if (v > HAIR_BAND_LOW && v < HAIR_BAND_HIGH) 255.toByte() else 0
        }
        val wide = morph(band, w, h, max(1, (HAIR_BAND_FRACTION * short).roundToInt()), grow = true)
        val guide = FloatArray(a.size) { luma[it] / 255f }
        val p = FloatArray(a.size) { (a[it].toInt() and 255) / 255f }
        val q = HairMath.guidedFilter(guide, p, w, h, max(2, (HAIR_RADIUS_FRACTION * short).roundToInt()), HAIR_EPS)
        val out = a.copyOf()
        for (i in a.indices) {
            if (wide[i].toInt() == 0) continue
            val cur = (a[i].toInt() and 255).toFloat()
            val refined = (q[i] * 255f).coerceIn(0f, 255f)
            out[i] = (cur + (refined - cur) * amount).roundToInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    /** Separable square max (grow) or min (shrink) filter of radius [r]; reads outside the mask count as 0 for shrink edges only inside it. */
    internal fun morph(src: ByteArray, w: Int, h: Int, r: Int, grow: Boolean): ByteArray {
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
