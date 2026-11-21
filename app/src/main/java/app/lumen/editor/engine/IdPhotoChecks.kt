package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** One ID photo check: [id] names it (single | frontal | level | eyes | light | inside), [ok] false = a warning. */
data class IdCheck(val id: String, val ok: Boolean)

/**
 * ID photo checks (13 E5) from landmarks and pixels. Pure. They are hints, not an official verdict. "Nothing covering the
 * face" is not checked: without a dedicated model there is no reliable signal (hair, glasses and masks all look like face).
 */
object IdPhotoChecks {
    const val MAX_YAW = 0.15f
    const val MAX_ROLL_DEG = 10f
    const val MIN_EYE_OPEN = 0.15f
    const val MIN_SKIN_LUMA = 70f
    const val MAX_SKIN_LUMA = 235f
    const val MAX_CLIPPED = 0.2f
    const val MAX_SIDE_DIFF = 45f
    /** Skin samples come from the face oval shrunk towards its centre, which keeps hair and background out. */
    private const val SKIN_SHRINK = 0.75f
    private const val MAX_SAMPLES = 40_000

    /** Nose tip offset from the cheek midpoint along the eye line, over half the cheek width: 0 = frontal, ±1 = profile. */
    fun yaw(face: Face, w: Int, h: Int): Float {
        val (dx, dy) = eyeAxis(face, w, h)
        val mx = (face.x(234) + face.x(454)) / 2f * w
        val my = (face.y(234) + face.y(454)) / 2f * h
        val half = abs((face.x(454) - face.x(234)) * w * dx + (face.y(454) - face.y(234)) * h * dy) / 2f
        val t = (face.x(1) * w - mx) * dx + (face.y(1) * h - my) * dy
        return t / max(half, 1e-3f)
    }

    /** The less open eye: lid gap (159–145, 386–374) over eye width (33–133, 263–362). */
    fun eyeOpen(face: Face, w: Int, h: Int): Float {
        fun d(a: Int, b: Int) = hypot((face.x(a) - face.x(b)) * w, (face.y(a) - face.y(b)) * h)
        val left = d(159, 145) / max(d(33, 133), 1e-3f)
        val right = d(386, 374) / max(d(263, 362), 1e-3f)
        return minOf(left, right)
    }

    /**
     * Skin luma statistics inside the shrunk face oval: (median, median left of the nose, median right of the nose, share of
     * clipped pixels ≥ 250), luma 0..255. All zero when the region is empty.
     */
    fun skinLuma(face: Face, px: IntArray, w: Int, h: Int): FloatArray {
        val cx = (face.x(234) + face.x(454)) / 2f * w
        val cy = (face.y(10) + face.y(152)) / 2f * h
        val xs = FloatArray(FaceMath.OVAL.size) { cx + (face.x(FaceMath.OVAL[it]) * w - cx) * SKIN_SHRINK }
        val ys = FloatArray(FaceMath.OVAL.size) { cy + (face.y(FaceMath.OVAL[it]) * h - cy) * SKIN_SHRINK }
        val x0 = xs.min().toInt().coerceIn(0, w - 1)
        val x1 = xs.max().toInt().coerceIn(0, w - 1)
        val y0 = ys.min().toInt().coerceIn(0, h - 1)
        val y1 = ys.max().toInt().coerceIn(0, h - 1)
        val area = (x1 - x0 + 1).toLong() * (y1 - y0 + 1)
        // Big faces are sampled on a grid so the check stays fast.
        val step = max(1, sqrt(area.toDouble() / MAX_SAMPLES).toInt())
        val noseX = face.x(1) * w
        val all = IntArray(256)
        val left = IntArray(256)
        val right = IntArray(256)
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                if (inside(xs, ys, x + 0.5f, y + 0.5f)) {
                    val p = px[y * w + x]
                    val l = ((0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)) + 0.5f).toInt().coerceIn(0, 255)
                    all[l]++
                    if (x + 0.5f < noseX) left[l]++ else right[l]++
                }
                x += step
            }
            y += step
        }
        val total = all.sum()
        val clipped = (250..255).sumOf { all[it] }
        return floatArrayOf(median(all), median(left), median(right), if (total == 0) 0f else clipped.toFloat() / total)
    }

    fun evaluate(face: Face, faceCount: Int, px: IntArray, w: Int, h: Int, head: IdHead, framing: IdFraming, spec: IdPhotoSpec): List<IdCheck> {
        val light = skinLuma(face, px, w, h)
        val outW = spec.widthPx.toFloat()
        val l = IdPhotoFrame.map(framing.transform, face.x(234) * w, face.y(234) * h)
        val r = IdPhotoFrame.map(framing.transform, face.x(454) * w, face.y(454) * h)
        val inside = framing.crownY >= 0f && framing.chinY <= spec.heightPx &&
            minOf(l[0], r[0]) >= 0f && maxOf(l[0], r[0]) <= outW
        return listOf(
            IdCheck("single", faceCount == 1),
            IdCheck("frontal", abs(yaw(face, w, h)) <= MAX_YAW),
            IdCheck("level", abs(head.rollDeg) <= MAX_ROLL_DEG),
            IdCheck("eyes", eyeOpen(face, w, h) >= MIN_EYE_OPEN),
            IdCheck("light", light[0] in MIN_SKIN_LUMA..MAX_SKIN_LUMA && light[3] <= MAX_CLIPPED && abs(light[1] - light[2]) <= MAX_SIDE_DIFF),
            IdCheck("inside", inside),
        )
    }

    /** Unit vector from the left eye centre to the right one, in pixels. */
    private fun eyeAxis(face: Face, w: Int, h: Int): Pair<Float, Float> {
        val dx = ((face.x(263) + face.x(362)) - (face.x(33) + face.x(133))) / 2f * w
        val dy = ((face.y(263) + face.y(362)) - (face.y(33) + face.y(133))) / 2f * h
        val len = max(hypot(dx, dy), 1e-6f)
        return dx / len to dy / len
    }

    private fun median(hist: IntArray): Float {
        val total = hist.sum()
        if (total == 0) return 0f
        var acc = 0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc * 2 >= total) return i.toFloat()
        }
        return 255f
    }

    /** Even-odd point-in-polygon test. */
    private fun inside(xs: FloatArray, ys: FloatArray, x: Float, y: Float): Boolean {
        var c = false
        var j = xs.size - 1
        for (i in xs.indices) {
            if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) c = !c
            j = i
        }
        return c
    }
}
