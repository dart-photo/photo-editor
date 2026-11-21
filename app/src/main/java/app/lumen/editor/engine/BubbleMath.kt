package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Speech-bubble and callout frames for text layers (13 D2). Pure geometry in pixels around the bubble centre (y down);
 * all shapes are original designs.
 */
object BubbleMath {
    /** Shapes with a frame ("none" excluded). */
    val SHAPES = listOf("round", "oval", "rect", "cloud", "shout", "thought", "callout")

    // Half-angle of the tail base, seen from the centre.
    private const val TAIL_HALF = 0.2f

    private fun elliptic(shape: String) = shape == "oval" || shape == "cloud" || shape == "shout" || shape == "thought"

    /**
     * Body half size for a text box of half size [boxHw] × [boxHh]. Ellipses grow by √2 so they pass outside the box corners;
     * boxes get an even pad of at least 0.2 × the short half side, enough for the rounded corner (radius half the short side).
     */
    fun body(shape: String, boxHw: Float, boxHh: Float, textSize: Float): Pair<Float, Float> {
        if (elliptic(shape)) return (boxHw * 1.42f + 0.3f * textSize) to (boxHh * 1.42f + 0.3f * textSize)
        val pad = max(0.4f * textSize, 0.2f * min(boxHw, boxHh))
        return (boxHw + pad) to (boxHh + pad)
    }

    private fun roundRect(hw: Float, hh: Float, radius: Float): FloatArray {
        val r = min(radius, min(hw, hh))
        val out = ArrayList<Float>()
        // Corner arcs in clockwise screen order, starting at the top-right one.
        val corners = listOf(Triple(hw - r, -hh + r, -90.0), Triple(hw - r, hh - r, 0.0), Triple(-hw + r, hh - r, 90.0), Triple(-hw + r, -hh + r, 180.0))
        for ((cx, cy, a0) in corners) for (k in 0..6) {
            val a = (a0 + 90.0 * k / 6) / 180.0 * PI
            out.add((cx + r * cos(a)).toFloat()); out.add((cy + r * sin(a)).toFloat())
        }
        return out.toFloatArray()
    }

    private fun radial(hw: Float, hh: Float, n: Int, r: (Int, Double) -> Double): FloatArray {
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            val k = r(i, a)
            out[i * 2] = (hw * k * cos(a)).toFloat()
            out[i * 2 + 1] = (hh * k * sin(a)).toFloat()
        }
        return out
    }

    private fun bodyPoly(shape: String, hw: Float, hh: Float): FloatArray = when (shape) {
        "round", "callout" -> roundRect(hw, hh, 0.5f * min(hw, hh))
        "rect" -> floatArrayOf(hw, -hh, hw, hh, -hw, hh, -hw, -hh)
        "oval" -> radial(hw, hh, 64) { _, _ -> 1.0 }
        // Bumps only go outward, so the cloud never cuts into the ellipse that holds the box.
        "cloud", "thought" -> radial(hw, hh, 96) { _, a -> 1.0 + 0.12 * abs(sin(6 * a)) }
        // Twelve spikes: every other sample sticks out.
        "shout" -> radial(hw, hh, 24) { i, _ -> if (i % 2 == 0) 1.32 else 1.0 }
        else -> FloatArray(0)
    }

    private fun wrap(a: Float): Float {
        var v = a
        while (v > PI.toFloat()) v -= 2f * PI.toFloat()
        while (v <= -PI.toFloat()) v += 2f * PI.toFloat()
        return v
    }

    /** Where the ray from the centre at angle [a] leaves the polygon (the farthest crossing). */
    private fun rayHit(poly: FloatArray, a: Float): Pair<Float, Float> {
        val dx = cos(a)
        val dy = sin(a)
        var best = 0f
        val n = poly.size / 2
        for (i in 0 until n) {
            val x1 = poly[i * 2]; val y1 = poly[i * 2 + 1]
            val x2 = poly[(i + 1) % n * 2]; val y2 = poly[(i + 1) % n * 2 + 1]
            val ex = x2 - x1
            val ey = y2 - y1
            val den = dx * ey - dy * ex
            if (abs(den) < 1e-9f) continue
            val t = (x1 * ey - y1 * ex) / den
            val u = (x1 * dy - y1 * dx) / den
            if (t > 0f && u >= -1e-6f && u <= 1f + 1e-6f) best = max(best, t)
        }
        return (best * dx) to (best * dy)
    }

    private fun tailed(shape: String) = shape == "round" || shape == "oval" || shape == "rect" || shape == "cloud" || shape == "shout"

    /** Closed outline (body plus tail for tailed shapes); the tail tip is at (tailX × hw, tailY × hh). Empty for "none". */
    fun outline(shape: String, hw: Float, hh: Float, tailX: Float, tailY: Float): FloatArray {
        val body = bodyPoly(shape, hw, hh)
        if (body.isEmpty() || !tailed(shape)) return body
        val tx = tailX * hw
        val ty = tailY * hh
        // A tip inside the body would fold the outline; leave the body alone.
        if (tx * tx / (hw * hw) + ty * ty / (hh * hh) <= 1f) return body
        val theta = atan2(ty, tx)
        // Star-shaped around the centre, so ordering by angle keeps a simple polygon after splicing in the tail.
        val pts = ArrayList<Triple<Float, Float, Float>>()
        for (i in 0 until body.size / 2) {
            val rel = wrap(atan2(body[i * 2 + 1], body[i * 2]) - theta)
            if (abs(rel) >= TAIL_HALF) pts.add(Triple(rel, body[i * 2], body[i * 2 + 1]))
        }
        val b1 = rayHit(body, theta - TAIL_HALF)
        val b2 = rayHit(body, theta + TAIL_HALF)
        pts.add(Triple(-TAIL_HALF, b1.first, b1.second))
        pts.add(Triple(0f, tx, ty))
        pts.add(Triple(TAIL_HALF, b2.first, b2.second))
        pts.sortBy { it.first }
        val out = FloatArray(pts.size * 2)
        pts.forEachIndexed { i, p -> out[i * 2] = p.second; out[i * 2 + 1] = p.third }
        return out
    }

    /** Thought bubble: three shrinking dots (x, y, r) from the body edge out to the tip; empty for other shapes. */
    fun dots(shape: String, hw: Float, hh: Float, tailX: Float, tailY: Float): List<FloatArray> {
        if (shape != "thought") return emptyList()
        val tx = tailX * hw
        val ty = tailY * hh
        val edge = rayHit(bodyPoly(shape, hw, hh), atan2(ty, tx))
        val unit = min(hw, hh)
        return listOf(0.25f to 0.2f, 0.62f to 0.13f, 1f to 0.08f).map { (f, r) ->
            floatArrayOf(edge.first + (tx - edge.first) * f, edge.second + (ty - edge.second) * f, r * unit)
        }
    }

    /** Callout: line from the box edge to the tip, then the arrow-head triangle (tip first); null when the tip is in the box. */
    fun arrow(shape: String, hw: Float, hh: Float, tailX: Float, tailY: Float): FloatArray? {
        if (shape != "callout") return null
        val tx = tailX * hw
        val ty = tailY * hh
        if (abs(tx) <= hw && abs(ty) <= hh) return null
        // Leave the box from its true edge (the rectangle, not the rounded corner) so the line meets the outline.
        val k = min(hw / max(abs(tx), 1e-6f), hh / max(abs(ty), 1e-6f))
        val ex = tx * k
        val ey = ty * k
        val len = hypot(tx - ex, ty - ey)
        if (len < 1e-3f) return null
        val ux = (tx - ex) / len
        val uy = (ty - ey) / len
        val head = min(0.35f * min(hw, hh), 0.5f * len)
        val w = head * 0.55f
        return floatArrayOf(
            ex, ey, tx, ty,
            tx, ty, tx - ux * head - uy * w, ty - uy * head + ux * w, tx - ux * head + uy * w, ty - uy * head - ux * w,
        )
    }

    /** Bounds (minX, minY, maxX, maxY) of the outline, dots and arrow. */
    fun bounds(shape: String, hw: Float, hh: Float, tailX: Float, tailY: Float): FloatArray {
        val b = floatArrayOf(-hw, -hh, hw, hh)
        fun add(x: Float, y: Float, r: Float = 0f) {
            b[0] = min(b[0], x - r); b[1] = min(b[1], y - r); b[2] = max(b[2], x + r); b[3] = max(b[3], y + r)
        }
        val o = outline(shape, hw, hh, tailX, tailY)
        for (i in 0 until o.size / 2) add(o[i * 2], o[i * 2 + 1])
        for (d in dots(shape, hw, hh, tailX, tailY)) add(d[0], d[1], d[2])
        arrow(shape, hw, hh, tailX, tailY)?.let { a -> for (i in 0 until a.size / 2) add(a[i * 2], a[i * 2 + 1]) }
        return b
    }
}
