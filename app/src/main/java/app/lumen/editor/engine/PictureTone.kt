package app.lumen.editor.engine

import app.lumen.editor.model.ColorMatch
import app.lumen.editor.model.ImageLayer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tone of a pasted picture (cut-out "Khớp màu"): the colour transfer of ColorTransfer, measured on the picture's visible
 * pixels against the background around where it sits, plus a brightness and a warm / cool nudge. Applied through a small
 * RGB look-up table so moving a slider stays fast; alpha is never changed. Pure maths.
 */
object PictureTone {
    private const val N = 17
    private const val MAX_SIDE = 256

    /** Lab statistics (as ColorTransfer.stats) of the pixels with alpha ≥ 128; null when fewer than 16 are visible. */
    fun opaqueStats(px: IntArray, w: Int, h: Int): FloatArray? {
        if (w <= 0 || h <= 0 || px.size < w * h) return null
        val step = max(1, max(w, h) / MAX_SIDE)
        val keep = ArrayList<Int>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = px[y * w + x]
                if ((p ushr 24) >= 128) keep += p
                x += step
            }
            y += step
        }
        if (keep.size < 16) return null
        return ColorTransfer.stats(keep.toIntArray(), keep.size, 1)
    }

    /**
     * The background around the picture, in photo pixels (left, top, right, bottom): its turned bounding box, grown to
     * 1.5 × on each axis so the light of the place it stands in counts, clipped to the photo.
     */
    fun around(l: ImageLayer, imageAspect: Float, photoW: Int, photoH: Int): IntArray {
        val w = l.scale * photoW
        val h = w / imageAspect.coerceAtLeast(1e-3f)
        val r = Math.toRadians(l.rotation.toDouble())
        val c = abs(cos(r)).toFloat()
        val s = abs(sin(r)).toFloat()
        val halfW = 0.75f * (w * c + h * s)
        val halfH = 0.75f * (w * s + h * c)
        val cx = l.cx * photoW
        val cy = l.cy * photoH
        return intArrayOf(
            (cx - halfW).roundToInt().coerceIn(0, photoW), (cy - halfH).roundToInt().coerceIn(0, photoH),
            (cx + halfW).roundToInt().coerceIn(0, photoW), (cy + halfH).roundToInt().coerceIn(0, photoH),
        )
    }

    /** True when [m], [brightness] or [warmth] would change the picture. */
    fun isActive(m: ColorMatch?, brightness: Float, warmth: Float): Boolean =
        ColorTransfer.isActive(m) || brightness != 0f || warmth != 0f

    /** N³ table of packed RGB (r fastest, then g, then b), or null when nothing changes. */
    fun lut(m: ColorMatch?, brightness: Float, warmth: Float): IntArray? {
        if (!isActive(m, brightness, warmth)) return null
        val b = brightness.coerceIn(-1f, 1f)
        val t = warmth.coerceIn(-1f, 1f)
        val c = FloatArray(3)
        return IntArray(N * N * N) { i ->
            c[0] = (i % N) / (N - 1f); c[1] = (i / N % N) / (N - 1f); c[2] = (i / (N * N)) / (N - 1f)
            if (m != null) ColorTransfer.apply(c, m)
            for (k in 0..2) {
                // Brightness lifts toward white (or lowers toward black) more in the mid-tones than at the ends.
                c[k] = if (b >= 0f) c[k] + 0.35f * b * (1f - c[k]) else c[k] * (1f + 0.35f * b)
            }
            c[0] += 0.08f * t; c[2] -= 0.08f * t
            ((c[0].coerceIn(0f, 1f) * 255f).roundToInt() shl 16) or ((c[1].coerceIn(0f, 1f) * 255f).roundToInt() shl 8) or
                (c[2].coerceIn(0f, 1f) * 255f).roundToInt()
        }
    }

    /** [px] through [lut] (trilinear), alpha kept; a new array. */
    fun apply(px: IntArray, lut: IntArray): IntArray = IntArray(px.size) { i ->
        val p = px[i]
        val a = p ushr 24
        if (a == 0) return@IntArray p
        val fr = ((p shr 16) and 255) / 255f * (N - 1)
        val fg = ((p shr 8) and 255) / 255f * (N - 1)
        val fb = (p and 255) / 255f * (N - 1)
        val r0 = min(fr.toInt(), N - 2); val g0 = min(fg.toInt(), N - 2); val b0 = min(fb.toInt(), N - 2)
        val dr = fr - r0; val dg = fg - g0; val db = fb - b0
        var outR = 0f; var outG = 0f; var outB = 0f
        for (k in 0..7) {
            val ir = r0 + (k and 1); val ig = g0 + (k shr 1 and 1); val ib = b0 + (k shr 2 and 1)
            val wgt = (if (k and 1 == 1) dr else 1f - dr) * (if (k shr 1 and 1 == 1) dg else 1f - dg) * (if (k shr 2 and 1 == 1) db else 1f - db)
            val v = lut[ir + ig * N + ib * N * N]
            outR += wgt * ((v shr 16) and 255); outG += wgt * ((v shr 8) and 255); outB += wgt * (v and 255)
        }
        (a shl 24) or (outR.roundToInt().coerceIn(0, 255) shl 16) or (outG.roundToInt().coerceIn(0, 255) shl 8) or outB.roundToInt().coerceIn(0, 255)
    }
}
