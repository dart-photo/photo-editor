package app.lumen.editor.engine.ai

import kotlin.math.sqrt

/**
 * A face's own coordinate frame, so makeup shapes and moles follow tilt and size:
 * origin = midpoint of the two iris centres (landmarks 468, 473); +x = towards the image-right iris (473);
 * +y = perpendicular, towards the chin; one unit = the distance between the iris centres.
 * Computed in isotropic space (x scaled by [srcAspect] = source width / height), so angles and distances are true.
 */
class FaceFrame(face: Face, srcAspect: Float) {
    private val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
    val originX: Float
    val originY: Float
    val axisX: Float
    val axisY: Float
    /** Inter-iris distance in units of the image height. */
    val unit: Float

    init {
        val ax = face.x(468) * aspect
        val ay = face.y(468)
        val bx = face.x(473) * aspect
        val by = face.y(473)
        originX = (ax + bx) / 2f
        originY = (ay + by) / 2f
        val dx = bx - ax
        val dy = by - ay
        val len = sqrt(dx * dx + dy * dy)
        if (len > 1e-6f) {
            unit = len
            axisX = dx / len
            axisY = dy / len
        } else {
            // Degenerate landmarks: an upright frame sized from the face box.
            unit = ((face.right - face.left) * aspect * 0.4f).coerceAtLeast(1e-4f)
            axisX = 1f
            axisY = 0f
        }
    }

    /** Frame (fx, fy) -> source uv. */
    fun toUv(fx: Float, fy: Float): Pair<Float, Float> {
        // y axis = x axis turned 90° clockwise in image coordinates (y down), which points at the chin for an upright face.
        val ix = originX + (fx * axisX - fy * axisY) * unit
        val iy = originY + (fx * axisY + fy * axisX) * unit
        return ix / aspect to iy
    }

    /** Source uv -> frame (fx, fy). */
    fun fromUv(u: Float, v: Float): Pair<Float, Float> {
        val dx = (u * aspect - originX) / unit
        val dy = (v - originY) / unit
        return (dx * axisX + dy * axisY) to (-dx * axisY + dy * axisX)
    }

    /** Frame coordinates of landmark [i]. */
    fun of(face: Face, i: Int): Pair<Float, Float> = fromUv(face.x(i), face.y(i))
}
