package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.engine.ai.SegmenterMath
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Flyaway hair (13 B11 "xoá tóc con"): which pixels MI-GAN should repaint. Pure maths on the hair-mask grid (no android.*).
 * Hole = a thin band just outside the hair mask × fine structure (a pixel that differs from its 5 × 5 mean, as a strand does),
 * minus the eyes and brows of every face.
 */
object FlyawayMath {
    /** Band reach outside the hair, fraction of the long side. */
    private const val BAND = 0.04f
    /** The first pixels next to the hair are skipped: there the 5 × 5 mean still sees the hair edge itself. */
    private const val INNER = 0.006f
    private const val MIN_INNER = 3
    private const val DETAIL = 0.05f
    private const val MIN_PIXELS = 10
    private const val FEATURE_PAD = 0.04f

    /**
     * [alpha] = hair mask (w × h, > 127 = hair, brush strokes already stamped), [luma] = photo luma 0..1 on the same grid,
     * [faces] in uv. Returns a w × h hole (255 = repaint), or null when no flyaway is found.
     */
    fun hole(alpha: ByteArray, luma: FloatArray, w: Int, h: Int, faces: List<Face>): ByteArray? {
        val n = w * h
        require(alpha.size >= n && luma.size >= n) { "bad sizes" }
        val core = ByteArray(n) { if ((alpha[it].toInt() and 255) > 127) 1 else 0 }
        if (core.none { it.toInt() != 0 }) return null
        val long = max(w, h)
        val outer = dilate(core, w, h, max(1, (BAND * long).roundToInt()))
        val inner = dilate(core, w, h, max(MIN_INNER, (INNER * long).roundToInt()))
        val mean = SegmenterMath.boxMean(luma, w, h, 2)
        val raw = ByteArray(n) { i ->
            if (outer[i].toInt() != 0 && inner[i].toInt() == 0 && abs(luma[i] - mean[i]) > DETAIL) 1 else 0
        }
        // One pixel more so the soft edge of a strand goes too.
        val out = dilate(raw, w, h, 1)
        for (i in 0 until n) if (core[i].toInt() != 0) out[i] = 0
        for (f in faces) excludeFeatures(out, w, h, f)
        var count = 0
        for (i in 0 until n) if (out[i].toInt() != 0) { out[i] = 255.toByte(); count++ }
        return if (count >= MIN_PIXELS) out else null
    }

    /**
     * Inpainted [patch] (rect px l, t, r, b of a [w]-wide photo) with every pixel outside [hole] (photo size, ≠ 0 = hole) made
     * transparent: the patch then only replaces the flyaways, never the detail around them.
     */
    fun keepHole(patch: IntArray, rect: IntArray, hole: ByteArray, w: Int): IntArray {
        val rw = rect[2] - rect[0]
        return IntArray(patch.size) { i ->
            val x = rect[0] + i % rw
            val y = rect[1] + i / rw
            if (hole[y * w + x].toInt() != 0) patch[i] or (0xFF shl 24) else 0
        }
    }

    /** Clears the eye and brow boxes of [f], grown by 4 % of the face width. */
    internal fun excludeFeatures(m: ByteArray, w: Int, h: Int, f: Face) {
        val pad = (f.right - f.left) * FEATURE_PAD
        for (ring in listOf(FaceMath.EYE_L, FaceMath.EYE_R, FaceMath.BROW_L, FaceMath.BROW_R)) {
            var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
            for (i in ring) { l = min(l, f.x(i)); r = max(r, f.x(i)); t = min(t, f.y(i)); b = max(b, f.y(i)) }
            val x0 = max(0, floor((l - pad) * w).toInt())
            val x1 = min(w - 1, ceil((r + pad) * w).toInt())
            val y0 = max(0, floor((t - pad) * h).toInt())
            val y1 = min(h - 1, ceil((b + pad) * h).toInt())
            for (y in y0..y1) for (x in x0..x1) m[y * w + x] = 0
        }
    }

    /** Separable square max filter on 0 / 1 bytes. */
    private fun dilate(src: ByteArray, w: Int, h: Int, r: Int): ByteArray {
        val tmp = ByteArray(src.size)
        for (y in 0 until h) {
            var last = -1_000_000
            // Forward pass remembers the last set pixel; a backward pass covers the other side.
            for (x in 0 until w) {
                if (src[y * w + x].toInt() != 0) last = x
                if (x - last <= r) tmp[y * w + x] = 1
            }
            last = 1_000_000
            for (x in w - 1 downTo 0) {
                if (src[y * w + x].toInt() != 0) last = x
                if (last - x <= r) tmp[y * w + x] = 1
            }
        }
        val out = ByteArray(src.size)
        for (x in 0 until w) {
            var last = -1_000_000
            for (y in 0 until h) {
                if (tmp[y * w + x].toInt() != 0) last = y
                if (y - last <= r) out[y * w + x] = 1
            }
            last = 1_000_000
            for (y in h - 1 downTo 0) {
                if (tmp[y * w + x].toInt() != 0) last = y
                if (last - y <= r) out[y * w + x] = 1
            }
        }
        return out
    }
}
