package app.lumen.editor.engine

import kotlin.math.max
import kotlin.math.min

/** Helpers shared by the one-tap repairs that keep only part of an inpainted box (13 A6, A7, B13, C3). Pure maths. */
object RepairMath {
    /**
     * Inpainted [patch] (rect px l, t, r, b of a [w] × [h] photo) with alpha from [hole] (photo size, ≠ 0 = repaint): 0 outside
     * the hole, ramping inward to 255 over [feather] px (chessboard distance to the nearest kept pixel), so the patch never
     * draws a halo outside the hole and its rim blends. The photo edge counts as hole, so nothing fades there.
     */
    fun keepSoft(patch: IntArray, rect: IntArray, hole: ByteArray, w: Int, h: Int, feather: Int): IntArray {
        val rw = rect[2] - rect[0]
        val rh = rect[3] - rect[1]
        val f = max(1, feather)
        // Distance in pixels to the nearest non-hole pixel, capped at f; two chamfer passes over the rect.
        val d = IntArray(rw * rh)
        fun inHole(x: Int, y: Int): Boolean = x < 0 || y < 0 || x >= w || y >= h || hole[y * w + x].toInt() != 0
        for (y in 0 until rh) for (x in 0 until rw) d[y * rw + x] = if (inHole(rect[0] + x, rect[1] + y)) f else 0
        fun at(x: Int, y: Int): Int {
            if (x in 0 until rw && y in 0 until rh) return d[y * rw + x]
            return if (inHole(rect[0] + x, rect[1] + y)) f else 0
        }
        for (y in 0 until rh) for (x in 0 until rw) {
            val i = y * rw + x
            if (d[i] == 0) continue
            d[i] = min(d[i], 1 + min(min(at(x - 1, y), at(x, y - 1)), min(at(x - 1, y - 1), at(x + 1, y - 1))))
        }
        for (y in rh - 1 downTo 0) for (x in rw - 1 downTo 0) {
            val i = y * rw + x
            if (d[i] == 0) continue
            d[i] = min(d[i], 1 + min(min(at(x + 1, y), at(x, y + 1)), min(at(x + 1, y + 1), at(x - 1, y + 1))))
        }
        return IntArray(patch.size) { i ->
            val a = (255 * d[i] + f / 2) / f
            (min(255, a) shl 24) or (patch[i] and 0xFFFFFF)
        }
    }

    /** Separable square max filter on 0 / ≠0 bytes; returns 0 / 255. */
    fun dilate(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        if (r <= 0) return ByteArray(src.size) { if (src[it].toInt() != 0) 255.toByte() else 0 }
        val tmp = ByteArray(src.size)
        for (y in 0 until h) {
            var last = Int.MIN_VALUE / 2
            for (x in 0 until w) { if (src[y * w + x].toInt() != 0) last = x; if (x - last <= r) tmp[y * w + x] = 1 }
            last = Int.MAX_VALUE / 2
            for (x in w - 1 downTo 0) { if (src[y * w + x].toInt() != 0) last = x; if (last - x <= r) tmp[y * w + x] = 1 }
        }
        val out = ByteArray(src.size)
        for (x in 0 until w) {
            var last = Int.MIN_VALUE / 2
            for (y in 0 until h) { if (tmp[y * w + x].toInt() != 0) last = y; if (y - last <= r) out[y * w + x] = 255.toByte() }
            last = Int.MAX_VALUE / 2
            for (y in h - 1 downTo 0) { if (tmp[y * w + x].toInt() != 0) last = y; if (last - y <= r) out[y * w + x] = 255.toByte() }
        }
        return out
    }
}
