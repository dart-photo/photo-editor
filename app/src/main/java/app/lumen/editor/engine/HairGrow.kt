package app.lumen.editor.engine

import app.lumen.editor.model.CloneStroke
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Colour and strand direction measured next to a grow-hair stroke. [angle] in radians, image space (y down). */
data class GrowSample(val color: Long, val angle: Float)

/**
 * Grow hair (13 B12): short curved strands laid over a painted area, procedural so a stroke ([CloneStroke] mode "hair")
 * redraws identically at preview and export size. Every random number is drawn in units of the image short side, from the
 * stroke's own seed, so only the pixel grid changes with the resolution. Pure Kotlin (no android.*).
 */
object HairGrow {
    /** Strand length: 1.4 × the brush radius, at most this (fraction of the short side). */
    private const val MAX_LEN = 0.06f
    private const val THICK = 0.0018f
    private const val MIN_THICK_PX = 0.7f
    /** Share of the painted area the strands cover. */
    private const val COVER = 0.35f
    private const val MAX_STRANDS = 3000

    fun draw(px: IntArray, w: Int, h: Int, s: CloneStroke) {
        if (w <= 0 || h <= 0 || px.size < w * h || s.points.size < 2) return
        val short = min(w, h).toFloat()
        // Path in short-side units.
        val pts = FloatArray(s.points.size / 2 * 2) { i -> if (i % 2 == 0) s.points[i] * w / short else s.points[i] * h / short }
        val r = max(0.5f / short, s.width * 0.5f)
        val len = min(MAX_LEN, 1.4f * r)
        val thickPx = max(MIN_THICK_PX, THICK * short)
        val cum = FloatArray(pts.size / 2)
        for (k in 1 until cum.size) cum[k] = cum[k - 1] + hypot(pts[k * 2] - pts[k * 2 - 2], pts[k * 2 + 1] - pts[k * 2 - 1])
        val pathLen = cum.last()
        val area = pathLen * 2f * r + Math.PI.toFloat() * r * r
        val count = min(MAX_STRANDS, (COVER * area / (len * THICK)).roundToInt().coerceAtLeast(1))
        val rnd = java.util.Random(s.seed.toLong())
        val cr = ((s.color shr 16) and 255).toFloat()
        val cg = ((s.color shr 8) and 255).toFloat()
        val cb = (s.color and 255).toFloat()
        val rPx = r * short
        val ptsPx = FloatArray(pts.size) { pts[it] * short }
        repeat(count) {
            // Root: a point along the path plus an offset inside the brush disc.
            val along = rnd.nextFloat() * pathLen
            var seg = 0
            while (seg < cum.size - 2 && cum[seg + 1] < along) seg++
            val segLen = if (cum.size > 1) cum[seg + 1] - cum[seg] else 0f
            val f = if (segLen > 0f) ((along - cum[seg]) / segLen).coerceIn(0f, 1f) else 0f
            val bx = if (cum.size > 1) pts[seg * 2] + (pts[seg * 2 + 2] - pts[seg * 2]) * f else pts[0]
            val by = if (cum.size > 1) pts[seg * 2 + 1] + (pts[seg * 2 + 3] - pts[seg * 2 + 1]) * f else pts[1]
            var ox: Float
            var oy: Float
            do {
                ox = rnd.nextFloat() * 2f - 1f
                oy = rnd.nextFloat() * 2f - 1f
            } while (ox * ox + oy * oy > 1f)
            val a = s.angle + rnd.nextGaussian().toFloat() * 0.12f
            val bend = rnd.nextGaussian().toFloat() * 0.5f
            val l = len * (0.6f + 0.6f * rnd.nextFloat())
            val shade = 0.82f + 0.36f * rnd.nextFloat()
            val opacity = 0.5f + 0.35f * rnd.nextFloat()
            strand(
                px, w, h, ptsPx, rPx, (bx + ox * r) * short, (by + oy * r) * short, a, bend, l * short, thickPx,
                (cr * shade).coerceIn(0f, 255f), (cg * shade).coerceIn(0f, 255f), (cb * shade).coerceIn(0f, 255f), opacity,
            )
        }
    }

    /** One strand: a parabola of length [len] px through (cx, cy) along [a], bent by [bend]; faded out at the brush edge. */
    private fun strand(
        px: IntArray, w: Int, h: Int, path: FloatArray, rPx: Float, cx: Float, cy: Float, a: Float, bend: Float, len: Float,
        thick: Float, r: Float, g: Float, b: Float, opacity: Float,
    ) {
        val dx = cos(a)
        val dy = sin(a)
        val half = thick / 2f
        val reach = len / 2f + abs(bend) * len * 0.25f + half + 1f
        val x0 = max(0, floor(cx - reach).toInt())
        val x1 = min(w - 1, ceil(cx + reach).toInt())
        val y0 = max(0, floor(cy - reach).toInt())
        val y1 = min(h - 1, ceil(cy + reach).toInt())
        if (x1 < x0 || y1 < y0) return
        val bw = x1 - x0 + 1
        val cov = FloatArray(bw * (y1 - y0 + 1))
        val steps = max(2, ceil(len / 0.5f).toInt())
        for (k in 0..steps) {
            val u = k.toFloat() / steps - 0.5f
            val off = bend * len * (u * u - 0.25f)
            val sx = cx + dx * u * len - dy * off
            val sy = cy + dy * u * len + dx * off
            val ax = max(x0, floor(sx - half - 1f).toInt())
            val bx = min(x1, ceil(sx + half + 1f).toInt())
            val ay = max(y0, floor(sy - half - 1f).toInt())
            val by = min(y1, ceil(sy + half + 1f).toInt())
            for (y in ay..by) for (x in ax..bx) {
                val c = (half + 0.5f - hypot(x + 0.5f - sx, y + 0.5f - sy)).coerceIn(0f, 1f)
                val i = (y - y0) * bw + (x - x0)
                if (c > cov[i]) cov[i] = c
            }
        }
        for (i in cov.indices) {
            val c = cov[i]
            if (c <= 0f) continue
            val x = x0 + i % bw
            val y = y0 + i / bw
            // Brush edge: full inside 70 % of the radius, gone at the radius, so nothing is drawn outside the stroke.
            val q = distToPath(x + 0.5f, y + 0.5f, path) / rPx
            val edge = 1f - smoothstep(0.7f, 1f, q)
            val al = c * opacity * edge
            if (al <= 0f) continue
            val j = y * w + x
            val p = px[j]
            val nr = (((p shr 16) and 255) + (r - ((p shr 16) and 255)) * al).roundToInt()
            val ng = (((p shr 8) and 255) + (g - ((p shr 8) and 255)) * al).roundToInt()
            val nb = ((p and 255) + (b - (p and 255)) * al).roundToInt()
            px[j] = (p and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
    }

    /**
     * Colour and direction of the hair next to a stroke ([points] source uv, [width] fraction of the short side): pixels within
     * 3 brush radii whose [hair] weight is above 0.5 (all pixels when null). Direction = across the dominant luma gradient
     * (structure tensor, gradients only between hair pixels); colour = per-channel median of the nearest quarter. Null when
     * fewer than 8 hair pixels are near.
     */
    fun analyse(px: IntArray, w: Int, h: Int, hair: FloatArray?, points: List<Float>, width: Float): GrowSample? {
        if (w <= 2 || h <= 2 || points.size < 2) return null
        val short = min(w, h).toFloat()
        val path = FloatArray(points.size / 2 * 2) { i -> if (i % 2 == 0) points[i] * w else points[i] * h }
        val ring = 3f * max(1f, width * short * 0.5f) + 2f
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (k in 0 until path.size / 2) {
            minX = min(minX, path[k * 2]); maxX = max(maxX, path[k * 2]); minY = min(minY, path[k * 2 + 1]); maxY = max(maxY, path[k * 2 + 1])
        }
        val x0 = max(1, floor(minX - ring).toInt())
        val x1 = min(w - 2, ceil(maxX + ring).toInt())
        val y0 = max(1, floor(minY - ring).toInt())
        val y1 = min(h - 2, ceil(maxY + ring).toInt())
        if (x1 < x0 || y1 < y0) return null
        fun isHair(i: Int) = hair == null || hair[i] > 0.5f
        fun lum(p: Int) = (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
        val near = ArrayList<Pair<Float, Int>>()
        var jxx = 0f
        var jxy = 0f
        var jyy = 0f
        for (y in y0..y1) for (x in x0..x1) {
            val i = y * w + x
            if (!isHair(i)) continue
            val d = distToPath(x + 0.5f, y + 0.5f, path)
            if (d > ring) continue
            near += d to px[i]
            if (isHair(i - 1) && isHair(i + 1) && isHair(i - w) && isHair(i + w)) {
                val gx = lum(px[i + 1]) - lum(px[i - 1])
                val gy = lum(px[i + w]) - lum(px[i - w])
                jxx += gx * gx; jxy += gx * gy; jyy += gy * gy
            }
        }
        if (near.size < 8) return null
        val dir = HairLook.strandDir(jxx, jxy, jyy)
        val angle = if (dir == null) (Math.PI / 2).toFloat() else kotlin.math.atan2(dir[1], dir[0])
        near.sortBy { it.first }
        val take = near.subList(0, max(1, near.size / 4))
        fun median(shift: Int): Long {
            val v = take.map { (it.second shr shift) and 255 }.sorted()
            return v[v.size / 2].toLong()
        }
        val color = (0xFFL shl 24) or (median(16) shl 16) or (median(8) shl 8) or median(0)
        return GrowSample(color, angle)
    }

    /** Distance from (x, y) to a polyline (x0, y0, x1, y1 …); a single point is a point. */
    private fun distToPath(x: Float, y: Float, p: FloatArray): Float {
        if (p.size < 4) return hypot(x - p[0], y - p[1])
        var best = Float.MAX_VALUE
        var k = 0
        while (k + 3 < p.size) {
            val ax = p[k]; val ay = p[k + 1]
            val ex = p[k + 2] - ax; val ey = p[k + 3] - ay
            val l2 = ex * ex + ey * ey
            val t = if (l2 > 0f) (((x - ax) * ex + (y - ay) * ey) / l2).coerceIn(0f, 1f) else 0f
            best = min(best, hypot(x - ax - ex * t, y - ay - ey * t))
            k += 2
        }
        return best
    }

    private fun abs(v: Float) = if (v < 0f) -v else v

    private fun smoothstep(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
