package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.FaceEdit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What the face blocks of the develop shader read. Masks are RGBA8, [maskWidth] × [maskHeight], laid out like the SOURCE:
 * maskA = (skin × smooth, skin × even, skin × (tone/2 + 0.5), under-eye × darkCircles),
 * maskB = (eyes × eyeBright, teeth × teeth, skin × texture, lines: max of smile / mouth / wrinkle bands × their sliders),
 * maskC = (fine creases: max of tear trough / neck / chin fold bands × their sliders, under-eye bags × eyeBags,
 * fill light: max of the plump / cheeks / forehead / lift areas × their sliders, 0) — values already weighted by each face's own sliders.
 * The three are uploaded as one texture array (all 16 fragment texture units are taken, see BeautyUniforms).
 * [prims] = face warp primitives, [FaceWarp.STRIDE] floats each (see FaceWarp).
 */
class FaceRender(
    val maskWidth: Int,
    val maskHeight: Int,
    val maskA: ByteArray,
    val maskB: ByteArray,
    val maskC: ByteArray,
    val prims: FloatArray,
)

/** Rasterises the per-face regions from landmarks and weights them by each face's sliders. */
object FaceMasks {
    private val NEUTRAL: Byte = 128.toByte()

    /** (maskA, maskB, maskC) as described on [FaceRender], each w × h × 4. Faces without an edit entry (or too small) contribute nothing. */
    fun bake(faces: List<Face>, edits: List<FaceEdit>, w: Int, h: Int): Triple<ByteArray, ByteArray, ByteArray> {
        val n = max(0, w) * max(0, h)
        val a = ByteArray(n * 4)
        val b = ByteArray(n * 4)
        val c = ByteArray(n * 4)
        // Tone is neutral (128) outside faces; where faces overlap, the one covering the pixel most wins.
        for (i in 0 until n) a[i * 4 + 2] = NEUTRAL
        if (n == 0) return Triple(a, b, c)
        val toneBest = FloatArray(n)
        for ((index, face) in faces.withIndex()) {
            if (face.tooSmall) continue
            val e = edits.firstOrNull { it.index == index } ?: continue
            bakeFace(face, e, w, h, a, b, toneBest)
            bakeFaceC(face, BeautyLook.clamp(e), w, h, c)
        }
        return Triple(a, b, c)
    }

    private fun bakeFace(face: Face, e: FaceEdit, w: Int, h: Int, a: ByteArray, b: ByteArray, toneBest: FloatArray) {
        val n = w * h
        // Foundation also smooths and evens the skin (04 §4.1), at its own strength.
        val foundation = unit(e.makeup.foundation.amount)
        val smooth = max(unit(e.smooth), 0.5f * foundation)
        val even = max(unit(e.even), 0.6f * foundation)
        val tone = if (e.tone.isNaN()) 0f else e.tone.coerceIn(-1f, 1f)
        val eyeBright = unit(e.eyeBright)
        val dark = unit(e.darkCircles)
        val teeth = unit(e.teeth)
        val texture = unit(e.texture)
        val smileLines = unit(e.smileLines)
        val mouthLines = unit(e.mouthLines)
        val wrinkles = unit(e.wrinkles)

        fun px(i: Int) = face.x(i) * w
        fun py(i: Int) = face.y(i) * h
        val faceWidth = hypot(px(234) - px(454), py(234) - py(454))
        // Blur scales with the face so a close-up and a group shot get soft edges of the same relative size.
        val radius = max(1, (0.02f * faceWidth).roundToInt())
        fun soften(m: FloatArray) = SegmenterMath.boxMean(SegmenterMath.boxMean(m, w, h, radius), w, h, radius)
        fun eyeWidth(eye: IntArray) = hypot(px(eye[0]) - px(eye[8]), py(eye[0]) - py(eye[8]))
        val skinSoft = soften(skinMask(face, w, h))
        // Male mode keeps beard texture: smoothing below the nose tip drops to 30 % (13 B8).
        val beardKeep = if (e.male && smooth > 0f) beardKeep(face, w, h, ::soften) else null

        val toneByte = ((tone * 0.5f + 0.5f) * 255f).roundToInt()
        for (k in 0 until n) {
            val s = skinSoft[k]
            if (s <= 0f) continue
            maxByte(a, k * 4, s * smooth * (beardKeep?.get(k) ?: 1f))
            maxByte(a, k * 4 + 1, s * even)
            maxByte(b, k * 4 + 2, s * texture)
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

        // Face axes: horizontal along the eye line, vertical perpendicular to it pointing from forehead to chin (follows rotation).
        var hx = px(263) - px(33)
        var hy = py(263) - py(33)
        val hl = hypot(hx, hy)
        var dx = 0f
        var dy = 1f
        if (hl > 1e-3f) {
            hx /= hl; hy /= hl
            dx = -hy; dy = hx
            if (dx * (px(152) - px(10)) + dy * (py(152) - py(10)) < 0f) { dx = -dx; dy = -dy }
        } else { hx = 1f; hy = 0f }

        // Band under each eye, 0.5 to 1.3 eye heights below the lid; shared by dark circles and wrinkles.
        fun underEye(): FloatArray = lidBand(face, w, h, dx, dy, 0.5f, 1.3f)

        if (dark > 0f) {
            val soft = soften(underEye())
            for (k in 0 until n) if (soft[k] > 0f) maxByte(a, k * 4 + 3, soft[k] * dark)
        }

        // Lines go to maskB.a, each band × its slider, max-combined; every band stays inside the face oval.
        if (smileLines > 0f || mouthLines > 0f || wrinkles > 0f) {
            val oval = FloatArray(n)
            fillRing(oval, w, h, face, FaceMath.OVAL)
            val lips = FloatArray(n)
            fillRing(lips, w, h, face, FaceMath.LIPS_OUTER)
            fun put(m: FloatArray, amount: Float, clipLips: Boolean) {
                for (k in 0 until n) if (oval[k] <= 0f || (clipLips && lips[k] > 0f)) m[k] = 0f
                val soft = soften(m)
                for (k in 0 until n) if (soft[k] > 0f) maxByte(b, k * 4 + 3, soft[k] * amount)
            }
            fun band(m: FloatArray, x0: Float, y0: Float, x1: Float, y1: Float, half: Float) = segmentBand(m, w, h, x0, y0, x1, y1, half)

            if (smileLines > 0f) {
                // Nose wing to just outside the mouth corner (a quarter further along), 6 % of the face width wide.
                val m = FloatArray(n)
                for ((wing, corner) in listOf(129 to 61, 358 to 291)) {
                    val ex = px(corner) + 0.25f * (px(corner) - px(wing))
                    val ey = py(corner) + 0.25f * (py(corner) - py(wing))
                    band(m, px(wing), py(wing), ex, ey, 0.03f * faceWidth)
                }
                put(m, smileLines, clipLips = true)
            }

            if (mouthLines > 0f) {
                // Ring from 3 % to 8 % of the face width outside the outer lips.
                val m = FloatArray(n)
                fillDilated(m, w, h, face, FaceMath.LIPS_OUTER, 0.08f * faceWidth)
                val inner = FloatArray(n)
                fillDilated(inner, w, h, face, FaceMath.LIPS_OUTER, 0.03f * faceWidth)
                for (k in 0 until n) if (inner[k] > 0f) m[k] = 0f
                put(m, mouthLines, clipLips = true)
            }

            if (wrinkles > 0f) {
                val m = FloatArray(n)
                // Forehead: from just above the brows' top edge to just under the hairline point 10, 80 % of the oval width across.
                var browTop = Float.MAX_VALUE
                for (brow in listOf(FaceMath.BROW_L, FaceMath.BROW_R)) for (i in brow) browTop = minOf(browTop, px(i) * dx + py(i) * dy)
                val mx = (px(33) + px(263)) / 2f
                val my = (py(33) + py(263)) / 2f
                val midH = mx * hx + my * hy
                val near = browTop - 0.04f * faceWidth
                val far = px(10) * dx + py(10) * dy + 0.1f * faceWidth
                if (far < near) {
                    val half = 0.4f * faceWidth
                    fun pt(t: Float, s: Float) = floatArrayOf((hx * (midH + s) + dx * t) / w, (hy * (midH + s) + dy * t) / h)
                    val q = listOf(pt(far, -half), pt(far, half), pt(near, half), pt(near, -half))
                    FaceMath.fillPolygon(m, w, h, FloatArray(4) { q[it][0] }, FloatArray(4) { q[it][1] }, 1f)
                }
                // Crow's feet: a disc of 4 % of the face width just outside each outer eye corner.
                for ((corner, eye) in listOf(33 to FaceMath.EYE_L, 263 to FaceMath.EYE_R)) {
                    var ox = px(corner) - eye.map { px(it) }.average().toFloat()
                    var oy = py(corner) - eye.map { py(it) }.average().toFloat()
                    val ol = hypot(ox, oy)
                    if (ol < 1e-3f) continue
                    ox /= ol; oy /= ol
                    val r = 0.04f * faceWidth
                    val cx = px(corner) + ox * r
                    val cy = py(corner) + oy * r
                    FaceMath.fillPolygon(
                        m, w, h,
                        FloatArray(16) { (cx + r * kotlin.math.cos(it * 2f * Math.PI.toFloat() / 16f)) / w },
                        FloatArray(16) { (cy + r * kotlin.math.sin(it * 2f * Math.PI.toFloat() / 16f)) / h }, 1f,
                    )
                }
                val eyes = underEye()
                for (k in 0 until n) if (eyes[k] > 0f) m[k] = 1f
                // Soften and weight, but keep the forehead and crow's feet out of the eyes themselves.
                val hole2 = FloatArray(n)
                for (eye in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) fillRing(hole2, w, h, face, eye)
                for (k in 0 until n) if (hole2[k] > 0f) m[k] = 0f
                put(m, wrinkles, clipLips = false)
            }
        }
    }

    /** Skin = oval minus (dilated) eyes, brows and outer lips, unblurred; cut out before blurring so the holes get soft edges too. */
    private fun skinMask(face: Face, w: Int, h: Int): FloatArray {
        val n = w * h
        fun eyeWidth(eye: IntArray) = hypot((face.x(eye[0]) - face.x(eye[8])) * w, (face.y(eye[0]) - face.y(eye[8])) * h)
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
        return skin
    }

    /** Band under each eye from [nearK] to [farK] eye heights below the lower lid, along the face's vertical axis (dx, dy). */
    private fun lidBand(face: Face, w: Int, h: Int, dx: Float, dy: Float, nearK: Float, farK: Float): FloatArray {
        val m = FloatArray(w * h)
        fun px(i: Int) = face.x(i) * w
        fun py(i: Int) = face.y(i) * h
        // (eye ring, upper-lid mid point, lower-lid mid point) per eye; the first nine ring points are the lower lid.
        for ((eye, top, bottom) in listOf(Triple(FaceMath.EYE_L, 159, 145), Triple(FaceMath.EYE_R, 386, 374))) {
            val eyeH = hypot(px(top) - px(bottom), py(top) - py(bottom))
            val near = nearK * eyeH
            val far = farK * eyeH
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
        return m
    }

    /** Quad of half-width [half] px around the segment (x0, y0) -> (x1, y1), all in pixels. */
    private fun segmentBand(m: FloatArray, w: Int, h: Int, x0: Float, y0: Float, x1: Float, y1: Float, half: Float) {
        val sx = x1 - x0
        val sy = y1 - y0
        val len = hypot(sx, sy)
        if (len < 1e-3f) return
        val nx = -sy / len * half
        val ny = sx / len * half
        FaceMath.fillPolygon(
            m, w, h,
            floatArrayOf((x0 + nx) / w, (x1 + nx) / w, (x1 - nx) / w, (x0 - nx) / w),
            floatArrayOf((y0 + ny) / h, (y1 + ny) / h, (y1 - ny) / h, (y0 - ny) / h), 1f,
        )
    }

    /** Disc of radius [r] px at ([cx], [cy]) px. */
    private fun disc(m: FloatArray, w: Int, h: Int, cx: Float, cy: Float, r: Float) {
        if (r <= 0f) return
        FaceMath.fillPolygon(
            m, w, h,
            FloatArray(24) { (cx + r * kotlin.math.cos(it * 2f * Math.PI.toFloat() / 24f)) / w },
            FloatArray(24) { (cy + r * kotlin.math.sin(it * 2f * Math.PI.toFloat() / 24f)) / h }, 1f,
        )
    }

    /** 1 − 0.7 × (soft beard area): the oval below the nose tip (13 B8 keeps beard texture in male mode). */
    private fun beardKeep(face: Face, w: Int, h: Int, soften: (FloatArray) -> FloatArray): FloatArray {
        fun px(i: Int) = face.x(i) * w
        fun py(i: Int) = face.y(i) * h
        val an = SculptAnchors(::px, ::py)
        val m = FloatArray(w * h)
        fillRing(m, w, h, face, FaceMath.OVAL)
        val noseT = px(1) * an.vx + py(1) * an.vy
        for (y in 0 until h) for (x in 0 until w) {
            if ((x + 0.5f) * an.vx + (y + 0.5f) * an.vy < noseT) m[y * w + x] = 0f
        }
        val soft = soften(m)
        return FloatArray(w * h) { 1f - 0.7f * soft[it] }
    }

    /**
     * maskC of one face (13 B3–B5), [e] already clamped. Our own placement (w = face width, ew / eyeH = eye width / height):
     * - eye bags (G): 0.4..2.0 eye heights under the lower lid, eyes cut out; a bag and its shadow sit lower and wider than a dark circle;
     * - tear trough (R): from the inner eye corner + 0.25 ew down to the lower-lid middle + 0.45 ew down, half width 0.12 ew;
     * - neck lines (R): 0.08..0.5 w below the chin, ±0.28 w across, outside the face oval;
     * - double-chin fold (R, × 0.7): up to 0.12 w outside the lower jaw (lower half of the lower face);
     * - fill light (B), × skin: temples and cheek hollows r 0.1 w × 0.5 plump, apples r 0.09 w × 0.7 cheeks,
     *   forehead r 0.14 w × 0.6 forehead fill, cheekbones r 0.08 w × 0.4 lift (SculptAnchors).
     */
    private fun bakeFaceC(face: Face, e: FaceEdit, w: Int, h: Int, c: ByteArray) {
        if (!BeautyLook.usesMaskC(e)) return
        val n = w * h
        fun px(i: Int) = face.x(i) * w
        fun py(i: Int) = face.y(i) * h
        val an = SculptAnchors(::px, ::py)
        if (!an.valid) return
        val fw = an.width
        val radius = max(1, (0.02f * fw).roundToInt())
        fun soften(m: FloatArray) = SegmenterMath.boxMean(SegmenterMath.boxMean(m, w, h, radius), w, h, radius)
        fun put(m: FloatArray, amount: Float, ch: Int) {
            val soft = soften(m)
            for (k in 0 until n) if (soft[k] > 0f) maxByte(c, k * 4 + ch, soft[k] * amount)
        }
        val eyes = FloatArray(n)
        for (eye in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) fillRing(eyes, w, h, face, eye)
        val oval = FloatArray(n)
        fillRing(oval, w, h, face, FaceMath.OVAL)
        fun t(x: Float, y: Float) = x * an.vx + y * an.vy
        fun s(x: Float, y: Float) = x * an.hx + y * an.hy
        fun at(sv: Float, tv: Float) = floatArrayOf(an.hx * sv + an.vx * tv, an.hy * sv + an.vy * tv)

        if (e.eyeBags > 0f) {
            val m = lidBand(face, w, h, an.vx, an.vy, 0.4f, 2.0f)
            for (k in 0 until n) if (eyes[k] > 0f) m[k] = 0f
            put(m, e.eyeBags, 1)
        }

        // Fine creases share R, max-combined.
        if (e.tearTrough > 0f) {
            val m = FloatArray(n)
            for ((inner, mid, outer) in listOf(Triple(133, 145, 33), Triple(362, 374, 263))) {
                val ew = hypot(px(outer) - px(inner), py(outer) - py(inner))
                segmentBand(
                    m, w, h,
                    px(inner) + an.vx * 0.25f * ew, py(inner) + an.vy * 0.25f * ew,
                    px(mid) + an.vx * 0.45f * ew, py(mid) + an.vy * 0.45f * ew, 0.12f * ew,
                )
            }
            for (k in 0 until n) if (eyes[k] > 0f) m[k] = 0f
            put(m, e.tearTrough, 0)
        }
        if (e.neckLines > 0f) {
            val m = FloatArray(n)
            val ct = t(px(152), py(152))
            val cs = s(px(152), py(152))
            val q = listOf(at(cs - 0.28f * fw, ct + 0.08f * fw), at(cs + 0.28f * fw, ct + 0.08f * fw), at(cs + 0.28f * fw, ct + 0.5f * fw), at(cs - 0.28f * fw, ct + 0.5f * fw))
            FaceMath.fillPolygon(m, w, h, FloatArray(4) { q[it][0] / w }, FloatArray(4) { q[it][1] / h }, 1f)
            for (k in 0 until n) if (oval[k] > 0f) m[k] = 0f
            put(m, e.neckLines, 0)
        }
        if (e.doubleChin > 0f) {
            val m = FloatArray(n)
            fillDilated(m, w, h, face, FaceMath.OVAL, 0.12f * fw)
            // Lower half of the lower face only: from halfway between the cheek line (234 / 454) and the chin downward.
            val midT = (t(px(234), py(234)) + t(px(454), py(454))) / 2f
            val from = (midT + t(px(152), py(152))) / 2f
            for (y in 0 until h) for (x in 0 until w) {
                val k = y * w + x
                if (oval[k] > 0f || t(x + 0.5f, y + 0.5f) < from) m[k] = 0f
            }
            put(m, 0.7f * e.doubleChin, 0)
        }

        if (e.plump > 0f || e.cheeks > 0f || e.foreheadFill > 0f || e.lift > 0f) {
            val skin = soften(skinMask(face, w, h))
            fun light(points: List<FloatArray>, r: Float, amount: Float) {
                if (amount <= 0f) return
                val m = FloatArray(n)
                for (p in points) disc(m, w, h, p[0], p[1], r)
                val soft = soften(m)
                for (k in 0 until n) if (soft[k] > 0f && skin[k] > 0f) maxByte(c, k * 4 + 2, soft[k] * skin[k] * amount)
            }
            light(an.temples + an.hollows, 0.1f * fw, 0.5f * e.plump)
            light(an.apples, 0.09f * fw, 0.7f * e.cheeks)
            light(listOf(an.forehead), 0.14f * fw, 0.6f * e.foreheadFill)
            light(an.cheekbones, 0.08f * fw, 0.4f * e.lift)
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
    // 128 since batch 24 (fill / lift / double chin / symmetry); one face with every slider on uses about 70.
    const val MAX_PRIMS = 128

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
            // Positive = lower hairline: apply() samples at p - shift, so a shift along +v (towards the chin) samples from above and the hair moves down.
            if (e.hairline != 0f) {
                for ((i, k) in HAIRLINE_POINTS) move(i, vx * e.hairline * 0.06f * k * w, vy * e.hairline * 0.06f * k * w, 0.3f * w)
            }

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

            sculpt(e, ::px, ::py, aspect, w, hx, hy, vx, vy, midX, midY, ::add)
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

    /**
     * Batch 24 primitives of one face, in isotropic units ([px] / [py], face width [w], unit axes h and v, v towards the
     * chin, (midX, midY) = middle of 234 / 454). Content moves along a MOVE shift (apply samples at p − shift). Our values:
     * - plump (13 B4): zoom 0.10 at the temples and cheek hollows, radius 0.14 w;
     * - apple cheeks: zoom 0.12 at the apples, radius 0.11 w; forehead fill: zoom 0.08 at the forehead, radius 0.22 w;
     * - lift: up the face axis, eye corners 0.012 w (radius 0.09 w), cheekbones 0.02 w (0.14 w), jowls 172 / 397
     *   0.025 w plus 0.01 w towards the midline (0.16 w);
     * - double chin (13 B5): at 136, 149, 152, 378, 365, centred 0.07 w outside the jaw, 0.03 w towards the face centre,
     *   radius 0.13 w, so nothing more than 0.2 w below the jaw (a collar) moves;
     * - symmetry (13 B7): see [symmetry].
     */
    private fun sculpt(
        e: FaceEdit, px: (Int) -> Float, py: (Int) -> Float, aspect: Float, w: Float,
        hx: Float, hy: Float, vx: Float, vy: Float, midX: Float, midY: Float,
        add: (Int, Float, Float, Float, Float, Float) -> Unit,
    ) {
        if (e.plump <= 0f && e.cheeks <= 0f && e.foreheadFill <= 0f && e.lift <= 0f && e.doubleChin <= 0f && e.symmetry <= 0f) return
        val an = SculptAnchors(px, py)
        fun zoomAt(p: FloatArray, amount: Float, radius: Float) = add(TYPE_ZOOM, p[0] / aspect, p[1], radius, amount, 0f)
        // Shift capped at 0.4 R like FaceWarp's own move, so a sample never jumps over the radius.
        fun moveAt(x: Float, y: Float, sx: Float, sy: Float, radius: Float) {
            val len = hyp(sx, sy)
            val k = if (len > 0.4f * radius) 0.4f * radius / len else 1f
            add(TYPE_MOVE, x / aspect, y, radius, sx * k / aspect, sy * k)
        }

        if (e.plump > 0f) for (p in an.temples + an.hollows) zoomAt(p, 0.10f * e.plump, 0.14f * w)
        if (e.cheeks > 0f) for (p in an.apples) zoomAt(p, 0.12f * e.cheeks, 0.11f * w)
        if (e.foreheadFill > 0f) zoomAt(an.forehead, 0.08f * e.foreheadFill, 0.22f * w)
        if (e.lift > 0f) {
            val l = e.lift * w
            for (i in intArrayOf(33, 263)) moveAt(px(i), py(i), -vx * 0.012f * l, -vy * 0.012f * l, 0.09f * w)
            for (p in an.cheekbones) moveAt(p[0], p[1], -vx * 0.02f * l, -vy * 0.02f * l, 0.14f * w)
            for (i in intArrayOf(172, 397)) {
                val side = (midX - px(i)) * hx + (midY - py(i)) * hy
                val inward = if (side > 0f) 0.01f * l else if (side < 0f) -0.01f * l else 0f
                moveAt(px(i), py(i), -vx * 0.025f * l + hx * inward, -vy * 0.025f * l + hy * inward, 0.16f * w)
            }
        }
        if (e.doubleChin > 0f) {
            for (i in DOUBLE_CHIN_POINTS) {
                var nx = px(i) - midX
                var ny = py(i) - midY
                val nl = hyp(nx, ny)
                if (nl < 1e-6f) continue
                nx /= nl; ny /= nl
                val d = 0.03f * e.doubleChin * w
                moveAt(px(i) + nx * 0.07f * w, py(i) + ny * 0.07f * w, -nx * d, -ny * d, 0.13f * w)
            }
        }
        if (e.symmetry > 0f) symmetry(e.symmetry, px, py, w, hx, hy, ::moveAt)
    }

    /**
     * Symmetry (13 B7): feature groups (eye rings, brow rings, mouth corners, nose wings, cheek apples, four contour pairs)
     * move by [amount] × (mean of the group and its partner mirrored across the face axis − the group); the nose tip and the
     * chin move onto the axis. The axis runs along the face's vertical through the mean of the pair midpoints. Each shift is
     * capped at 0.04 face widths, and the whole effect fades out as the head turns (yaw = |d(1, 234) − d(1, 454)| / width
     * from 0.1 to 0.25): mirroring a turned face in 2D would "fix" its perspective.
     */
    private fun symmetry(
        amount: Float, px: (Int) -> Float, py: (Int) -> Float, w: Float, hx: Float, hy: Float,
        moveAt: (Float, Float, Float, Float, Float) -> Unit,
    ) {
        val yaw = abs(hyp(px(1) - px(234), py(1) - py(234)) - hyp(px(1) - px(454), py(1) - py(454))) / w
        val k = amount * (1f - (yaw - 0.1f) / 0.15f).coerceIn(0f, 1f)
        if (k <= 0f) return
        fun centroid(idx: IntArray) = floatArrayOf(idx.map { px(it) }.average().toFloat(), idx.map { py(it) }.average().toFloat())
        fun size(a: Int, b: Int) = hyp(px(a) - px(b), py(a) - py(b))
        // (left group, right group, radius) per feature.
        val groups = ArrayList<Triple<FloatArray, FloatArray, Float>>()
        groups += Triple(centroid(FaceMath.EYE_L), centroid(FaceMath.EYE_R), 1.3f * size(33, 133))
        groups += Triple(centroid(FaceMath.BROW_L), centroid(FaceMath.BROW_R), 0.9f * size(FaceMath.BROW_L[0], FaceMath.BROW_L[4]))
        for ((l, r, rad) in SYMMETRY_PAIRS) groups += Triple(floatArrayOf(px(l), py(l)), floatArrayOf(px(r), py(r)), rad * w)
        var cx = 0f
        var cy = 0f
        for ((l, r, _) in groups) { cx += (l[0] + r[0]) / 2f; cy += (l[1] + r[1]) / 2f }
        cx /= groups.size; cy /= groups.size
        fun across(x: Float, y: Float) = (x - cx) * hx + (y - cy) * hy
        val cap = 0.04f * w
        fun shift(x: Float, y: Float, tx: Float, ty: Float, radius: Float) {
            var sx = (tx - x) * k
            var sy = (ty - y) * k
            val len = hyp(sx, sy)
            if (len < 0.001f * w || radius <= 0f) return
            if (len > cap) { sx *= cap / len; sy *= cap / len }
            moveAt(x, y, sx, sy, radius)
        }
        for ((l, r, rad) in groups) {
            // Mirror of p: p − 2 (p·h across the axis) h.
            val ml = across(l[0], l[1])
            val mr = across(r[0], r[1])
            shift(l[0], l[1], (l[0] + r[0] - 2f * mr * hx) / 2f, (l[1] + r[1] - 2f * mr * hy) / 2f, rad)
            shift(r[0], r[1], (r[0] + l[0] - 2f * ml * hx) / 2f, (r[1] + l[1] - 2f * ml * hy) / 2f, rad)
        }
        for ((i, rad) in listOf(1 to 0.1f, 152 to 0.14f)) {
            val a = across(px(i), py(i))
            shift(px(i), py(i), px(i) - a * hx, py(i) - a * hy, rad * w)
        }
    }

    private const val TYPE_ZOOM = 0
    private const val TYPE_MOVE = 1

    // Cheek and jaw landmarks, left side of the image first then right.
    private val SLIM_POINTS = intArrayOf(234, 93, 132, 58, 172, 136, 454, 323, 361, 288, 397, 365)
    // Top of the face oval: landmark and share of the full hairline shift (centre strongest).
    private val HAIRLINE_POINTS = listOf(10 to 1f, 109 to 0.85f, 338 to 0.85f, 67 to 0.6f, 297 to 0.6f, 103 to 0.35f, 332 to 0.35f)
    private val JAW_POINTS = intArrayOf(172, 136, 150, 397, 365, 379)
    // Under-jaw points for the double chin, left to right.
    private val DOUBLE_CHIN_POINTS = intArrayOf(136, 149, 152, 378, 365)
    // Mirror landmark pairs (left, right) and radius in face widths: mouth corners, nose wings, cheek apples, contour.
    private val SYMMETRY_PAIRS = listOf(
        Triple(61, 291, 0.08f), Triple(129, 358, 0.07f), Triple(50, 280, 0.1f),
        Triple(234, 454, 0.14f), Triple(132, 361, 0.14f), Triple(172, 397, 0.14f), Triple(149, 378, 0.14f),
    )

    // NaN -> 0 and ±1 range, so a bad value can never reach the shader.
    private fun sane(e: FaceEdit): FaceEdit {
        fun c(x: Float) = if (x.isNaN()) 0f else x.coerceIn(-1f, 1f)
        fun u(x: Float) = if (x.isNaN()) 0f else x.coerceIn(0f, 1f)
        return e.copy(
            slim = c(e.slim), jaw = c(e.jaw), chin = c(e.chin), forehead = c(e.forehead), hairline = c(e.hairline),
            eyeSize = c(e.eyeSize), eyeDistance = c(e.eyeDistance), nose = c(e.nose), mouth = c(e.mouth),
            plump = u(e.plump), lift = u(e.lift), cheeks = u(e.cheeks), foreheadFill = u(e.foreheadFill),
            doubleChin = u(e.doubleChin), symmetry = u(e.symmetry),
        )
    }
}
