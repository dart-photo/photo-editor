package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.Mask
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Head landmarks for the ID photo, in SOURCE pixels: eye centres (left / right as seen in the image), chin (152), forehead
 * landmark (10), the estimated crown (top of the head, hair included) and the roll of the eye line in degrees
 * (positive = the right eye is lower, image y down).
 */
data class IdHead(
    val eyeLx: Float, val eyeLy: Float,
    val eyeRx: Float, val eyeRy: Float,
    val chinX: Float, val chinY: Float,
    val foreX: Float, val foreY: Float,
    val crownX: Float, val crownY: Float,
    val rollDeg: Float,
)

/** Where the head lands in the output: [transform] maps source px to output px (x' = a x + b y + c, y' = d x + e y + f). */
class IdFraming(val transform: FloatArray, val headShare: Float, val crownY: Float, val chinY: Float)

/** Auto-framing for ID photos (13 E5): measure the head from face landmarks, then scale, level and place it. Pure. */
object IdPhotoFrame {
    /** Crown above the forehead landmark, as a share of forehead-to-chin, when the mask cannot tell. */
    const val CROWN_ESTIMATE = 0.35f
    const val CROWN_MIN = 0.15f
    const val CROWN_MAX = 0.6f
    /** The crown never sits closer than this share of the height to the top edge (unless the user nudges it). */
    const val TOP_MARGIN = 0.03f
    const val MAX_SIZE_ADJUST = 0.2f
    const val MAX_HEIGHT_ADJUST = 0.1f

    fun measure(face: Face, srcW: Int, srcH: Int, mask: Mask?): IdHead {
        fun px(i: Int) = face.x(i) * srcW
        fun py(i: Int) = face.y(i) * srcH
        val lx = (px(33) + px(133)) / 2f
        val ly = (py(33) + py(133)) / 2f
        val rx = (px(263) + px(362)) / 2f
        val ry = (py(263) + py(362)) / 2f
        val roll = atan2(ry - ly, rx - lx)
        // Up = perpendicular to the eye line, towards the forehead.
        val ux = sin(roll)
        val uy = -cos(roll)
        val fx = px(10)
        val fy = py(10)
        val cx = px(152)
        val cy = py(152)
        val len = -((cx - fx) * ux + (cy - fy) * uy)
        val fromMask = mask?.let { crownFromMask(it, srcW, srcH, fx, fy, ux, uy, len) }
        val d = (fromMask ?: CROWN_ESTIMATE * len)
        return IdHead(lx, ly, rx, ry, cx, cy, fx, fy, fx + ux * d, fy + uy * d, Math.toDegrees(roll.toDouble()).toFloat())
    }

    /**
     * Distance from the forehead point ([fx], [fy]) up the axis ([ux], [uy]) to where the person mask ends (the top of the
     * hair), clamped to [CROWN_MIN]..[CROWN_MAX] × [len]; null when the mask is empty at the forehead (it failed there).
     */
    fun crownFromMask(mask: Mask, srcW: Int, srcH: Int, fx: Float, fy: Float, ux: Float, uy: Float, len: Float): Float? {
        fun inside(x: Float, y: Float): Boolean {
            val mx = floor(x * mask.width / srcW).toInt()
            val my = floor(y * mask.height / srcH).toInt()
            if (mx < 0 || my < 0 || mx >= mask.width || my >= mask.height) return false
            return (mask.alpha[my * mask.width + mx].toInt() and 255) >= 128
        }
        if (len <= 0f || !inside(fx, fy)) return null
        val limit = CROWN_MAX * len
        var d = 0f
        while (d < limit && inside(fx + ux * (d + 1f), fy + uy * (d + 1f))) d += 1f
        return d.coerceIn(CROWN_MIN * len, limit)
    }

    /**
     * Scale so crown-to-chin is the spec's target share (× 1 + [sizeAdjust], ±20 %), turn the eyes level, centre them and
     * put them on the eye line; pull the crown inside a 3 % top margin if needed (while the chin stays in); then move by
     * [heightAdjust] (±10 % of the height, positive = down).
     */
    fun frame(head: IdHead, spec: IdPhotoSpec, sizeAdjust: Float = 0f, heightAdjust: Float = 0f): IdFraming {
        val outW = spec.widthPx.toFloat()
        val outH = spec.heightPx.toFloat()
        val size = if (sizeAdjust.isNaN()) 0f else sizeAdjust.coerceIn(-MAX_SIZE_ADJUST, MAX_SIZE_ADJUST)
        val shift = if (heightAdjust.isNaN()) 0f else heightAdjust.coerceIn(-MAX_HEIGHT_ADJUST, MAX_HEIGHT_ADJUST)
        val roll = Math.toRadians(head.rollDeg.toDouble()).toFloat()
        val ux = sin(roll)
        val uy = -cos(roll)
        val headLen = -((head.chinX - head.crownX) * ux + (head.chinY - head.crownY) * uy)
        val s = spec.headTarget * (1f + size) * outH / headLen.coerceAtLeast(1f)
        val mx = (head.eyeLx + head.eyeRx) / 2f
        val my = (head.eyeLy + head.eyeRy) / 2f
        // Rotate by −roll so the eye line is horizontal.
        val c = cos(-roll) * s
        val sn = sin(-roll) * s
        val a = c
        val b = -sn
        val d = sn
        val e = c
        var ty = spec.eyeLine * outH
        val crownUp = (head.crownX - mx) * ux + (head.crownY - my) * uy
        val chinDown = -((head.chinX - mx) * ux + (head.chinY - my) * uy)
        var crownY = ty - s * crownUp
        var chinY = ty + s * chinDown
        val margin = TOP_MARGIN * outH
        if (crownY < margin) {
            val dy = minOf(margin - crownY, maxOf(0f, outH - chinY))
            ty += dy
        }
        ty += shift * outH
        crownY = ty - s * crownUp
        chinY = ty + s * chinDown
        val tx = outW / 2f
        val t = floatArrayOf(a, b, tx - (a * mx + b * my), d, e, ty - (d * mx + e * my))
        return IdFraming(t, s * headLen / outH, crownY, chinY)
    }

    fun map(t: FloatArray, x: Float, y: Float): FloatArray = floatArrayOf(t[0] * x + t[1] * y + t[2], t[3] * x + t[4] * y + t[5])

    fun invert(t: FloatArray): FloatArray {
        val det = t[0] * t[4] - t[1] * t[3]
        val ia = t[4] / det
        val ib = -t[1] / det
        val id = -t[3] / det
        val ie = t[0] / det
        return floatArrayOf(ia, ib, -(ia * t[2] + ib * t[5]), id, ie, -(id * t[2] + ie * t[5]))
    }
}
