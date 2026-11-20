package app.lumen.editor.engine.ai

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure face helpers: MediaPipe landmark index groups, detector output clean-up, polygon fill. No Android types, so it runs in unit tests. */
object FaceMath {
    // Face Mesh indices, "left/right" as seen in the image; each list is in ring order unless noted.
    val OVAL = intArrayOf(10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109)
    val EYE_R = intArrayOf(263, 249, 390, 373, 374, 380, 381, 382, 362, 398, 384, 385, 386, 387, 388, 466)
    val EYE_L = intArrayOf(33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246)

    // Brows: two edges of five points each, both outer to inner (not ring order; fill code reverses the second half).
    val BROW_R = intArrayOf(276, 283, 282, 295, 285, 300, 293, 334, 296, 336)
    val BROW_L = intArrayOf(46, 53, 52, 65, 55, 70, 63, 105, 66, 107)
    val LIPS_OUTER = intArrayOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185)
    val LIPS_INNER = intArrayOf(78, 95, 88, 178, 87, 14, 317, 402, 318, 324, 308, 415, 310, 311, 312, 13, 82, 81, 80, 191)

    /** Below this short side (px) a face is too small to edit (03 §3.8). */
    const val MIN_FACE_PX = 64

    /** Faces from raw landmark arrays (478 × (x, y) in uv), bounds from the points, sorted by bounds centre x; arrays of the wrong size are dropped. */
    fun normalize(raw: List<FloatArray>, imageW: Int, imageH: Int): List<Face> =
        raw.filter { it.size == Face.COUNT * 2 }.map { p ->
            var l = Float.MAX_VALUE
            var t = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var b = -Float.MAX_VALUE
            for (i in 0 until Face.COUNT) {
                l = min(l, p[i * 2]); r = max(r, p[i * 2])
                t = min(t, p[i * 2 + 1]); b = max(b, p[i * 2 + 1])
            }
            val small = min((r - l) * imageW, (b - t) * imageH) < MIN_FACE_PX
            Face(p, l, t, r, b, small)
        }.sortedBy { it.left + it.right }

    /**
     * Overlapping crops (x, y, width, height in pixels) for a 2×2 and a 3×3 grid, each crop 1.5× the grid step so a face
     * cut by one crop sits whole in its neighbour. Small faces are found in crops because the detector looks at a 128 px view.
     */
    fun tiles(w: Int, h: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        for (n in 2..3) {
            val tw = min(w, (w * 1.5f / n).roundToInt()).coerceAtLeast(1)
            val th = min(h, (h * 1.5f / n).roundToInt()).coerceAtLeast(1)
            for (j in 0 until n) for (i in 0 until n) {
                out += intArrayOf(((w - tw) * i / (n - 1f)).roundToInt(), ((h - th) * j / (n - 1f)).roundToInt(), tw, th)
            }
        }
        return out
    }

    /** Landmarks found in [tile] (uv of the crop) mapped to uv of the whole w×h image; null when the face touches a crop edge that is not an image edge (it is cut off there). */
    fun fromTile(p: FloatArray, tile: IntArray, w: Int, h: Int): FloatArray? {
        var l = 1f; var t = 1f; var r = 0f; var b = 0f
        for (i in 0 until p.size / 2) { l = min(l, p[i * 2]); r = max(r, p[i * 2]); t = min(t, p[i * 2 + 1]); b = max(b, p[i * 2 + 1]) }
        val m = 0.01f
        if ((l < m && tile[0] > 0) || (t < m && tile[1] > 0) || (r > 1 - m && tile[0] + tile[2] < w) || (b > 1 - m && tile[1] + tile[3] < h)) return null
        return FloatArray(p.size) { k -> if (k % 2 == 0) (tile[0] + p[k] * tile[2]) / w else (tile[1] + p[k] * tile[3]) / h }
    }

    /** Drops later candidates that are the same face as an earlier one (box overlap > 30 % of the smaller box). */
    fun dedupe(cands: List<FloatArray>): List<FloatArray> {
        val kept = ArrayList<FloatArray>()
        val boxes = ArrayList<FloatArray>()
        for (p in cands) {
            var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
            for (i in 0 until p.size / 2) { l = min(l, p[i * 2]); r = max(r, p[i * 2]); t = min(t, p[i * 2 + 1]); b = max(b, p[i * 2 + 1]) }
            val box = floatArrayOf(l, t, r, b)
            val dup = boxes.any { o ->
                val iw = min(o[2], r) - max(o[0], l)
                val ih = min(o[3], b) - max(o[1], t)
                val inter = if (iw > 0 && ih > 0) iw * ih else 0f
                inter > 0.3f * min((o[2] - o[0]) * (o[3] - o[1]), (r - l) * (b - t))
            }
            if (!dup) { kept += p; boxes += box }
        }
        return kept
    }

    /** Even-odd scanline fill of a uv polygon into a w×h mask, keeping the larger of the old value and [value]; pixels are sampled at their centres. */
    fun fillPolygon(mask: FloatArray, w: Int, h: Int, xs: FloatArray, ys: FloatArray, value: Float) {
        val n = min(xs.size, ys.size)
        if (n < 3 || w <= 0 || h <= 0) return
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (i in 0 until n) { minY = min(minY, ys[i] * h); maxY = max(maxY, ys[i] * h) }
        val y0 = max(0, ceil(minY - 0.5f).toInt())
        val y1 = min(h - 1, ceil(maxY - 0.5f).toInt())
        val cross = FloatArray(n)
        for (py in y0..y1) {
            val yc = py + 0.5f
            var c = 0
            var j = n - 1
            for (i in 0 until n) {
                val ya = ys[j] * h
                val yb = ys[i] * h
                // Half-open rule so a vertex exactly on the scanline is counted once.
                if ((ya <= yc) != (yb <= yc)) {
                    val xa = xs[j] * w
                    val xb = xs[i] * w
                    cross[c++] = xa + (yc - ya) / (yb - ya) * (xb - xa)
                }
                j = i
            }
            java.util.Arrays.sort(cross, 0, c)
            var k = 0
            while (k + 1 < c) {
                val from = max(0, ceil(cross[k] - 0.5f).toInt())
                val to = min(w - 1, ceil(cross[k + 1] - 0.5f).toInt() - 1)
                val row = py * w
                for (px in from..to) if (mask[row + px] < value) mask[row + px] = value
                k += 2
            }
        }
    }
}
