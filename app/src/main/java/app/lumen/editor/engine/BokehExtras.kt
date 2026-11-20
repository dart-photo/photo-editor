package app.lumen.editor.engine

import app.lumen.editor.engine.ai.SegmenterMath
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * CPU helpers for the bokeh pass (06 §6.5 steps 3–4), run once per photo + subject mask on the field grid:
 * point lights the shader draws as shaped bokeh balls, and the photo with the subject filled in from its surroundings
 * ("pull-push") so a blurred background does not pick up the subject's colour.
 */
object BokehExtras {
    /** Floats per light: u, v (source uv), r, g, b (0..1), depth (0..1, 255 = nearest; set by [attachDepth]). */
    const val STRIDE = 6
    const val MAX_LIGHTS = 16

    private const val MIN_LUMA = 0.75f
    private const val MIN_CONTRAST = 0.25f
    // A point light fills only a small part of its neighbourhood; a bright sky or wall fills most of it.
    private const val MAX_BRIGHT_FRACTION = 0.25f

    private fun luma(p: Int) = (0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)) / 255f

    /** Small bright spots that stand out from their surroundings, strongest first, at most [max]. */
    fun detectLights(argb: IntArray, w: Int, h: Int, max: Int = MAX_LIGHTS): FloatArray {
        if (w <= 0 || h <= 0 || argb.size < w * h || max <= 0) return FloatArray(0)
        val n = w * h
        val l = FloatArray(n) { luma(argb[it]) }
        val r = max(4, (min(w, h) * 0.03f).roundToInt())
        val mean = SegmenterMath.boxMean(l, w, h, r)
        val brightFraction = SegmenterMath.boxMean(FloatArray(n) { if (l[it] >= MIN_LUMA) 1f else 0f }, w, h, r)
        val candidates = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val li = l[i]
            if (li < MIN_LUMA || li - mean[i] < MIN_CONTRAST || brightFraction[i] > MAX_BRIGHT_FRACTION) continue
            var peak = true
            loop@ for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if ((dx == 0 && dy == 0) || xx !in 0 until w || yy !in 0 until h) continue
                if (l[yy * w + xx] > li) { peak = false; break@loop }
            }
            if (peak) candidates += i
        }
        candidates.sortByDescending { l[it] - mean[it] }
        val minDist2 = (2 * r) * (2 * r)
        val kept = ArrayList<Int>()
        for (c in candidates) {
            if (kept.size >= max) break
            val cx = c % w; val cy = c / w
            if (kept.any { val dx = it % w - cx; val dy = it / w - cy; dx * dx + dy * dy < minDist2 }) continue
            kept += c
        }
        val out = FloatArray(kept.size * STRIDE)
        kept.forEachIndexed { k, c ->
            val cx = c % w; val cy = c / w
            // Centroid and mean colour of the bright pixels around the peak, so a blob is placed at its middle.
            var sx = 0f; var sy = 0f; var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
            for (dy in -2..2) for (dx in -2..2) {
                val xx = cx + dx; val yy = cy + dy
                if (xx !in 0 until w || yy !in 0 until h) continue
                val i = yy * w + xx
                if (l[i] < MIN_LUMA) continue
                val p = argb[i]
                sx += xx + 0.5f; sy += yy + 0.5f; sw += 1f
                sr += ((p shr 16) and 255) / 255f; sg += ((p shr 8) and 255) / 255f; sb += (p and 255) / 255f
            }
            out[k * STRIDE] = sx / sw / w
            out[k * STRIDE + 1] = sy / sw / h
            out[k * STRIDE + 2] = sr / sw
            out[k * STRIDE + 3] = sg / sw
            out[k * STRIDE + 4] = sb / sw
        }
        return out
    }

    /** Copy of [lights] with each depth read from the field's red channel at the light. */
    fun attachDepth(lights: FloatArray, field: BokehField): FloatArray {
        val out = lights.copyOf()
        val red = ByteArray(field.width * field.height) { field.rgba[it * 4] }
        for (k in 0 until out.size / STRIDE) {
            out[k * STRIDE + 5] = BokehFieldMath.sample(red, field.width, field.height, out[k * STRIDE], out[k * STRIDE + 1]) / 255f
        }
        return out
    }

    /**
     * [argb] with every pixel under (or within 2 px of) the subject replaced by colour pulled in from the known
     * background (pull-push pyramid). Null when there is no subject or nothing is known.
     */
    fun pullPushFill(argb: IntArray, w: Int, h: Int, subject: ByteArray?): IntArray? {
        if (subject == null || w <= 0 || h <= 0 || subject.size < w * h || argb.size < w * h) return null
        val n = w * h
        // Dilate by 2 px so the soft mask edge, which still holds subject colour, is refilled too.
        val unknown = BooleanArray(n)
        var anyUnknown = false
        for (y in 0 until h) for (x in 0 until w) {
            if ((subject[y * w + x].toInt() and 255) <= 25) continue
            anyUnknown = true
            for (dy in -2..2) for (dx in -2..2) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) unknown[yy * w + xx] = true
            }
        }
        if (!anyUnknown || unknown.all { it }) return null

        // Level 0: premultiplied colour (rgb * weight) and weight.
        val cs = ArrayList<FloatArray>()
        val ws = ArrayList<FloatArray>()
        val dims = ArrayList<IntArray>()
        cs += FloatArray(n * 3).also { c ->
            for (i in 0 until n) if (!unknown[i]) {
                val p = argb[i]
                c[i * 3] = ((p shr 16) and 255) / 255f; c[i * 3 + 1] = ((p shr 8) and 255) / 255f; c[i * 3 + 2] = (p and 255) / 255f
            }
        }
        ws += FloatArray(n) { if (unknown[it]) 0f else 1f }
        dims += intArrayOf(w, h)
        // Pull: average known colour down to 1×1.
        while (dims.last()[0] > 1 || dims.last()[1] > 1) {
            val (pw, ph) = dims.last()
            val nw = (pw + 1) / 2; val nh = (ph + 1) / 2
            val pc = cs.last(); val pwt = ws.last()
            val c = FloatArray(nw * nh * 3); val wt = FloatArray(nw * nh)
            for (y in 0 until nh) for (x in 0 until nw) {
                var cr = 0f; var cg = 0f; var cb = 0f; var sw = 0f
                for (dy in 0..1) for (dx in 0..1) {
                    val xx = min(pw - 1, x * 2 + dx); val yy = min(ph - 1, y * 2 + dy)
                    val i = yy * pw + xx
                    cr += pc[i * 3]; cg += pc[i * 3 + 1]; cb += pc[i * 3 + 2]; sw += pwt[i]
                }
                val o = y * nw + x
                if (sw > 0f) {
                    val a = min(sw, 1f) / sw
                    c[o * 3] = cr * a; c[o * 3 + 1] = cg * a; c[o * 3 + 2] = cb * a
                }
                wt[o] = min(sw, 1f)
            }
            cs += c; ws += wt; dims += intArrayOf(nw, nh)
        }
        // Push: fill each level's missing weight from the (already filled) coarser level, bilinearly.
        for (lv in cs.size - 2 downTo 0) {
            val (fw, fh) = dims[lv]; val (cw, ch) = dims[lv + 1]
            val fc = cs[lv]; val fwt = ws[lv]; val cc = cs[lv + 1]
            for (y in 0 until fh) for (x in 0 until fw) {
                val i = y * fw + x
                val miss = 1f - fwt[i]
                if (miss <= 0f) continue
                val gx = ((x + 0.5f) / 2f - 0.5f).coerceIn(0f, (cw - 1).toFloat())
                val gy = ((y + 0.5f) / 2f - 0.5f).coerceIn(0f, (ch - 1).toFloat())
                val x0 = gx.toInt(); val y0 = gy.toInt(); val x1 = min(cw - 1, x0 + 1); val y1 = min(ch - 1, y0 + 1)
                val tx = gx - x0; val ty = gy - y0
                for (k in 0..2) {
                    val a = cc[(y0 * cw + x0) * 3 + k] * (1 - tx) + cc[(y0 * cw + x1) * 3 + k] * tx
                    val b = cc[(y1 * cw + x0) * 3 + k] * (1 - tx) + cc[(y1 * cw + x1) * 3 + k] * tx
                    fc[i * 3 + k] += miss * (a * (1 - ty) + b * ty)
                }
                fwt[i] = 1f
            }
        }
        val c0 = cs[0]
        return IntArray(n) { i ->
            if (!unknown[i]) argb[i] else {
                val r = (c0[i * 3] * 255f).roundToInt().coerceIn(0, 255)
                val g = (c0[i * 3 + 1] * 255f).roundToInt().coerceIn(0, 255)
                val b = (c0[i * 3 + 2] * 255f).roundToInt().coerceIn(0, 255)
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
