package app.lumen.editor.engine.ai

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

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
