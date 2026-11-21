package app.lumen.editor.engine

import app.lumen.editor.model.CloneStroke
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure-Kotlin clone stamp / healing brush / concealer on ARGB pixels. */
object CloneMath {
    private const val MAX_HEAL_BLUR = 24
    private const val MAX_CONCEAL_BLUR = 64

    /** Heal strokes up to this radius (px) use the outside-only surrounding level. */
    private const val SPOT_RADIUS = 16f

    /** Concealer: surrounding skin tone (large blur) plus this much of the fine texture of the pixel itself. */
    private const val CONCEAL_TEXTURE = 0.7f

    fun clampStroke(s: CloneStroke): CloneStroke {
        val pts = ArrayList<Float>(s.points.size)
        var i = 0
        while (i + 1 < s.points.size) {
            val x = s.points[i]
            val y = s.points[i + 1]
            if (x.isFinite() && y.isFinite()) { pts.add(x); pts.add(y) }
            i += 2
        }
        return s.copy(
            mode = if (s.mode == "heal" || s.mode == "conceal" || s.mode == "hair") s.mode else "clone",
            width = if (s.width.isFinite()) s.width.coerceIn(0.005f, 0.3f) else 0.05f,
            hardness = if (s.hardness.isFinite()) s.hardness.coerceIn(0f, 1f) else 0.5f,
            dx = if (s.dx.isFinite()) s.dx.coerceIn(-2f, 2f) else 0f,
            dy = if (s.dy.isFinite()) s.dy.coerceIn(-2f, 2f) else 0f,
            points = pts,
        )
    }

    fun apply(pixels: IntArray, w: Int, h: Int, strokes: List<CloneStroke>) {
        if (w <= 0 || h <= 0 || pixels.size < w * h) return
        for (raw in strokes) {
            val s = clampStroke(raw)
            // Grow-hair strokes (13 B12) paint strands instead of copying pixels.
            if (s.points.size >= 2) { if (s.mode == "hair") HairGrow.draw(pixels, w, h, s) else applyStroke(pixels, w, h, s) }
        }
    }

    private fun applyStroke(px: IntArray, w: Int, h: Int, s: CloneStroke) {
        val radius = max(0.5f, s.width * min(w, h) * 0.5f)
        // Only the stroke's bounding box is touched, so cost scales with the stroke, not the image.
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var i = 0
        while (i + 1 < s.points.size) {
            val x = s.points[i] * w
            val y = s.points[i + 1] * h
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
            i += 2
        }
        val x0 = max(0, floor(minX - radius).toInt())
        val y0 = max(0, floor(minY - radius).toInt())
        val x1 = min(w - 1, ceil(maxX + radius).toInt())
        val y1 = min(h - 1, ceil(maxY + radius).toInt())
        if (x1 < x0 || y1 < y0) return
        val bw = x1 - x0 + 1
        val bh = y1 - y0 + 1

        val cov = FloatArray(bw * bh)
        val spacing = max(1f, radius * 0.25f)
        fun dab(cx: Float, cy: Float) {
            val ax = max(x0, floor(cx - radius).toInt())
            val bx = min(x1, ceil(cx + radius).toInt())
            val ay = max(y0, floor(cy - radius).toInt())
            val by = min(y1, ceil(cy + radius).toInt())
            for (y in ay..by) for (x in ax..bx) {
                val t = hypot(x + 0.5f - cx, y + 0.5f - cy) / radius
                val wgt = falloff(t, s.hardness)
                val k = (y - y0) * bw + (x - x0)
                if (wgt > cov[k]) cov[k] = wgt
            }
        }
        dab(s.points[0] * w, s.points[1] * h)
        i = 2
        while (i + 1 < s.points.size) {
            val ax = s.points[i - 2] * w; val ay = s.points[i - 1] * h
            val bx = s.points[i] * w; val by = s.points[i + 1] * h
            val len = hypot(bx - ax, by - ay)
            val steps = max(1, ceil(len / spacing).toInt())
            for (k in 1..steps) {
                val f = k.toFloat() / steps
                dab(ax + (bx - ax) * f, ay + (by - ay) * f)
            }
            i += 2
        }

        // The concealer reads only the pixel itself and its surroundings, so the offset does not apply.
        val conceal = s.mode == "conceal"
        val ox = if (conceal) 0 else (s.dx * w).roundToInt()
        val oy = if (conceal) 0 else (s.dy * h).roundToInt()
        fun clampX(x: Int) = if (x < 0) 0 else if (x >= w) w - 1 else x
        fun clampY(y: Int) = if (y < 0) 0 else if (y >= h) h - 1 else y

        // Healed colour is texture(src) + blur(dst) - blur(src); clone is just texture(src).
        var lowDiff: Array<IntArray>? = null
        var pad = 0
        var gridW = 0
        if (s.mode == "heal") {
            // Spot-sized strokes (blemish removal) read the surrounding level from OUTSIDE the stroke: a window that fits
            // inside the stroke would just measure the spot itself and hand its colour back.
            val spot = radius <= SPOT_RADIUS
            pad = if (spot) ceil(radius * 1.5f).toInt().coerceIn(2, MAX_HEAL_BLUR) else (radius * 0.5f).toInt().coerceIn(2, MAX_HEAL_BLUR)
            val gw = bw + 2 * pad
            gridW = gw
            val gh = bh + 2 * pad
            val dst = IntArray(gw * gh)
            val src = IntArray(gw * gh)
            for (gy in 0 until gh) for (gx in 0 until gw) {
                val x = x0 + gx - pad
                val y = y0 + gy - pad
                dst[gy * gw + gx] = px[clampY(y) * w + clampX(x)]
                src[gy * gw + gx] = px[clampY(y + oy) * w + clampX(x + ox)]
            }
            // 256 where the stroke does not touch, else 0; the weighted mean of those pixels is the outside level.
            val outside = IntArray(gw * gh) { i ->
                val bxp = i % gw - pad
                val byp = i / gw - pad
                if (bxp in 0 until bw && byp in 0 until bh && cov[byp * bw + bxp] > 0f) 0 else 256
            }
            val outsideSum = if (spot) boxBlur(outside, gw, gh, pad) else null
            lowDiff = Array(3) { ch ->
                val dc = channel(dst, ch)
                var d = boxBlur(dc, gw, gh, pad)
                if (outsideSum != null) {
                    val num = boxBlur(IntArray(dc.size) { dc[it] * outside[it] }, gw, gh, pad)
                    // Where (almost) nothing lies outside the stroke, the plain blur stays.
                    d = IntArray(d.size) { if (outsideSum[it] >= 8) (num[it].toLong() / outsideSum[it]).toInt() else d[it] }
                }
                val sr = boxBlur(channel(src, ch), gw, gh, pad)
                IntArray(d.size) { d[it] - sr[it] }
            }
        }

        // Concealer colour per channel on the padded grid: blur(dst, ~1.5 r) + (dst - blur(dst, ~0.25 r)) * 0.7.
        var concealed: Array<IntArray>? = null
        if (conceal) {
            val big = ceil(radius * 1.5f).toInt().coerceIn(2, MAX_CONCEAL_BLUR)
            val small = (radius * 0.25f).roundToInt().coerceIn(1, big)
            pad = big
            val gw = bw + 2 * pad
            gridW = gw
            val gh = bh + 2 * pad
            val dst = IntArray(gw * gh)
            for (gy in 0 until gh) for (gx in 0 until gw) dst[gy * gw + gx] = px[clampY(y0 + gy - pad) * w + clampX(x0 + gx - pad)]
            concealed = Array(3) { ch ->
                val c = channel(dst, ch)
                val low = boxBlur(c, gw, gh, big)
                val fine = boxBlur(c, gw, gh, small)
                IntArray(c.size) { (low[it] + (c[it] - fine[it]) * CONCEAL_TEXTURE).roundToInt() }
            }
        }

        // Compute into a buffer first: the source may overlap the destination box.
        val out = IntArray(bw * bh)
        for (y in y0..y1) for (x in x0..x1) {
            val k = (y - y0) * bw + (x - x0)
            val c = cov[k]
            val dstC = px[y * w + x]
            if (c <= 0f) { out[k] = dstC; continue }
            val srcC = px[clampY(y + oy) * w + clampX(x + ox)]
            var r = (srcC shr 16) and 0xFF
            var g = (srcC shr 8) and 0xFF
            var b = srcC and 0xFF
            val ld = lowDiff
            val cc = concealed
            if (cc != null) {
                val gi = (y - y0 + pad) * gridW + (x - x0 + pad)
                r = cc[0][gi].coerceIn(0, 255)
                g = cc[1][gi].coerceIn(0, 255)
                b = cc[2][gi].coerceIn(0, 255)
            } else if (ld != null) {
                val gi = (y - y0 + pad) * gridW + (x - x0 + pad)
                r = (r + ld[0][gi]).coerceIn(0, 255)
                g = (g + ld[1][gi]).coerceIn(0, 255)
                b = (b + ld[2][gi]).coerceIn(0, 255)
            }
            val dr = (dstC shr 16) and 0xFF
            val dg = (dstC shr 8) and 0xFF
            val db = dstC and 0xFF
            val nr = (dr + (r - dr) * c).roundToInt()
            val ng = (dg + (g - dg) * c).roundToInt()
            val nb = (db + (b - db) * c).roundToInt()
            out[k] = (dstC and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
        for (y in y0..y1) System.arraycopy(out, (y - y0) * bw, px, y * w + x0, bw)
    }

    private fun falloff(t: Float, hardness: Float): Float {
        if (t >= 1f) return 0f
        if (t <= hardness) return 1f
        val s = (1f - t) / (1f - hardness)
        return s * s * (3f - 2f * s)
    }

    private fun channel(argb: IntArray, ch: Int): IntArray {
        val shift = when (ch) { 0 -> 16; 1 -> 8; else -> 0 }
        return IntArray(argb.size) { (argb[it] shr shift) and 0xFF }
    }

    /** Separable box blur with clamped edges and radius [r]; sliding sums keep it O(n). */
    private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val win = 2 * r + 1
        val tmp = IntArray(src.size)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            for (k in -r..r) sum += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / win
                sum += src[row + (x + r + 1).coerceAtMost(w - 1)] - src[row + (x - r).coerceAtLeast(0)]
            }
        }
        val out = IntArray(src.size)
        for (x in 0 until w) {
            var sum = 0
            for (k in -r..r) sum += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / win
                sum += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
            }
        }
        return out
    }
}
