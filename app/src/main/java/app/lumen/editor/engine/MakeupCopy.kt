package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Median colours (ARGB) of one reference face; a region with no pixel is null. */
class MakeupSample(val skin: Int, val lips: Int?, val cheeks: Int?, val lids: Int?, val brows: Int?)

/**
 * Copy makeup (13 B9): median colours of the lips, cheeks, eyelids and brows of a reference face, compared with its median
 * skin, become the colour and amount of lips, blush, eyeshadow and brows. Pure Kotlin (no android.*).
 */
object MakeupCopy {
    // Lab distance to the skin where an item starts (a bare face sits below it) and the extra distance to full amount.
    private const val LIPS_BASE = 12f
    private const val LIPS_RANGE = 30f
    private const val BLUSH_BASE = 4f
    private const val BLUSH_RANGE = 14f
    private const val SHADOW_BASE = 6f
    private const val SHADOW_RANGE = 22f
    private const val BROW_BASE = 18f
    private const val BROW_RANGE = 35f
    /** Below this an item is left off: noise, not makeup. */
    private const val MIN_AMOUNT = 0.08f
    /** Blush and shadow are sheer: the pigment is the measured colour pushed this far from the skin. */
    private const val PIGMENT = 1.6f

    /** Null when the face is too small to read or no skin pixel is found. [px] ARGB w × h, [face] in uv. */
    fun measure(px: IntArray, w: Int, h: Int, face: Face): MakeupSample? {
        if (face.tooSmall || w <= 0 || h <= 0 || px.size < w * h) return null
        val faceH = hypot((face.x(10) - face.x(152)) * w, (face.y(10) - face.y(152)) * h)
        if (!(faceH > 1f)) return null
        fun pt(i: Int) = floatArrayOf(face.x(i) * w, face.y(i) * h)
        fun lerp(a: FloatArray, b: FloatArray, t: Float) = floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)

        val skin = ArrayList<Int>()
        disc(px, w, h, lerp(pt(168), pt(10), 0.6f), 0.05f * faceH, skin)
        disc(px, w, h, lerp(pt(14), pt(152), 0.5f), 0.05f * faceH, skin)
        if (skin.isEmpty()) return null

        val outer = polygonMask(face, FaceMath.LIPS_OUTER, w, h)
        val inner = polygonMask(face, FaceMath.LIPS_INNER, w, h)
        val lips = ArrayList<Int>()
        for (i in outer.indices) if (outer[i] > 0f && inner[i] <= 0f) lips += px[i]

        val cheeks = ArrayList<Int>()
        disc(px, w, h, pt(50), 0.06f * faceH, cheeks)
        disc(px, w, h, pt(280), 0.06f * faceH, cheeks)

        val lids = ArrayList<Int>()
        val brows = ArrayList<Int>()
        for ((lid, corners, brow) in listOf(
            Triple(159, intArrayOf(33, 133), FaceMath.BROW_L),
            Triple(386, intArrayOf(263, 362), FaceMath.BROW_R),
        )) {
            val b = browRing(brow)
            val bc = floatArrayOf(b.map { face.x(it) * w }.average().toFloat(), b.map { face.y(it) * h }.average().toFloat())
            val l = pt(lid)
            val eyeW = hypot((face.x(corners[0]) - face.x(corners[1])) * w, (face.y(corners[0]) - face.y(corners[1])) * h)
            // Lid patch: an ellipse a third of the way from the upper lid to the brow, narrower than the eye.
            ellipse(px, w, h, lerp(l, bc, 0.35f), 0.45f * eyeW, 0.3f * hypot(bc[0] - l[0], bc[1] - l[1]), lids)
            val m = polygonMask(face, b, w, h)
            for (i in m.indices) if (m[i] > 0f) brows += px[i]
        }
        return MakeupSample(median(skin)!!, median(lips), median(cheeks), median(lids), median(brows))
    }

    /** [m] with lips, blush, eyeshadow and brows coloured and dosed from [s]; styles, finishes and other items kept. */
    fun apply(m: Makeup, s: MakeupSample): Makeup {
        val skin = lab(s.skin)
        fun dose(c: Int?, base: Float, range: Float, item: MakeupItem, pigment: Boolean): MakeupItem {
            if (c == null) return item
            val l = lab(c)
            val d = sqrt((l[0] - skin[0]) * (l[0] - skin[0]) + (l[1] - skin[1]) * (l[1] - skin[1]) + (l[2] - skin[2]) * (l[2] - skin[2]))
            val a = ((d - base) / range).coerceIn(0f, 1f)
            if (a < MIN_AMOUNT) return item.copy(amount = 0f)
            val col = if (pigment) {
                val p = FloatArray(3) { skin[it] + (l[it] - skin[it]) * PIGMENT }
                ColorTransfer.labToRgb(p[0].coerceIn(0f, 100f), p[1], p[2])
            } else ColorTransfer.labToRgb(l[0], l[1], l[2])
            return item.copy(color = argb(col), amount = a)
        }
        return m.copy(
            look = "",
            lookLevel = 0f,
            lips = dose(s.lips, LIPS_BASE, LIPS_RANGE, m.lips, pigment = false),
            blush = dose(s.cheeks, BLUSH_BASE, BLUSH_RANGE, m.blush, pigment = true),
            shadow = dose(s.lids, SHADOW_BASE, SHADOW_RANGE, m.shadow, pigment = true),
            brows = dose(s.brows, BROW_BASE, BROW_RANGE, m.brows, pigment = false),
        )
    }

    /** Brow edges are both listed outer → inner; the fill ring runs along one and back along the other. */
    private fun browRing(b: IntArray): IntArray {
        val half = b.size / 2
        return IntArray(b.size) { if (it < half) b[it] else b[b.size - 1 - (it - half)] }
    }

    private fun polygonMask(face: Face, ring: IntArray, w: Int, h: Int): FloatArray {
        val m = FloatArray(w * h)
        FaceMath.fillPolygon(m, w, h, FloatArray(ring.size) { face.x(ring[it]) }, FloatArray(ring.size) { face.y(ring[it]) }, 1f)
        return m
    }

    private fun disc(px: IntArray, w: Int, h: Int, c: FloatArray, r: Float, out: MutableList<Int>) = ellipse(px, w, h, c, r, r, out)

    private fun ellipse(px: IntArray, w: Int, h: Int, c: FloatArray, rx: Float, ry: Float, out: MutableList<Int>) {
        if (!(rx > 0f && ry > 0f)) return
        val x0 = max(0, floor(c[0] - rx).toInt())
        val x1 = min(w - 1, ceil(c[0] + rx).toInt())
        val y0 = max(0, floor(c[1] - ry).toInt())
        val y1 = min(h - 1, ceil(c[1] + ry).toInt())
        for (y in y0..y1) for (x in x0..x1) {
            if (hypot((x + 0.5f - c[0]) / rx, (y + 0.5f - c[1]) / ry) < 1f) out += px[y * w + x]
        }
    }

    /** Per-channel median, or null for no pixels. */
    private fun median(p: List<Int>): Int? {
        if (p.isEmpty()) return null
        fun med(s: Int): Int { val v = p.map { (it shr s) and 255 }.sorted(); return v[v.size / 2] }
        return (0xFF shl 24) or (med(16) shl 16) or (med(8) shl 8) or med(0)
    }

    private fun lab(c: Int) = ColorTransfer.rgbToLab(((c shr 16) and 255) / 255f, ((c shr 8) and 255) / 255f, (c and 255) / 255f)

    private fun argb(rgb: FloatArray): Long {
        fun b(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt().toLong()
        return (0xFFL shl 24) or (b(rgb[0]) shl 16) or (b(rgb[1]) shl 8) or b(rgb[2])
    }
}
