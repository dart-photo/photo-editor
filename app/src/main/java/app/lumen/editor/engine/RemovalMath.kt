package app.lumen.editor.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure maths around MI-GAN (no android.*, so it runs in JVM unit tests). */
object RemovalMath {
    /** Grow of the painted hole: ~1 % of the short side, so soft edges and shadows of the object go too. */
    fun dilationRadius(w: Int, h: Int): Int = max(1, (min(w, h) * 0.01f).roundToInt())

    /** Extra context kept around the hole in the patch: ~2 % of the short side. */
    fun marginRadius(w: Int, h: Int): Int = max(1, (min(w, h) * 0.02f).roundToInt())

    /** Square dilation of [hole] (255 = set) by [r] pixels, two running-sum passes so it is O(w·h). */
    fun dilate(hole: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        require(hole.size >= w * h) { "hole too small" }
        if (r <= 0) return hole.copyOf(w * h)
        val tmp = IntArray(w * h)
        val rowPrefix = IntArray(w + 1)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) rowPrefix[x + 1] = rowPrefix[x] + if (hole[row + x].toInt() != 0) 1 else 0
            for (x in 0 until w) tmp[row + x] = rowPrefix[min(w, x + r + 1)] - rowPrefix[max(0, x - r)]
        }
        val out = ByteArray(w * h)
        val colPrefix = IntArray(h + 1)
        for (x in 0 until w) {
            for (y in 0 until h) colPrefix[y + 1] = colPrefix[y] + tmp[y * w + x]
            for (y in 0 until h) if (colPrefix[min(h, y + r + 1)] - colPrefix[max(0, y - r)] > 0) out[y * w + x] = 255.toByte()
        }
        return out
    }

    /** (x0, y0, x1, y1) of the set pixels grown by [margin] and clamped to the image; x1/y1 exclusive; null when empty. */
    fun bounds(hole: ByteArray, w: Int, h: Int, margin: Int): IntArray? {
        var x0 = w
        var y0 = h
        var x1 = -1
        var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (hole[y * w + x].toInt() != 0) {
            if (x < x0) x0 = x
            if (x > x1) x1 = x
            if (y < y0) y0 = y
            if (y > y1) y1 = y
        }
        if (x1 < 0) return null
        return intArrayOf(max(0, x0 - margin), max(0, y0 - margin), min(w, x1 + 1 + margin), min(h, y1 + 1 + margin))
    }

    /** ARGB pixels to NCHW uint8 RGB planes. */
    fun toNchw(argb: IntArray, w: Int, h: Int): ByteArray {
        val n = w * h
        require(argb.size >= n) { "pixel array too small" }
        val out = ByteArray(3 * n)
        for (i in 0 until n) {
            val p = argb[i]
            out[i] = (p shr 16).toByte()
            out[n + i] = (p shr 8).toByte()
            out[2 * n + i] = p.toByte()
        }
        return out
    }

    /** MI-GAN mask: 255 keep, 0 fill. */
    fun maskBytes(hole: ByteArray): ByteArray = ByteArray(hole.size) { if (hole[it].toInt() != 0) 0 else 255.toByte() }

    /** NCHW uint8 RGB planes to opaque ARGB pixels. */
    fun fromNchw(rgb: ByteArray, w: Int, h: Int): IntArray = fromNchwCrop(rgb, w, h, intArrayOf(0, 0, w, h))

    /** Like [fromNchw] but only the [rect] (x0, y0, x1, y1) of the w×h planes; avoids decoding the whole result. */
    fun fromNchwCrop(rgb: ByteArray, w: Int, h: Int, rect: IntArray): IntArray {
        val n = w * h
        require(rgb.size >= 3 * n) { "model output too small" }
        val cw = rect[2] - rect[0]
        val ch = rect[3] - rect[1]
        val out = IntArray(cw * ch)
        for (y in 0 until ch) for (x in 0 until cw) {
            val i = (rect[1] + y) * w + rect[0] + x
            out[y * cw + x] = (0xFF shl 24) or ((rgb[i].toInt() and 255) shl 16) or ((rgb[n + i].toInt() and 255) shl 8) or (rgb[2 * n + i].toInt() and 255)
        }
        return out
    }
}
