package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.RemovalPatch
import app.lumen.editor.model.RestoreState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure maths for one-tap retouches that become patches (spec 13 B1 red eye, B2 shine). No android.*, so it runs in JVM
 * unit tests; the view model turns the edited pixels into PatchStore bitmaps.
 */
object RetouchMath {
    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF
    private fun pack(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    /**
     * Iris circle (cx, cy, r) in photo pixels: centre landmark 468 (left eye) or 473 (right eye); radius 1.15 × the mean
     * distance to its four ring points, so the whole red pupil and a little of the iris edge are covered.
     */
    fun irisCircle(face: Face, right: Boolean, w: Int, h: Int): FloatArray {
        val c = if (right) 473 else 468
        val cx = face.x(c) * w
        val cy = face.y(c) * h
        var sum = 0f
        for (i in 1..4) sum += hypot(face.x(c + i) * w - cx, face.y(c + i) * h - cy)
        return floatArrayOf(cx, cy, 1.15f * sum / 4f)
    }

    /** How red-eye-like one pixel is: strongly red (R / ((G+B)/2) 2.0..2.8) AND bright red (R 100..140), 0..1. */
    private fun redness(p: Int): Float {
        val rr = r(p)
        return smoothstep(2.0f, 2.8f, rr / ((g(p) + b(p)) / 2f + 1f)) * smoothstep(100f, 140f, rr.toFloat())
    }

    /**
     * Red-eye fix in place on ARGB [px] around the iris ([cx], [cy], iris radius [r0] px).
     * - Gate: the pupil centre (inner 40 % of [r0]) must be mostly red, else the eye is left alone: a normal dark pupil in a
     *   warm iris or warm skin must never be touched.
     * - Searches 1.6 × [r0], because a flash-dilated pupil can be wider than the landmark iris estimate; [allow] (same
     *   layout as [px], 0..1, e.g. the eye opening) keeps lids and skin out regardless of colour.
     * - Weight = [redness] × allow × soft edge over the outer 10 %; R moves toward (G+B)/2 by that weight.
     * Returns the changed pixel count.
     */
    fun fixRedEye(px: IntArray, w: Int, h: Int, cx: Float, cy: Float, r0: Float, allow: FloatArray? = null): Int {
        val r = r0 * 1.6f
        if (r <= 0f || w <= 0 || h <= 0) return 0
        val x0 = max(0, floor(cx - r).toInt())
        val x1 = min(w - 1, ceil(cx + r).toInt())
        val y0 = max(0, floor(cy - r).toInt())
        val y1 = min(h - 1, ceil(cy + r).toInt())
        if (x0 > x1 || y0 > y1) return 0
        val inner = max(1f, 0.4f * r0)
        var seen = 0
        var red = 0
        for (y in y0..y1) for (x in x0..x1) {
            if (hypot(x + 0.5f - cx, y + 0.5f - cy) > inner) continue
            seen++
            if (redness(px[y * w + x]) > 0.5f) red++
        }
        if (seen == 0 || red * 2 < seen) return 0
        var changed = 0
        for (y in y0..y1) for (x in x0..x1) {
            val d = hypot(x + 0.5f - cx, y + 0.5f - cy) / r
            if (d >= 1f) continue
            val i = y * w + x
            val p = px[i]
            val rr = r(p)
            val gb = (g(p) + b(p)) / 2f
            val wt = redness(p) * (allow?.get(i) ?: 1f) * (1f - smoothstep(0.9f, 1f, d))
            if (wt <= 0f) continue
            val nr = (rr + (gb - rr) * wt).roundToInt().coerceIn(0, 255)
            if (nr != rr) {
                px[i] = pack((p ushr 24) and 0xFF, nr, g(p), b(p))
                changed++
            }
        }
        return changed
    }

    /** Separable box blur of the RGB channels (edges clamped); alpha is copied from [px]. */
    fun boxBlur(px: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius <= 0 || w <= 0 || h <= 0) return px.copyOf()
        val n = 2 * radius + 1
        val tmp = Array(3) { IntArray(w * h) }
        for (y in 0 until h) for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (k in -radius..radius) {
                val p = px[y * w + (x + k).coerceIn(0, w - 1)]
                sr += r(p); sg += g(p); sb += b(p)
            }
            tmp[0][y * w + x] = sr; tmp[1][y * w + x] = sg; tmp[2][y * w + x] = sb
        }
        val out = IntArray(w * h)
        val div = n * n
        for (y in 0 until h) for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (k in -radius..radius) {
                val j = (y + k).coerceIn(0, h - 1) * w + x
                sr += tmp[0][j]; sg += tmp[1][j]; sb += tmp[2][j]
            }
            val i = y * w + x
            out[i] = pack((px[i] ushr 24) and 0xFF, (sr + div / 2) / div, (sg + div / 2) / div, (sb + div / 2) / div)
        }
        return out
    }

    /** OVAL bounds grown by [pad] × the face width, in photo pixels (l, t, r, b), clamped to the photo and never empty. */
    fun faceRect(face: Face, w: Int, h: Int, pad: Float = 0.05f): IntArray {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var rr = -Float.MAX_VALUE; var bb = -Float.MAX_VALUE
        for (i in FaceMath.OVAL) { l = min(l, face.x(i)); rr = max(rr, face.x(i)); t = min(t, face.y(i)); bb = max(bb, face.y(i)) }
        val p = (rr - l) * pad
        val x0 = floor((l - p) * w).toInt().coerceIn(0, w - 1)
        val y0 = floor((t - p) * h).toInt().coerceIn(0, h - 1)
        val x1 = ceil((rr + p) * w).toInt().coerceIn(x0 + 1, w)
        val y1 = ceil((bb + p) * h).toInt().coerceIn(y0 + 1, h)
        return intArrayOf(x0, y0, x1, y1)
    }

    /**
     * Shine weight over the patch [rect] (photo px): 1 inside the face oval, 0 inside both eyes, both brows and the outer
     * lips, each grown by 3 % of the face width so catchlights and lip gloss (wanted highlights) are never dulled.
     */
    fun shineWeight(face: Face, rect: IntArray, w: Int, h: Int): FloatArray {
        val rw = rect[2] - rect[0]
        val rh = rect[3] - rect[1]
        val oval = FloatArray(rw * rh)
        val skip = FloatArray(rw * rh)
        var l = Float.MAX_VALUE; var rr = -Float.MAX_VALUE
        for (i in FaceMath.OVAL) { l = min(l, face.x(i)); rr = max(rr, face.x(i)) }
        val grow = (rr - l) * 0.03f
        // uv of the photo → uv of the rect, which is what fillPolygon samples.
        fun local(idx: IntArray, by: Float): Pair<FloatArray, FloatArray> {
            val mx = idx.map { face.x(it) }.average().toFloat()
            val my = idx.map { face.y(it) }.average().toFloat()
            val xs = FloatArray(idx.size)
            val ys = FloatArray(idx.size)
            for ((k, i) in idx.withIndex()) {
                var dx = face.x(i) - mx
                var dy = face.y(i) - my
                val len = hypot(dx, dy)
                if (len > 0f && by > 0f) { dx *= (len + by) / len; dy *= (len + by) / len }
                xs[k] = ((mx + dx) * w - rect[0]) / rw
                ys[k] = ((my + dy) * h - rect[1]) / rh
            }
            return xs to ys
        }
        local(FaceMath.OVAL, 0f).let { (xs, ys) -> FaceMath.fillPolygon(oval, rw, rh, xs, ys, 1f) }
        for (idx in listOf(FaceMath.EYE_L, FaceMath.EYE_R, FaceMath.BROW_L, FaceMath.BROW_R, FaceMath.LIPS_OUTER)) {
            local(idx, grow).let { (xs, ys) -> FaceMath.fillPolygon(skip, rw, rh, xs, ys, 1f) }
        }
        return FloatArray(rw * rh) { oval[it] * (1f - skip[it]) }
    }

    /**
     * Shine reduction in place: a pixel brighter than its surroundings ([blur]) by 0.04..0.15 luma and of low saturation
     * (< 0.2..0.45) moves toward the blur by 0.8 × [amount] × that weight × [weight]. Returns the number of changed pixels.
     */
    fun reduceShine(px: IntArray, blur: IntArray, weight: FloatArray, amount: Float): Int {
        val k = 0.8f * amount.coerceIn(0f, 1f)
        if (k <= 0f) return 0
        var changed = 0
        for (i in px.indices) {
            val wt0 = weight[i]
            if (wt0 <= 0f) continue
            val p = px[i]
            val q = blur[i]
            val l = (0.2126f * r(p) + 0.7152f * g(p) + 0.0722f * b(p)) / 255f
            val lb = (0.2126f * r(q) + 0.7152f * g(q) + 0.0722f * b(q)) / 255f
            val mx = max(r(p), max(g(p), b(p))) / 255f
            val mn = min(r(p), min(g(p), b(p))) / 255f
            val sat = (mx - mn) / (mx + 1e-6f)
            val t = k * wt0 * smoothstep(0.04f, 0.15f, l - lb) * (1f - smoothstep(0.2f, 0.45f, sat))
            if (t <= 0f) continue
            val nr = (r(p) + (r(q) - r(p)) * t).roundToInt()
            val ng = (g(p) + (g(q) - g(p)) * t).roundToInt()
            val nb = (b(p) + (b(q) - b(p)) * t).roundToInt()
            if (nr != r(p) || ng != g(p) || nb != b(p)) {
                px[i] = pack((p ushr 24) and 0xFF, nr, ng, nb)
                changed++
            }
        }
        return changed
    }

    /** The eye opening (EYE_L or EYE_R ring) as 0 / 1 over the patch [rect] (photo px), for [fixRedEye]'s allow mask. */
    fun eyeOpening(face: Face, right: Boolean, rect: IntArray, w: Int, h: Int): FloatArray {
        val rw = rect[2] - rect[0]
        val rh = rect[3] - rect[1]
        val idx = if (right) FaceMath.EYE_R else FaceMath.EYE_L
        val xs = FloatArray(idx.size) { (face.x(idx[it]) * w - rect[0]) / rw }
        val ys = FloatArray(idx.size) { (face.y(idx[it]) * h - rect[1]) / rh }
        return FloatArray(rw * rh).also { FaceMath.fillPolygon(it, rw, rh, xs, ys, 1f) }
    }

    /**
     * Patch pixels that keep only what a retouch changed: changed pixels opaque, the rest fully transparent, so the patch
     * never covers later clone / heal strokes or softens untouched detail when stretched over a full-resolution export.
     */
    fun changedOnly(before: IntArray, after: IntArray): IntArray =
        IntArray(after.size) { i -> if (after[i] == before[i]) 0 else (after[i] and 0xFFFFFF) or (0xFF shl 24) }

    /** True when face-restoration patches are drawn over the photo (they sit above removal patches, hiding a retouch). */
    fun hiddenByRestore(restore: RestoreState): Boolean = restore.patches.isNotEmpty() && restore.strength > 0f

    /** [patches] without those of [kind], then [added]: a second run of a one-tap retouch replaces, never stacks. */
    fun replaceKind(patches: List<RemovalPatch>, kind: String, added: List<RemovalPatch>): List<RemovalPatch> =
        patches.filter { it.kind != kind } + added
}
