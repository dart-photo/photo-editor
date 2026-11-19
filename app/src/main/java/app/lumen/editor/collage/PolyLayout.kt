package app.lumen.editor.collage

import app.lumen.editor.model.PolyHandle
import app.lumen.editor.model.PolyLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Pure polygon cell layouts (diagonal / slanted splits); coordinates are normalised to the canvas. */
object PolyLayouts {

    private const val EDGE = 1e-3f

    // Canvas corners are always points 0..3 (TL, TR, BR, BL); templates add their own points after them.
    private val CORNERS = listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

    private fun layout(extra: List<Float>, cells: List<List<Int>>, handles: List<PolyHandle> = emptyList()) =
        PolyLayout(CORNERS + extra, cells, handles)

    /** [n] horizontal bands whose dividing lines all tilt the same way; each line is draggable up and down. */
    private fun slantedRows(n: Int): PolyLayout {
        val extra = ArrayList<Float>()
        val handles = ArrayList<PolyHandle>()
        for (i in 1 until n) {
            val left = i.toFloat() / n + 0.04f
            extra += listOf(0f, left, 1f, left - 0.08f)
            // Ranges of neighbouring lines never overlap, so bands cannot cross.
            handles += PolyHandle(listOf(3 + i * 2 - 1, 3 + i * 2), "y", (i - 0.4f) / n + 0.04f, (i + 0.4f) / n + 0.04f)
        }
        // Point index of the left/right end of line i is 4 + 2 * (i - 1) and 5 + 2 * (i - 1).
        val cells = ArrayList<List<Int>>()
        for (b in 0 until n) {
            val topL = if (b == 0) 0 else 4 + 2 * (b - 1)
            val topR = if (b == 0) 1 else 5 + 2 * (b - 1)
            val botL = if (b == n - 1) 3 else 4 + 2 * b
            val botR = if (b == n - 1) 2 else 5 + 2 * b
            cells += listOf(topL, topR, botR, botL)
        }
        return layout(extra, cells, handles)
    }

    val TEMPLATES: Map<Int, List<Pair<String, PolyLayout>>> = mapOf(
        2 to listOf(
            "p2-diag" to layout(
                listOf(0.6f, 0f, 0.4f, 1f),
                listOf(listOf(0, 4, 5, 3), listOf(4, 1, 2, 5)),
                listOf(PolyHandle(listOf(4, 5), "x", 0.25f, 0.75f)),
            ),
            "p2-diag-rev" to layout(
                listOf(0.4f, 0f, 0.6f, 1f),
                listOf(listOf(0, 4, 5, 3), listOf(4, 1, 2, 5)),
                listOf(PolyHandle(listOf(4, 5), "x", 0.25f, 0.75f)),
            ),
            "p2-slant-h" to layout(
                listOf(0f, 0.42f, 1f, 0.58f),
                listOf(listOf(0, 1, 5, 4), listOf(4, 5, 2, 3)),
                listOf(PolyHandle(listOf(4, 5), "y", 0.25f, 0.75f)),
            ),
        ),
        3 to listOf(
            "p3-slant-bands" to layout(
                listOf(0.38f, 0f, 0.28f, 1f, 0.72f, 0f, 0.62f, 1f),
                listOf(listOf(0, 4, 5, 3), listOf(4, 6, 7, 5), listOf(6, 1, 2, 7)),
                listOf(PolyHandle(listOf(4, 5), "x", 0.15f, 0.45f), PolyHandle(listOf(6, 7), "x", 0.55f, 0.9f)),
            ),
            // Point 6 sits on the slanted edge 4-5 so the left cell keeps a straight side.
            "p3-diag-corner" to layout(
                listOf(0.55f, 0f, 0.45f, 1f, 0.5f, 0.5f, 1f, 0.4f),
                listOf(listOf(0, 4, 6, 5, 3), listOf(4, 1, 7, 6), listOf(6, 7, 2, 5)),
                listOf(PolyHandle(listOf(4, 5, 6), "x", 0.35f, 0.7f), PolyHandle(listOf(7), "y", 0.2f, 0.8f)),
            ),
        ),
        4 to listOf(
            "p4-x" to layout(
                listOf(0.5f, 0.5f),
                listOf(listOf(0, 1, 4), listOf(1, 2, 4), listOf(2, 3, 4), listOf(3, 0, 4)),
                listOf(PolyHandle(listOf(4), "x", 0.3f, 0.7f)),
            ),
            "p4-slant-rows" to slantedRows(4),
            // Points 6 and 7 divide the slanted edge 4-5 in thirds.
            "p4-trapezoids" to layout(
                listOf(0.45f, 0f, 0.35f, 1f, 0.4167f, 0.3333f, 0.3833f, 0.6667f, 1f, 0.3f, 1f, 0.7f),
                listOf(listOf(0, 4, 6, 7, 5, 3), listOf(4, 1, 8, 6), listOf(6, 8, 9, 7), listOf(7, 9, 2, 5)),
                listOf(
                    PolyHandle(listOf(4, 5, 6, 7), "x", 0.3f, 0.6f),
                    PolyHandle(listOf(8), "y", 0.15f, 0.45f),
                    PolyHandle(listOf(9), "y", 0.55f, 0.85f),
                ),
            ),
        ),
        5 to listOf(
            // Centre diamond (slot 0) framed by four corner triangles.
            "p5-diamond" to layout(
                listOf(0.5f, 0f, 1f, 0.5f, 0.5f, 1f, 0f, 0.5f),
                listOf(listOf(4, 5, 6, 7), listOf(0, 4, 7), listOf(4, 1, 5), listOf(5, 2, 6), listOf(6, 3, 7)),
            ),
            "p5-slant-rows" to slantedRows(5),
        ),
    )

    /**
     * Canvas-normalised polygon of [cell], inset by [spacing] (fraction of the short side; half on shared edges, full on canvas edges).
     * A cell that collapses returns its centroid repeated (area 0), never NaN.
     */
    fun cellPolygon(layout: PolyLayout, cell: Int, aspect: Float, spacing: Float): FloatArray {
        val idx = layout.cells.getOrNull(cell) ?: return FloatArray(0)
        val count = layout.points.size / 2
        if (idx.size < 3 || idx.any { it !in 0 until count }) return FloatArray(0)
        val asp = if (aspect.isFinite() && aspect > 0f) aspect else 1f
        // Work in canvas units of the height so insets are real distances.
        val px = FloatArray(idx.size) { layout.points[idx[it] * 2] * asp }
        val py = FloatArray(idx.size) { layout.points[idx[it] * 2 + 1] }
        val cx = px.average().toFloat()
        val cy = py.average().toFloat()
        fun collapsed() = FloatArray(idx.size * 2) { if (it % 2 == 0) cx / asp else cy }
        if (px.any { !it.isFinite() } || py.any { !it.isFinite() }) return FloatArray(idx.size * 2)

        var signed = 0f
        for (i in px.indices) {
            val j = (i + 1) % px.size
            signed += px[i] * py[j] - px[j] * py[i]
        }
        if (abs(signed) < 1e-9f) return collapsed()
        val orient = if (signed > 0f) 1f else -1f
        val full = (if (spacing.isFinite()) spacing.coerceIn(0f, 10f) else 0f) * min(asp, 1f)

        var xs = px.toList()
        var ys = py.toList()
        for (i in px.indices) {
            val j = (i + 1) % px.size
            val dx = px[j] - px[i]
            val dy = py[j] - py[i]
            val len = sqrt(dx * dx + dy * dy)
            if (len < 1e-9f) continue
            val onCanvasEdge = (px[i] < EDGE * asp && px[j] < EDGE * asp) || (px[i] > asp * (1f - EDGE) && px[j] > asp * (1f - EDGE)) ||
                (py[i] < EDGE && py[j] < EDGE) || (py[i] > 1f - EDGE && py[j] > 1f - EDGE)
            val inset = if (onCanvasEdge) full else full / 2f
            val nx = -dy / len * orient
            val ny = dx / len * orient
            // Keep the side of the edge line that is [inset] inside (Sutherland-Hodgman against one half-plane).
            val outX = ArrayList<Float>()
            val outY = ArrayList<Float>()
            fun dist(k: Int) = (xs[k] - px[i]) * nx + (ys[k] - py[i]) * ny - inset
            for (k in xs.indices) {
                val m = (k + 1) % xs.size
                val dk = dist(k)
                val dm = dist(m)
                if (dk >= 0f) { outX += xs[k]; outY += ys[k] }
                if ((dk >= 0f) != (dm >= 0f)) {
                    val t = dk / (dk - dm)
                    outX += xs[k] + (xs[m] - xs[k]) * t
                    outY += ys[k] + (ys[m] - ys[k]) * t
                }
            }
            xs = outX
            ys = outY
            if (xs.size < 3) return collapsed()
        }
        val out = FloatArray(xs.size * 2)
        for (k in xs.indices) {
            out[k * 2] = xs[k] / asp
            out[k * 2 + 1] = ys[k]
        }
        return if (out.all { it.isFinite() }) out else collapsed()
    }

    /** Even-odd point-in-polygon test; [poly] is x0,y0,x1,y1... */
    fun contains(poly: FloatArray, x: Float, y: Float): Boolean {
        val n = poly.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[i * 2]; val yi = poly[i * 2 + 1]
            val xj = poly[j * 2]; val yj = poly[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** minX, minY, maxX, maxY; zeros for an empty polygon. */
    fun bounds(poly: FloatArray): FloatArray {
        if (poly.size < 2) return FloatArray(4)
        var x0 = poly[0]; var y0 = poly[1]; var x1 = poly[0]; var y1 = poly[1]
        for (i in 1 until poly.size / 2) {
            x0 = min(x0, poly[i * 2]); x1 = max(x1, poly[i * 2])
            y0 = min(y0, poly[i * 2 + 1]); y1 = max(y1, poly[i * 2 + 1])
        }
        return floatArrayOf(x0, y0, x1, y1)
    }

    /** Current value of the handle's reference point on its axis, or null for a bad handle. */
    fun handleValue(layout: PolyLayout, handle: Int): Float? {
        val h = layout.handles.getOrNull(handle) ?: return null
        val ref = h.points.firstOrNull() ?: return null
        return layout.points.getOrNull(ref * 2 + if (h.axis == "x") 0 else 1)
    }

    /** Handle dot position: the mean of the handle's points. */
    fun handlePosition(layout: PolyLayout, handle: Int): FloatArray? {
        val h = layout.handles.getOrNull(handle) ?: return null
        val pts = h.points.filter { it * 2 + 1 < layout.points.size }
        if (pts.isEmpty()) return null
        return floatArrayOf(pts.map { layout.points[it * 2] }.average().toFloat(), pts.map { layout.points[it * 2 + 1] }.average().toFloat())
    }

    /**
     * Moves the handle so its first point sits at [value] (clamped to the handle's min..max); the other points
     * shift by the same amount so slanted lines keep their tilt. Bad input returns [layout] unchanged.
     */
    fun drag(layout: PolyLayout, handle: Int, value: Float): PolyLayout {
        val h = layout.handles.getOrNull(handle) ?: return layout
        if (!value.isFinite() || h.points.any { it * 2 + 1 >= layout.points.size || it < 0 }) return layout
        val off = if (h.axis == "x") 0 else 1
        val ref = layout.points[h.points.first() * 2 + off]
        val delta = value.coerceIn(h.min, h.max) - ref
        val pts = layout.points.toMutableList()
        for (p in h.points) pts[p * 2 + off] = (pts[p * 2 + off] + delta).coerceIn(0f, 1f)
        return layout.copy(points = pts)
    }
}
