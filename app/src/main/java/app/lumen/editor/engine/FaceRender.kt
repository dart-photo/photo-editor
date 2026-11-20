package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit

/**
 * What the face blocks of the develop shader read. Masks are RGBA8, [maskWidth] × [maskHeight], laid out like the SOURCE:
 * maskA = (skin × smooth, skin × even, skin × (tone/2 + 0.5), under-eye × darkCircles),
 * maskB = (eyes × eyeBright, teeth × teeth, skin, 0) — values already weighted by each face's own sliders.
 * [prims] = face warp primitives, [FaceWarp.STRIDE] floats each (see FaceWarp).
 */
class FaceRender(val maskWidth: Int, val maskHeight: Int, val maskA: ByteArray, val maskB: ByteArray, val prims: FloatArray)

/** Rasterises the per-face regions from landmarks and weights them by each face's sliders (Task 1). */
object FaceMasks {
    /** (maskA, maskB) as described on [FaceRender], each w × h × 4. Faces without an edit entry contribute nothing. */
    fun bake(faces: List<Face>, edits: List<FaceEdit>, w: Int, h: Int): Pair<ByteArray, ByteArray> =
        ByteArray(w * h * 4).also { a -> for (i in 0 until w * h) a[i * 4 + 2] = 128.toByte() } to ByteArray(w * h * 4)
}

/** Builds the reshape primitives from landmarks and each face's sliders (Task 2). */
object FaceWarp {
    /** Floats per primitive; layout documented in FaceWarp (Task 2). */
    const val STRIDE = 8
    const val MAX_PRIMS = 64

    /** [srcAspect] = source width / height. Empty when nothing is reshaped. */
    fun primitives(faces: List<Face>, edits: List<FaceEdit>, srcAspect: Float): FloatArray {
        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
        val out = ArrayList<Float>()
        fun add(type: Int, cx: Float, cy: Float, radius: Float, a: Float, b: Float) {
            if (out.size / STRIDE >= MAX_PRIMS || radius <= 0f || !radius.isFinite()) return
            out.addAll(listOf(type.toFloat(), cx, cy, radius, a, b, 0f, 0f))
        }
        for ((fi, face) in faces.withIndex()) {
            if (face.tooSmall) continue
            val raw = edits.firstOrNull { it.index == fi } ?: continue
            val e = sane(raw)
            // Isotropic points (units of image height): x scaled by the aspect so distances and axes are true.
            fun px(i: Int) = face.x(i) * aspect
            fun py(i: Int) = face.y(i)
            fun dist(i: Int, j: Int) = hyp(px(i) - px(j), py(i) - py(j))
            val w = dist(234, 454)
            if (w < 1e-6f) continue
            // Face horizontal axis (33 -> 263) and the perpendicular pointing at the chin, so tilted faces reshape along their own axes.
            var hx = px(263) - px(33)
            var hy = py(263) - py(33)
            val hl = hyp(hx, hy)
            if (hl < 1e-6f) continue
            hx /= hl; hy /= hl
            var vx = -hy
            var vy = hx
            if (vx * (px(152) - px(10)) + vy * (py(152) - py(10)) < 0f) { vx = -vx; vy = -vy }
            val midX = (px(234) + px(454)) / 2f
            val midY = (py(234) + py(454)) / 2f

            // Shift (isotropic) -> uv shift, capped at 0.4 R so a sample never jumps over the radius.
            fun move(i: Int, sx: Float, sy: Float, radius: Float) {
                val len = hyp(sx, sy)
                val k = if (len > 0.4f * radius) 0.4f * radius / len else 1f
                add(TYPE_MOVE, face.x(i), face.y(i), radius, sx * k / aspect, sy * k)
            }
            // +1 = towards the face midline along the face's horizontal axis, -1 = away.
            fun towardMid(i: Int): Float {
                val s = (midX - px(i)) * hx + (midY - py(i)) * hy
                return if (s > 0f) 1f else if (s < 0f) -1f else 0f
            }
            fun pinch(points: IntArray, amount: Float, radius: Float) {
                if (amount == 0f) return
                for (i in points) {
                    val d = towardMid(i) * amount * 0.04f * w
                    move(i, hx * d, hy * d, radius)
                }
            }

            pinch(SLIM_POINTS, e.slim, 0.22f * w)
            pinch(JAW_POINTS, e.jaw, 0.22f * w)
            if (e.chin != 0f) move(152, vx * e.chin * 0.05f * w, vy * e.chin * 0.05f * w, 0.22f * w)
            if (e.forehead != 0f) move(10, -vx * e.forehead * 0.05f * w, -vy * e.forehead * 0.05f * w, 0.35f * w)

            val eyeRadL = 1.6f * dist(33, 133)
            val eyeRadR = 1.6f * dist(362, 263)
            if (e.eyeSize != 0f) {
                add(TYPE_ZOOM, face.x(468), face.y(468), eyeRadL, e.eyeSize * 0.3f, 0f)
                add(TYPE_ZOOM, face.x(473), face.y(473), eyeRadR, e.eyeSize * 0.3f, 0f)
            }
            if (e.eyeDistance != 0f) {
                // Positive = eyes further apart: content moves away from the midline.
                for ((i, r) in listOf(468 to eyeRadL, 473 to eyeRadR)) {
                    val d = -towardMid(i) * e.eyeDistance * 0.03f * w
                    move(i, hx * d, hy * d, r)
                }
            }
            // Positive nose = smaller nose, hence a negative zoom.
            if (e.nose != 0f) add(TYPE_ZOOM, face.x(1), face.y(1), 1.3f * dist(129, 358), -e.nose * 0.25f, 0f)
            if (e.mouth != 0f) {
                add(
                    TYPE_ZOOM, (face.x(13) + face.x(14)) / 2f, (face.y(13) + face.y(14)) / 2f,
                    0.9f * dist(61, 291), e.mouth * 0.25f, 0f,
                )
            }
        }
        return out.toFloatArray()
    }

    /** Same maths as the face warp block of the develop shader: each primitive in turn, clamped to the image. */
    fun apply(prims: FloatArray, u: Float, v: Float, srcAspect: Float): Pair<Float, Float> {
        var x = u
        var y = v
        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
        for (k in 0 until prims.size / STRIDE) {
            val o = k * STRIDE
            val cx = prims[o + 1]
            val cy = prims[o + 2]
            val radius = prims[o + 3]
            val r = hyp((x - cx) * aspect, y - cy)
            if (r >= radius) continue
            val t = r / radius
            val k1 = 1f - t * t
            val f = k1 * k1
            if (prims[o] < 0.5f) {
                val s = 1f - prims[o + 4] * f
                x = cx + (x - cx) * s
                y = cy + (y - cy) * s
            } else {
                x -= prims[o + 4] * f
                y -= prims[o + 5] * f
            }
            x = x.coerceIn(0f, 1f)
            y = y.coerceIn(0f, 1f)
        }
        return x to y
    }

    private fun hyp(a: Float, b: Float) = kotlin.math.sqrt(a * a + b * b)

    private const val TYPE_ZOOM = 0
    private const val TYPE_MOVE = 1

    // Cheek and jaw landmarks, left side of the image first then right.
    private val SLIM_POINTS = intArrayOf(234, 93, 132, 58, 172, 136, 454, 323, 361, 288, 397, 365)
    private val JAW_POINTS = intArrayOf(172, 136, 150, 397, 365, 379)

    // NaN -> 0 and ±1 range, so a bad value can never reach the shader.
    private fun sane(e: FaceEdit): FaceEdit {
        fun c(x: Float) = if (x.isNaN()) 0f else x.coerceIn(-1f, 1f)
        return e.copy(
            slim = c(e.slim), jaw = c(e.jaw), chin = c(e.chin), forehead = c(e.forehead),
            eyeSize = c(e.eyeSize), eyeDistance = c(e.eyeDistance), nose = c(e.nose), mouth = c(e.mouth),
        )
    }
}
