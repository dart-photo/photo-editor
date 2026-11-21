package app.lumen.editor.engine

import app.lumen.editor.engine.ai.FaceMath
import kotlin.math.sqrt

/**
 * Face axes and the "sculpt" anchors of 13 B4, shared by the fill-light mask (FaceMasks) and the bulge / lift warp
 * (FaceWarp) so the light and the bulge land on the same spot. [px] / [py] give landmark i in any isotropic space
 * (mask pixels, or uv with x scaled by the aspect). Anchors are ([left of the image], [right]) pairs of (x, y).
 *
 * Our own placement, from landmarks the Face Landmarker reports reliably:
 * - temple = 35 % of the way from the oval at brow height (21 / 251) to the brow's outer end;
 * - cheek hollow = 40 % of the way from the lower-cheek oval point (132 / 361) to the cheek apple (50 / 280);
 * - apple = the cheek apple point raised by 3 % of the face width;
 * - cheekbone = 35 % of the way from the cheek side (234 / 454) to the apple, raised by 4 % of the face width;
 * - forehead = 40 % of the way from the top of the oval (10) to the point between the brows (168).
 */
class SculptAnchors(px: (Int) -> Float, py: (Int) -> Float) {
    /** Face width (234 -> 454), in the space of px / py. */
    val width: Float
    /** Unit horizontal axis (along the eye line, 33 -> 263) and unit vertical axis (forehead -> chin). */
    val hx: Float
    val hy: Float
    val vx: Float
    val vy: Float
    /** False for a degenerate face (zero width or eye line); every anchor is then (0, 0). */
    val valid: Boolean

    val temples: List<FloatArray>
    val hollows: List<FloatArray>
    val apples: List<FloatArray>
    val cheekbones: List<FloatArray>
    val forehead: FloatArray

    init {
        fun len(x: Float, y: Float) = sqrt(x * x + y * y)
        width = len(px(234) - px(454), py(234) - py(454))
        var ax = px(263) - px(33)
        var ay = py(263) - py(33)
        val al = len(ax, ay)
        valid = width > 1e-6f && al > 1e-6f
        if (valid) { ax /= al; ay /= al } else { ax = 1f; ay = 0f }
        var bx = -ay
        var by = ax
        if (bx * (px(152) - px(10)) + by * (py(152) - py(10)) < 0f) { bx = -bx; by = -by }
        hx = ax; hy = ay; vx = bx; vy = by

        fun lerp(i: Int, j: Int, t: Float) = floatArrayOf(px(i) + (px(j) - px(i)) * t, py(i) + (py(j) - py(i)) * t)
        fun up(p: FloatArray, k: Float) = floatArrayOf(p[0] - vx * k * width, p[1] - vy * k * width)
        temples = listOf(lerp(21, FaceMath.BROW_L[0], 0.35f), lerp(251, FaceMath.BROW_R[0], 0.35f))
        hollows = listOf(lerp(132, 50, 0.4f), lerp(361, 280, 0.4f))
        apples = listOf(up(floatArrayOf(px(50), py(50)), 0.03f), up(floatArrayOf(px(280), py(280)), 0.03f))
        cheekbones = listOf(up(lerp(234, 50, 0.35f), 0.04f), up(lerp(454, 280, 0.35f), 0.04f))
        forehead = lerp(10, 168, 0.4f)
    }
}
