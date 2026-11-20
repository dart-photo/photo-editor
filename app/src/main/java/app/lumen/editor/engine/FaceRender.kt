package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.FaceEdit
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What the face blocks of the develop shader read. Masks are RGBA8, [maskWidth] × [maskHeight], laid out like the SOURCE:
 * maskA = (skin × smooth, skin × even, skin × (tone/2 + 0.5), under-eye × darkCircles),
 * maskB = (eyes × eyeBright, teeth × teeth, skin, 0) — values already weighted by each face's own sliders.
 * [prims] = face warp primitives, [FaceWarp.STRIDE] floats each (see FaceWarp).
 */
class FaceRender(val maskWidth: Int, val maskHeight: Int, val maskA: ByteArray, val maskB: ByteArray, val prims: FloatArray)

/** Rasterises the per-face regions from landmarks and weights them by each face's sliders. */
object FaceMasks {
    private val NEUTRAL: Byte = 128.toByte()

    /** (maskA, maskB) as described on [FaceRender], each w × h × 4. Faces without an edit entry (or too small) contribute nothing. */
    fun bake(faces: List<Face>, edits: List<FaceEdit>, w: Int, h: Int): Pair<ByteArray, ByteArray> {
        val n = max(0, w) * max(0, h)
        val a = ByteArray(n * 4)
        val b = ByteArray(n * 4)
        // Tone is neutral (128) outside faces; where faces overlap, the one covering the pixel most wins.
        for (i in 0 until n) a[i * 4 + 2] = NEUTRAL
        if (n == 0) return a to b
        val toneBest = FloatArray(n)
        for ((index, face) in faces.withIndex()) {
            if (face.tooSmall) continue
            val e = edits.firstOrNull { it.index == index } ?: continue
            bakeFace(face, e, w, h, a, b, toneBest)
        }
        return a to b
    }

    private fun bakeFace(face: Face, e: FaceEdit, w: Int, h: Int, a: ByteArray, b: ByteArray, toneBest: FloatArray) {
        val n = w * h
        val smooth = unit(e.smooth)
        val even = unit(e.even)
        val tone = if (e.tone.isNaN()) 0f else e.tone.coerceIn(-1f, 1f)
        val eyeBright = unit(e.eyeBright)
        val dark = unit(e.darkCircles)
        val teeth = unit(e.teeth)

        fun px(i: Int) = face.x(i) * w
        fun py(i: Int) = face.y(i) * h
        val faceWidth = hypot(px(234) - px(454), py(234) - py(454))
        // Blur scales with the face so a close-up and a group shot get soft edges of the same relative size.
        val radius = max(1, (0.02f * faceWidth).roundToInt())
        fun soften(m: FloatArray) = SegmenterMath.boxMean(SegmenterMath.boxMean(m, w, h, radius), w, h, radius)
        fun eyeWidth(eye: IntArray) = hypot(px(eye[0]) - px(eye[8]), py(eye[0]) - py(eye[8]))

        // Skin = oval minus (dilated) eyes, brows and outer lips; cut out before blurring so the holes get soft edges too.
        val skin = FloatArray(n)
        fillRing(skin, w, h, face, FaceMath.OVAL)
        val hole = FloatArray(n)
        for (eye in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) {
            // 25 % wider overall, so each side grows by an eighth of the eye width.
            fillDilated(hole, w, h, face, eye, 0.125f * eyeWidth(eye))
        }
        for (brow in listOf(FaceMath.BROW_L, FaceMath.BROW_R)) {
            // Both brow edges run outer to inner; reverse the second to get a ring.
            val half = brow.size / 2
            val ring = IntArray(brow.size) { if (it < half) brow[it] else brow[brow.size - 1 - (it - half)] }
            fillRing(hole, w, h, face, ring)
        }
        fillRing(hole, w, h, face, FaceMath.LIPS_OUTER)
        for (k in 0 until n) if (hole[k] > 0f) skin[k] = 0f
        val skinSoft = soften(skin)

        val toneByte = ((tone * 0.5f + 0.5f) * 255f).roundToInt()
        for (k in 0 until n) {
            val s = skinSoft[k]
            if (s <= 0f) continue
            maxByte(a, k * 4, s * smooth)
            maxByte(a, k * 4 + 1, s * even)
            maxByte(b, k * 4 + 2, s)
            if (s > toneBest[k]) {
                toneBest[k] = s
                a[k * 4 + 2] = (128f + s * (toneByte - 128f)).roundToInt().coerceIn(0, 255).toByte()
            }
        }

        if (eyeBright > 0f) {
            val m = FloatArray(n)
            for (eye in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) fillDilated(m, w, h, face, eye, 0.04f * eyeWidth(eye))
            val soft = soften(m)
            for (k in 0 until n) if (soft[k] > 0f) maxByte(b, k * 4, soft[k] * eyeBright)
        }

        if (teeth > 0f) {
            val m = FloatArray(n)
            fillRing(m, w, h, face, FaceMath.LIPS_INNER)
            val soft = soften(m)
            for (k in 0 until n) if (soft[k] > 0f) maxByte(b, k * 4 + 1, soft[k] * teeth)
        }

        if (dark > 0f) {
            // Face vertical axis: perpendicular to the eye line, pointing from forehead to chin (so it follows rotation).
            var hx = px(263) - px(33)
            var hy = py(263) - py(33)
            val hl = hypot(hx, hy)
            var dx = 0f
            var dy = 1f
            if (hl > 1e-3f) {
                hx /= hl; hy /= hl
                dx = -hy; dy = hx
                if (dx * (px(152) - px(10)) + dy * (py(152) - py(10)) < 0f) { dx = -dx; dy = -dy }
            }
            val m = FloatArray(n)
            // (eye ring, upper-lid mid point, lower-lid mid point) per eye; the first nine ring points are the lower lid.
            for ((eye, top, bottom) in listOf(Triple(FaceMath.EYE_L, 159, 145), Triple(FaceMath.EYE_R, 386, 374))) {
                val eyeH = hypot(px(top) - px(bottom), py(top) - py(bottom))
                // Band centre 0.9 eye heights below the lid, 0.8 eye heights tall: from 0.5 to 1.3.
                val near = 0.5f * eyeH
                val far = 1.3f * eyeH
                val lid = eye.copyOfRange(0, 9)
                val xs = FloatArray(lid.size * 2)
                val ys = FloatArray(lid.size * 2)
                for ((j, idx) in lid.withIndex()) {
                    xs[j] = (px(idx) + dx * near) / w
                    ys[j] = (py(idx) + dy * near) / h
                    val r = lid.size * 2 - 1 - j
                    xs[r] = (px(idx) + dx * far) / w
                    ys[r] = (py(idx) + dy * far) / h
                }
                FaceMath.fillPolygon(m, w, h, xs, ys, 1f)
            }
            val soft = soften(m)
            for (k in 0 until n) if (soft[k] > 0f) maxByte(a, k * 4 + 3, soft[k] * dark)
        }
    }

    private fun unit(v: Float) = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)

    private fun maxByte(buf: ByteArray, at: Int, v: Float) {
        val q = (v * 255f).roundToInt().coerceIn(0, 255)
        if (q > (buf[at].toInt() and 255)) buf[at] = q.toByte()
    }

    private fun fillRing(mask: FloatArray, w: Int, h: Int, face: Face, idx: IntArray) =
        FaceMath.fillPolygon(mask, w, h, FloatArray(idx.size) { face.x(idx[it]) }, FloatArray(idx.size) { face.y(idx[it]) }, 1f)

    /** Fills the ring with every vertex pushed [padPx] pixels away from the centroid (grid pixels are square: it is laid out like the source). */
    private fun fillDilated(mask: FloatArray, w: Int, h: Int, face: Face, idx: IntArray, padPx: Float) {
        val xs = FloatArray(idx.size) { face.x(idx[it]) * w }
        val ys = FloatArray(idx.size) { face.y(idx[it]) * h }
        val cx = xs.average().toFloat()
        val cy = ys.average().toFloat()
        for (i in xs.indices) {
            val vx = xs[i] - cx
            val vy = ys[i] - cy
            val len = hypot(vx, vy)
            if (len > 1e-3f) { xs[i] += vx / len * padPx; ys[i] += vy / len * padPx }
            xs[i] /= w
            ys[i] /= h
        }
        FaceMath.fillPolygon(mask, w, h, xs, ys, 1f)
    }
}

/** Builds the reshape primitives from landmarks and each face's sliders (Task 2). */
object FaceWarp {
    /** Floats per primitive; layout documented in FaceWarp (Task 2). */
    const val STRIDE = 8
    const val MAX_PRIMS = 64

    /** [srcAspect] = source width / height. Empty when nothing is reshaped. */
    @Suppress("UNUSED_PARAMETER")
    fun primitives(faces: List<Face>, edits: List<FaceEdit>, srcAspect: Float): FloatArray = FloatArray(0)
}
