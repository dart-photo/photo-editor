package app.lumen.editor.engine

import app.lumen.editor.model.Reshape
import app.lumen.editor.model.WarpState
import app.lumen.editor.model.WarpStroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Displacement field for liquify and reshape, in SOURCE uv. Pure Kotlin so it can be unit-tested. */
object WarpField {
    const val SIZE = 256

    /** Largest |offset| in source uv; stops piled-up strokes from sampling far outside the image. */
    const val MAX_OFFSET = 0.5f

    private const val MIN_RADIUS = 0.01f
    private const val MAX_RADIUS = 0.4f
    private const val MAX_STAMPS_PER_STROKE = 1024
    // Per-stamp share for bloat/pinch; the overlay re-stamps every 80 ms while held, so ~1 s doubles the centre.
    private const val RADIAL_GAIN = 0.08f
    private val MODES = setOf("push", "bloat", "pinch", "restore")

    fun clampStroke(s: WarpStroke): WarpStroke {
        val pts = ArrayList<Float>(s.points.size)
        var i = 0
        while (i + 1 < s.points.size) {
            val x = s.points[i]
            val y = s.points[i + 1]
            // Drop the whole pair: a lone coordinate would shift every later point.
            if (x.isFinite() && y.isFinite()) { pts.add(x); pts.add(y) }
            i += 2
        }
        return s.copy(
            mode = if (s.mode in MODES) s.mode else "push",
            radius = if (s.radius.isNaN()) 0.08f else min(MAX_RADIUS, max(MIN_RADIUS, s.radius)),
            strength = if (s.strength.isNaN()) 0.5f else min(1f, max(0f, s.strength)),
            points = pts,
        )
    }

    /** SIZE*SIZE*2 backward offsets: the pixel at grid uv samples the source at uv + offset. */
    fun build(warp: WarpState, srcAspect: Float): FloatArray {
        val f = FloatArray(SIZE * SIZE * 2)
        if (warp.strokes.isEmpty() && warp.reshapes.isEmpty()) return f
        // Distances are measured in units of the source short side so circles stay round.
        val (sx, sy) = scales(srcAspect)
        val scratch = if (warp.strokes.isEmpty()) f else FloatArray(f.size)
        for (raw in warp.strokes) stroke(f, scratch, clampStroke(raw), sx, sy)
        for (r in warp.reshapes) reshape(f, r, sx, sy)
        return f
    }

    private fun stroke(f: FloatArray, scratch: FloatArray, s: WarpStroke, sx: Float, sy: Float) {
        val pts = s.points
        if (pts.size < 2) return
        val step = max(s.radius * 0.3f, 1.5f / SIZE)
        var px = pts[0]
        var py = pts[1]
        var stamps = 1
        stampAt(f, scratch, s, px, py, 0f, 0f, sx, sy)
        var i = 2
        while (i + 1 < pts.size && stamps < MAX_STAMPS_PER_STROKE) {
            val x = pts[i]
            val y = pts[i + 1]
            i += 2
            val dx = x - px
            val dy = y - py
            val len = hypot(dx * sx, dy * sy)
            val n = max(1, ceil(len / step).toInt())
            for (k in 1..n) {
                if (stamps >= MAX_STAMPS_PER_STROKE) break
                // Each sub-stamp carries 1/n of the movement so the total equals the finger travel.
                stampAt(f, scratch, s, px + dx * k / n, py + dy * k / n, dx / n, dy / n, sx, sy)
                stamps++
            }
            px = x
            py = y
        }
    }

    private fun stampAt(f: FloatArray, scratch: FloatArray, s: WarpStroke, cx: Float, cy: Float, mx: Float, my: Float, sx: Float, sy: Float) {
        val r = s.radius
        // Far-off points cannot touch the grid; also keeps the Float->Int conversions sane.
        if (cx < -1f || cx > 2f || cy < -1f || cy > 2f) return
        val x0 = max(0, floor((cx - r / sx) * SIZE).toInt())
        val x1 = min(SIZE - 1, ceil((cx + r / sx) * SIZE).toInt())
        val y0 = max(0, floor((cy - r / sy) * SIZE).toInt())
        val y1 = min(SIZE - 1, ceil((cy + r / sy) * SIZE).toInt())
        val push = s.mode == "push"
        if (push) {
            if (mx == 0f && my == 0f) return
            // Snapshot the stamp area plus the reach of this step: the new offsets read the old ones.
            val m = ceil(max(abs(mx), abs(my)) * SIZE).toInt() + 2
            for (y in max(0, y0 - m)..min(SIZE - 1, y1 + m)) {
                val a = (y * SIZE + max(0, x0 - m)) * 2
                val b = (y * SIZE + min(SIZE - 1, x1 + m)) * 2 + 2
                System.arraycopy(f, a, scratch, a, b - a)
            }
        }
        for (y in y0..y1) {
            val v = (y + 0.5f) / SIZE
            for (x in x0..x1) {
                val u = (x + 0.5f) / SIZE
                val ddx = (u - cx) * sx
                val ddy = (v - cy) * sy
                val d = sqrt(ddx * ddx + ddy * ddy)
                if (d >= r) continue
                val q = d / r
                val fall = (1f - q * q) * (1f - q * q)
                val idx = (y * SIZE + x) * 2
                val k = s.strength * fall
                when (s.mode) {
                    "push" -> {
                        // Compose with what is already there, so content keeps moving with the finger.
                        val ex = -mx * k
                        val ey = -my * k
                        f[idx] = 0f
                        f[idx + 1] = 0f
                        add(f, idx, ex + sample(scratch, u + ex, v + ey, 0), ey + sample(scratch, u + ex, v + ey, 1))
                    }
                    "bloat" -> add(f, idx, (cx - u) * k * RADIAL_GAIN, (cy - v) * k * RADIAL_GAIN)
                    "pinch" -> add(f, idx, (u - cx) * k * RADIAL_GAIN, (v - cy) * k * RADIAL_GAIN)
                    else -> {
                        f[idx] *= 1f - k
                        f[idx + 1] *= 1f - k
                    }
                }
            }
        }
    }

    private fun reshape(f: FloatArray, r: Reshape, sx: Float, sy: Float) {
        if (!(r.cx.isFinite() && r.cy.isFinite() && r.rx.isFinite() && r.ry.isFinite() && r.amount.isFinite() && r.rotation.isFinite())) return
        if (r.cx < -1f || r.cx > 2f || r.cy < -1f || r.cy > 2f) return
        val amount = min(1f, max(-1f, r.amount))
        if (amount == 0f) return
        val big = max(max(r.rx, r.ry), 0.005f)
        val x0 = max(0, floor((r.cx - big / sx) * SIZE).toInt())
        val x1 = min(SIZE - 1, ceil((r.cx + big / sx) * SIZE).toInt())
        val y0 = max(0, floor((r.cy - big / sy) * SIZE).toInt())
        val y1 = min(SIZE - 1, ceil((r.cy + big / sy) * SIZE).toInt())
        for (y in y0..y1) {
            val v = (y + 0.5f) / SIZE
            for (x in x0..x1) {
                val u = (x + 0.5f) / SIZE
                val e = ellipseValue(r, u, v, sx, sy)
                if (e >= 1f) continue
                val fall = (1f - e * e) * (1f - e * e)
                add(f, (y * SIZE + x) * 2, (r.cx - u) * amount * 0.5f * fall, (r.cy - v) * amount * 0.5f * fall)
            }
        }
    }

    /** Bilinear read of channel [c] of the field at uv, clamped to the grid. */
    private fun sample(a: FloatArray, u: Float, v: Float, c: Int): Float {
        val x = min(SIZE - 1f, max(0f, u * SIZE - 0.5f))
        val y = min(SIZE - 1f, max(0f, v * SIZE - 0.5f))
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(SIZE - 1, x0 + 1)
        val y1 = min(SIZE - 1, y0 + 1)
        val fx = x - x0
        val fy = y - y0
        val top = a[(y0 * SIZE + x0) * 2 + c] * (1 - fx) + a[(y0 * SIZE + x1) * 2 + c] * fx
        val bottom = a[(y1 * SIZE + x0) * 2 + c] * (1 - fx) + a[(y1 * SIZE + x1) * 2 + c] * fx
        return top * (1 - fy) + bottom * fy
    }

    /** Adds to one texel, then limits its length so stacked strokes cannot run away. */
    private fun add(f: FloatArray, idx: Int, dx: Float, dy: Float) {
        var x = f[idx] + dx
        var y = f[idx + 1] + dy
        if (!x.isFinite() || !y.isFinite()) { x = 0f; y = 0f }
        val len = hypot(x, y)
        if (len > MAX_OFFSET) {
            val k = MAX_OFFSET / len
            x *= k
            y *= k
        }
        f[idx] = x
        f[idx + 1] = y
    }

    /** Normalised ellipse value of a source-uv point: below 1 inside, 1 on the rim. */
    fun ellipseValue(r: Reshape, u: Float, v: Float, srcAspect: Float): Float {
        val (sx, sy) = scales(srcAspect)
        return ellipseValue(r, u, v, sx, sy)
    }

    private fun ellipseValue(r: Reshape, u: Float, v: Float, sx: Float, sy: Float): Float {
        val dx = (u - r.cx) * sx
        val dy = (v - r.cy) * sy
        val a = Math.toRadians(r.rotation.toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        val lx = ca * dx + sa * dy
        val ly = -sa * dx + ca * dy
        val rx = max(r.rx, 0.005f)
        val ry = max(r.ry, 0.005f)
        return sqrt((lx / rx) * (lx / rx) + (ly / ry) * (ly / ry))
    }

    /** Point on the ellipse rim at angle [t] (radians), as source uv; used to draw the outline. */
    fun ellipsePoint(r: Reshape, t: Float, srcAspect: Float): Pair<Float, Float> {
        val (sx, sy) = scales(srcAspect)
        val lx = max(r.rx, 0.005f) * cos(t)
        val ly = max(r.ry, 0.005f) * sin(t)
        val a = Math.toRadians(r.rotation.toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        val dx = ca * lx - sa * ly
        val dy = sa * lx + ca * ly
        return r.cx + dx / sx to r.cy + dy / sy
    }

    private fun scales(aspect: Float): Pair<Float, Float> {
        val a = if (aspect.isNaN() || aspect <= 0f) 1f else aspect
        return if (a >= 1f) a to 1f else 1f to 1f / a
    }
}
