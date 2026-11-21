package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Glasses glare (13 A7 "bỏ loá kính"): which pixels MI-GAN should repaint. Pure maths on photo pixels.
 * The lens is estimated per eye as an ellipse from the eye corners up to the brow; inside it, very bright, nearly grey pixels
 * well above the lens's own median brightness are glare. The eye opening is never in the hole (sclera and catch-lights).
 */
object GlareMath {
    /** Lens half-width, × eye width (corner to corner). */
    private const val LENS_RX = 1.0f
    /** Lens bottom below the eye centre, × eye width. */
    private const val LENS_BELOW = 0.8f
    private const val MIN_LUMA = 0.8f
    /** Glare must stand this far above the lens median (0..1 luma). */
    private const val ABOVE_MEDIAN = 0.18f
    private const val MAX_SAT = 0.2f
    /** The eye opening is grown by this × its own size before it is cut out. */
    private const val EYE_GROW = 1.3f
    /** Fewer glare pixels than this share of the lens is noise. */
    private const val MIN_SHARE = 0.002f
    private const val MIN_PIXELS = 6

    /** w × h hole (255 = repaint) over the glare on every usable face's glasses, or null when there is none. */
    fun hole(argb: IntArray, w: Int, h: Int, faces: List<Face>): ByteArray? {
        var out: ByteArray? = null
        for (f in faces) {
            if (f.tooSmall) continue
            for ((eye, brow) in listOf(FaceMath.EYE_L to FaceMath.BROW_L, FaceMath.EYE_R to FaceMath.BROW_R)) {
                val one = lens(argb, w, h, f, eye, brow) ?: continue
                val o = out ?: ByteArray(w * h).also { out = it }
                for (i in o.indices) if (one[i].toInt() != 0) o[i] = 255.toByte()
            }
        }
        return out
    }

    private fun luma(p: Int) = (0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)) / 255f

    private fun sat(p: Int): Float {
        val r = (p shr 16) and 255
        val g = (p shr 8) and 255
        val b = p and 255
        val mx = max(r, max(g, b))
        return if (mx == 0) 0f else (mx - min(r, min(g, b))).toFloat() / mx
    }

    private fun lens(argb: IntArray, w: Int, h: Int, f: Face, eye: IntArray, brow: IntArray): ByteArray? {
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var cx = 0f; var cy = 0f
        for (i in eye) { val x = f.x(i) * w; minX = min(minX, x); maxX = max(maxX, x); cx += x; cy += f.y(i) * h }
        cx /= eye.size; cy /= eye.size
        val eyeW = maxX - minX
        if (!(eyeW > 2f)) return null
        var browY = 0f
        for (i in brow) browY += f.y(i) * h
        browY /= brow.size
        val top = min(browY, cy - 0.3f * eyeW)
        val bottom = cy + LENS_BELOW * eyeW
        val ecy = (top + bottom) / 2f
        val ry = (bottom - top) / 2f
        val rx = LENS_RX * eyeW
        val x0 = max(0, floor(cx - rx).toInt()); val x1 = min(w - 1, ceil(cx + rx).toInt())
        val y0 = max(0, floor(ecy - ry).toInt()); val y1 = min(h - 1, ceil(ecy + ry).toInt())
        if (x1 <= x0 || y1 <= y0) return null
        // The eye opening, grown about its centre.
        val opening = FloatArray(w * h)
        FaceMath.fillPolygon(
            opening, w, h,
            FloatArray(eye.size) { (cx + (f.x(eye[it]) * w - cx) * EYE_GROW) / w },
            FloatArray(eye.size) { (cy + (f.y(eye[it]) * h - cy) * EYE_GROW) / h },
            1f,
        )
        val inLens = ArrayList<Int>()
        for (y in y0..y1) for (x in x0..x1) {
            val dx = (x + 0.5f - cx) / rx
            val dy = (y + 0.5f - ecy) / ry
            val i = y * w + x
            if (dx * dx + dy * dy <= 1f && opening[i] == 0f) inLens += i
        }
        if (inLens.isEmpty()) return null
        val lumas = FloatArray(inLens.size) { luma(argb[inLens[it]]) }
        val median = lumas.copyOf().also { it.sort() }[lumas.size / 2]
        val thr = max(MIN_LUMA, median + ABOVE_MEDIAN)
        val raw = ByteArray(w * h)
        var count = 0
        for ((k, i) in inLens.withIndex()) if (lumas[k] >= thr && sat(argb[i]) <= MAX_SAT) { raw[i] = 1; count++ }
        if (count < max(MIN_PIXELS, (MIN_SHARE * inLens.size).roundToInt())) return null
        val grown = RepairMath.dilate(raw, w, h, max(1, (0.04f * eyeW).roundToInt()))
        for (i in grown.indices) if (opening[i] != 0f) grown[i] = 0
        return grown
    }
}
