package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.MaskRefine
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.HairCatalog
import app.lumen.editor.model.HairState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hair styles without generated pixels (13 B10) as a displacement field in SOURCE uv, same layout as [WarpField]
 * (SIZE × SIZE × 2 backward offsets), added to the liquify field by the renderer:
 * - curls: a wave across the root → tip axis ([HairFieldMath.axis], shared with the field so the shading follows it);
 * - fluffy: hair pushed outward from the head centre;
 * - straight: the left / right hair edge pulled onto its own smoothed line.
 * Every term is limited to the hair grown by a few % and kept off the face; [capFold] then scales the whole field until no
 * cell's local scale changes by more than ~25 %, so the map never folds.
 */
object HairStyleWarp {
    const val SIZE = WarpField.SIZE

    /** Waves from roots to tips for curls; the shader's curl shading uses the same count. */
    const val WAVES = 6f

    private const val CURL_AMP = 0.015f // image heights at amount 1
    private const val FLUFF_PUSH = 0.035f // image heights at amount 1
    // Falloff width = this + 6 × the pull, so the local scale change stays under ~25 %.
    private const val STRAIGHT_BAND = 0.02f
    private const val STRAIGHT_MAX = 0.06f
    private const val BINS = 48
    private const val SMOOTH_BINS = 6
    private const val MIN_DET = 0.75f
    private const val MAX_DET = 1.33f

    // Support around the hair (fractions of the short side): curls / straight stay near it, fluffy needs room to grow into.
    private const val REACH = 0.04f
    private const val REACH_FLUFFY = 0.08f
    private const val SOFT = 0.025f
    private const val SOFT_FLUFFY = 0.03f
    private const val FACE_SOFT = 0.04f

    private fun amount(h: HairState) = if (h.styleAmount.isNaN()) 0f else h.styleAmount.coerceIn(0f, 1f)

    /** True when a style is picked, its amount is above 0 and the hair has been found. */
    fun isActive(h: HairState): Boolean = h.maskId != null && h.style in HairCatalog.STYLES && amount(h) > 0f

    /** Null when nothing moves. [mask] = stored hair mask (the brush strokes of [h] are stamped here); [srcAspect] = width / height. */
    fun build(mask: Mask, h: HairState, faces: List<Face>, srcAspect: Float): FloatArray? {
        if (h.style !in HairCatalog.STYLES) return null
        val amt = amount(h)
        if (amt <= 0f) return null
        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
        val alpha = mask.alpha.copyOf()
        for (st in h.strokes) MaskRefine.stamp(alpha, mask.width, mask.height, st)
        val axis = HairFieldMath.axis(alpha, mask.width, mask.height, faces, aspect) ?: return null
        val cov = pool(alpha, mask.width, mask.height)
        val fluffy = h.style == "fluffy"
        val support = support(cov, aspect, if (fluffy) REACH_FLUFFY else REACH, if (fluffy) SOFT_FLUFFY else SOFT)
        val keep = faceKeep(faces, aspect)
        val f = FloatArray(SIZE * SIZE * 2)
        // Across-axis unit vector p (isotropic).
        val px = -axis.dirY
        val py = axis.dirX
        when (h.style) {
            "curls" -> each(aspect) { i, x, y, u, v ->
                val t = axis.t(u, v)
                val k = CURL_AMP * amt * sin(2f * PI.toFloat() * WAVES * t) * smoothstep(0.05f, 0.3f, t) * support[i] * keep[i]
                put(f, i, px * k, py * k, aspect)
            }
            "fluffy" -> {
                val (cx, cy) = centre(faces, cov, aspect)
                each(aspect) { i, x, y, _, _ ->
                    val dx = x - cx
                    val dy = y - cy
                    val d = kotlin.math.hypot(dx, dy)
                    if (d > 1e-4f) {
                        // Sampled nearer the centre = the hair moves outward; the push grows over the first 0.1 from the centre.
                        val k = -FLUFF_PUSH * amt * support[i] * keep[i] * smoothstep(0f, 0.1f, d) / d
                        put(f, i, dx * k, dy * k, aspect)
                    }
                }
            }
            else -> straight(f, cov, axis, keep, amt, aspect, px, py)
        }
        val capped = capFold(f, aspect)
        val m = WarpField.MAX_OFFSET
        var any = false
        for (i in capped.indices) {
            capped[i] = if (capped[i].isFinite()) capped[i].coerceIn(-m, m) else 0f
            if (capped[i] != 0f) any = true
        }
        return if (any) capped else null
    }

    private fun straight(f: FloatArray, cov: FloatArray, axis: HairAxis, keep: FloatArray, amt: Float, aspect: Float, px: Float, py: Float) {
        // Per bin along the axis: hair extent across it (s = position · p).
        val lo = FloatArray(BINS) { Float.MAX_VALUE }
        val hi = FloatArray(BINS) { -Float.MAX_VALUE }
        each(aspect) { i, x, y, u, v ->
            if (cov[i] > 0.5f) {
                val b = (axis.t(u, v) * BINS).toInt().coerceIn(0, BINS - 1)
                val s = x * px + y * py
                lo[b] = min(lo[b], s)
                hi[b] = max(hi[b], s)
            }
        }
        val valid = BooleanArray(BINS) { hi[it] >= lo[it] }
        if (valid.none { it }) return
        fun smooth(a: FloatArray) = FloatArray(BINS) { b ->
            var sum = 0f
            var c = 0
            for (k in max(0, b - SMOOTH_BINS)..min(BINS - 1, b + SMOOTH_BINS)) if (valid[k]) { sum += a[k]; c++ }
            if (c > 0) sum / c else 0f
        }
        val sLo = smooth(lo)
        val sHi = smooth(hi)
        // Edge displacement per bin (0 where the bin has no hair), clamped so a ragged mask cannot pull far.
        val dLo = FloatArray(BINS) { if (valid[it]) (lo[it] - sLo[it]).coerceIn(-STRAIGHT_MAX, STRAIGHT_MAX) else 0f }
        val dHi = FloatArray(BINS) { if (valid[it]) (hi[it] - sHi[it]).coerceIn(-STRAIGHT_MAX, STRAIGHT_MAX) else 0f }
        // Linear between bin centres so the field has no steps along the axis.
        fun lerp(a: FloatArray, t: Float): Float {
            val q = (t * BINS - 0.5f).coerceIn(0f, BINS - 1f)
            val b0 = q.toInt()
            val b1 = min(BINS - 1, b0 + 1)
            return a[b0] + (a[b1] - a[b0]) * (q - b0)
        }
        each(aspect) { i, x, y, u, v ->
            val t = axis.t(u, v)
            val s = x * px + y * py
            var k = 0f
            val dh = lerp(dHi, t)
            val eh = lerp(sHi, t)
            k += dh * bump((s - eh) / (STRAIGHT_BAND + 6f * abs(dh)))
            val dl = lerp(dLo, t)
            val el = lerp(sLo, t)
            k += dl * bump((s - el) / (STRAIGHT_BAND + 6f * abs(dl)))
            k *= amt * keep[i]
            if (k != 0f) put(f, i, px * k, py * k, aspect)
        }
    }

    /** [min, max] of the Jacobian determinant of the backward map uv + offset, measured in isotropic units. */
    fun jacobianRange(f: FloatArray, srcAspect: Float): FloatArray {
        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        val half = SIZE / 2f
        for (y in 1 until SIZE - 1) for (x in 1 until SIZE - 1) {
            val i = (y * SIZE + x) * 2
            val l = i - 2
            val r = i + 2
            val u = i - SIZE * 2
            val d = i + SIZE * 2
            val a = (f[r] - f[l]) * half
            val b = (f[d] - f[u]) * aspect * half
            val c = (f[r + 1] - f[l + 1]) * half / aspect
            val e = (f[d + 1] - f[u + 1]) * half
            val det = (1f + a) * (1f + e) - b * c
            lo = min(lo, det)
            hi = max(hi, det)
        }
        return floatArrayOf(lo, hi)
    }

    /** [f] scaled down (a copy) until every determinant lies in 0.75..1.33; returned as is when it already does. */
    fun capFold(f: FloatArray, srcAspect: Float): FloatArray {
        var s = 1f
        var out = f
        repeat(30) {
            val r = jacobianRange(out, srcAspect)
            if (r[0] >= MIN_DET && r[1] <= MAX_DET) return out
            s *= 0.85f
            out = FloatArray(f.size) { f[it] * s }
        }
        return FloatArray(f.size)
    }

    private inline fun each(aspect: Float, body: (i: Int, x: Float, y: Float, u: Float, v: Float) -> Unit) {
        for (gy in 0 until SIZE) {
            val v = (gy + 0.5f) / SIZE
            for (gx in 0 until SIZE) {
                val u = (gx + 0.5f) / SIZE
                body(gy * SIZE + gx, u * aspect, v, u, v)
            }
        }
    }

    /** Isotropic offset (dx, dy) stored as source uv. */
    private fun put(f: FloatArray, i: Int, dx: Float, dy: Float, aspect: Float) {
        f[i * 2] += dx / aspect
        f[i * 2 + 1] += dy
    }

    /** Average coverage 0..1 of the mask on the field grid. */
    private fun pool(alpha: ByteArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(SIZE * SIZE)
        for (gy in 0 until SIZE) {
            val y0 = (gy.toLong() * h / SIZE).toInt()
            val y1 = max(y0 + 1, ((gy + 1).toLong() * h / SIZE).toInt()).coerceAtMost(h)
            for (gx in 0 until SIZE) {
                val x0 = (gx.toLong() * w / SIZE).toInt()
                val x1 = max(x0 + 1, ((gx + 1).toLong() * w / SIZE).toInt()).coerceAtMost(w)
                var sum = 0
                for (y in y0 until y1) for (x in x0 until x1) sum += alpha[y * w + x].toInt() and 255
                out[gy * SIZE + gx] = sum / (255f * (y1 - y0) * (x1 - x0))
            }
        }
        return out
    }

    /** Hair grown by [reach] and softened by two box passes of [soft] (fractions of the short side): where the field may act. */
    private fun support(cov: FloatArray, aspect: Float, reach: Float, soft: Float): FloatArray {
        val short = min(aspect, 1f)
        val cellX = aspect / SIZE
        val cellY = 1f / SIZE
        val grown = dilate(cov, (reach * short / cellX).roundToInt(), (reach * short / cellY).roundToInt())
        val r = max(1, (soft * short / max(cellX, cellY)).roundToInt())
        return SegmenterMath.boxMean(SegmenterMath.boxMean(grown, SIZE, SIZE, r), SIZE, SIZE, r)
    }

    /** 1 away from faces, 0 on and just around every face oval: the face never moves. */
    private fun faceKeep(faces: List<Face>, aspect: Float): FloatArray {
        if (faces.isEmpty()) return FloatArray(SIZE * SIZE) { 1f }
        val m = FloatArray(SIZE * SIZE)
        for (face in faces) {
            val xs = FloatArray(FaceMath.OVAL.size) { face.x(FaceMath.OVAL[it]) }
            val ys = FloatArray(FaceMath.OVAL.size) { face.y(FaceMath.OVAL[it]) }
            FaceMath.fillPolygon(m, SIZE, SIZE, xs, ys, 1f)
        }
        val r = max(1, (FACE_SOFT * SIZE).roundToInt())
        // Grow by the blur reach first so the blurred edge reaches 0 on the oval itself, not halfway into the face.
        val grown = dilate(m, 2 * r, 2 * r)
        val soft = SegmenterMath.boxMean(SegmenterMath.boxMean(grown, SIZE, SIZE, r), SIZE, SIZE, r)
        return FloatArray(SIZE * SIZE) { 1f - smoothstep(0f, 1f, soft[it]) }
    }

    /** Fluffy centre (isotropic): the largest face's mid forehead–chin, else the hair centroid. */
    private fun centre(faces: List<Face>, cov: FloatArray, aspect: Float): Pair<Float, Float> {
        val face = faces.maxByOrNull { (it.right - it.left) * (it.bottom - it.top) }
        if (face != null) return (face.x(10) + face.x(152)) / 2f * aspect to (face.y(10) + face.y(152)) / 2f
        var sx = 0f
        var sy = 0f
        var sw = 0f
        each(aspect) { i, x, y, _, _ -> sx += x * cov[i]; sy += y * cov[i]; sw += cov[i] }
        return if (sw > 0f) sx / sw to sy / sw else aspect / 2f to 0.5f
    }

    private fun dilate(src: FloatArray, rx: Int, ry: Int): FloatArray {
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            var m = 0f
            for (k in max(0, x - rx)..min(SIZE - 1, x + rx)) m = max(m, src[y * SIZE + k])
            tmp[y * SIZE + x] = m
        }
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            var m = 0f
            for (k in max(0, y - ry)..min(SIZE - 1, y + ry)) m = max(m, tmp[k * SIZE + x])
            out[y * SIZE + x] = m
        }
        return out
    }

    private fun bump(t: Float): Float {
        val q = abs(t)
        if (q >= 1f) return 0f
        val k = 1f - q * q
        return k * k
    }

    private fun smoothstep(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
