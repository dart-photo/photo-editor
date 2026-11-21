package app.lumen.editor.engine

import app.lumen.editor.model.MagnifierLayer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Pure geometry of the magnifier layer (13 D4); positions are normalised in the OUTPUT image, sizes use its short side. */
object MagnifierMath {
    // Small source rings are still easy to grab.
    private const val MIN_TOUCH = 0.04f

    fun radiusPx(l: MagnifierLayer, width: Float, height: Float): Float = l.scale * min(width, height)

    fun sourceRadiusPx(l: MagnifierLayer, width: Float, height: Float): Float = radiusPx(l, width, height) / max(1f, l.zoom)

    /** Square (left, top, right, bottom) around the source in pixels of a photo of [pw] × [ph]; may extend past its edges. */
    fun sourceRect(l: MagnifierLayer, pw: Int, ph: Int): IntArray {
        val rs = sourceRadiusPx(l, pw.toFloat(), ph.toFloat())
        val cx = l.sx * pw
        val cy = l.sy * ph
        val left = floor(cx - rs).toInt()
        val top = floor(cy - rs).toInt()
        return intArrayOf(left, top, max(left + 1, ceil(cx + rs).toInt()), max(top + 1, ceil(cy + rs).toInt()))
    }

    /** Segment (x1, y1, x2, y2) in pixels from the source ring to the lens edge; null when off or the circles overlap. */
    fun connector(l: MagnifierLayer, width: Float, height: Float): FloatArray? {
        if (!l.connector) return null
        val sx = l.sx * width
        val sy = l.sy * height
        val tx = l.cx * width
        val ty = l.cy * height
        val r = radiusPx(l, width, height)
        val rs = sourceRadiusPx(l, width, height)
        val d = hypot(tx - sx, ty - sy)
        if (d <= r + rs) return null
        val ux = (tx - sx) / d
        val uy = (ty - sy) / d
        return floatArrayOf(sx + ux * rs, sy + uy * rs, tx - ux * r, ty - uy * r)
    }

    /** True when (x, y) (normalised) is on the source ring area of an output with [aspect] = width / height. */
    fun hitSource(l: MagnifierLayer, x: Float, y: Float, aspect: Float): Boolean {
        // Work in units of the output height so a circle stays a circle.
        val short = min(aspect, 1f)
        val rs = max(MIN_TOUCH, l.scale * short / max(1f, l.zoom))
        return hypot((x - l.sx) * aspect, y - l.sy) <= rs
    }

    fun moveSource(l: MagnifierLayer, dx: Float, dy: Float): MagnifierLayer =
        l.copy(sx = (l.sx + dx).coerceIn(0f, 1f), sy = (l.sy + dy).coerceIn(0f, 1f))

    /** A new magnifier enlarging (sx, sy), its lens placed towards the middle so the connector shows. */
    fun create(id: String, sx: Float, sy: Float): MagnifierLayer {
        val cx = if (sx > 0.5f) sx - 0.4f else sx + 0.4f
        val cy = if (sy > 0.5f) sy - 0.25f else sy + 0.25f
        return MagnifierLayer(id = id, sx = sx, sy = sy, cx = cx.coerceIn(0.15f, 0.85f), cy = cy.coerceIn(0.15f, 0.85f))
    }
}
