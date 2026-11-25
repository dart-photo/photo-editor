package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupItem
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Face-wide makeup (04 §4.1): foundation, contour, highlight, blush, brows, lips.
 * Shapes are drawn in the face frame (units of the inter-iris distance) or from landmarks, so they follow tilt and size.
 */
object MakeupFace {
    private const val WHITE = 0xFFFFFFFFL

    fun paint(canvas: MakeupCanvas, face: Face, frame: FaceFrame, m: Makeup) {
        val p = Painter(canvas, face, frame)
        if (amount(m.foundation) > 0f) p.foundation(m.foundation)
        if (amount(m.contour) > 0f) p.contour(m.contour)
        if (amount(m.highlight) > 0f) p.highlight(m.highlight)
        if (amount(m.blush) > 0f) p.blush(m.blush)
        if (amount(m.brows) > 0f) p.brows(m.brows)
        if (amount(m.lips) > 0f) p.lips(m.lips)
    }

    private fun amount(i: MakeupItem) = if (i.amount.isNaN()) 0f else i.amount.coerceIn(0f, 1f)

    private fun style(i: MakeupItem, ids: List<String>) = if (i.style in ids) i.style else ids[0]

    private fun color(i: MakeupItem, palette: List<Long>) = if (i.color == 0L) palette[0] else i.color

    private class Painter(val c: MakeupCanvas, val face: Face, val fr: FaceFrame) {
        val fw = max(1f, hypot(gx(234) - gx(454), gy(234) - gy(454)))
        // Frame angle in the (square-pixel) grid, for ellipses that turn with the face.
        val tilt = atan2(fr.axisY, fr.axisX)

        // Eye openings and the inner mouth: never coloured by anything except lens / catchlight (other tasks).
        private val keepOut: FloatArray by lazy {
            val k = c.mask()
            c.fillLandmarks(k, face, FaceMath.EYE_L)
            c.fillLandmarks(k, face, FaceMath.EYE_R)
            c.fillLandmarks(k, face, FaceMath.LIPS_INNER)
            k
        }

        // Face oval, softly: keeps cheek / jaw shading from spilling onto hair and background.
        private val ovalSoft: FloatArray by lazy {
            val o = c.mask()
            c.fillLandmarks(o, face, FaceMath.OVAL)
            c.soften(o, 0.03f * fw)
        }

        fun gx(i: Int) = c.gx(face.x(i))
        fun gy(i: Int) = c.gy(face.y(i))
        fun px(len: Float) = len * fr.unit * c.pxPerHeight
        fun f(i: Int) = fr.of(face, i)

        fun ell(m: FloatArray, fx: Float, fy: Float, rx: Float, ry: Float, angle: Float = 0f, soft: Float = 1f) {
            val (u, v) = fr.toUv(fx, fy)
            c.fillEllipse(m, u, v, px(rx), px(ry), tilt + angle, 1f, soft)
        }

        fun seg(m: FloatArray, ax: Float, ay: Float, bx: Float, by: Float, r: Float) {
            val (u0, v0) = fr.toUv(ax, ay)
            val (u1, v1) = fr.toUv(bx, by)
            c.fillSegment(m, u0, v0, u1, v1, px(r))
        }

        fun finishLight(m: FloatArray, soft: Float, clipOval: Boolean = true): FloatArray {
            val s = if (soft > 0f) c.soften(m, soft) else m
            if (clipOval) for (i in 0 until c.n) if (s[i] > 0f) s[i] *= ovalSoft[i]
            c.cut(s, keepOut)
            return s
        }

        fun foundation(it: MakeupItem) {
            val skin = c.mask()
            c.fillLandmarks(skin, face, FaceMath.OVAL)
            val hole = c.mask()
            for (eye in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) fillDilated(hole, eye, 0.125f * hypot(gx(eye[0]) - gx(eye[8]), gy(eye[0]) - gy(eye[8])))
            for (brow in listOf(FaceMath.BROW_L, FaceMath.BROW_R)) fillBrow(hole, brow, 0f)
            c.fillLandmarks(hole, face, FaceMath.LIPS_OUTER)
            c.cut(skin, hole)
            val s = c.soften(skin, 0.03f * fw)
            // Eye openings and the lips stay clean even where the blur reaches.
            val hard = c.mask()
            c.fillLandmarks(hard, face, FaceMath.EYE_L)
            c.fillLandmarks(hard, face, FaceMath.EYE_R)
            c.fillLandmarks(hard, face, FaceMath.LIPS_OUTER)
            c.cut(s, c.soften(hard, 0.006f * fw))
            c.paint(c.tint, s, if (it.color == 0L) MakeupCatalog.FOUNDATION_COLORS[1] else it.color, 0.35f * amount(it))
        }

        fun lips(it: MakeupItem) {
            val finish = if (it.finish in MakeupCatalog.LIP_FINISHES) it.finish else MakeupCatalog.LIP_FINISHES[0]
            val a = amount(it)
            val col = color(it, MakeupCatalog.LIP_COLORS)
            val inner = c.mask()
            c.fillLandmarks(inner, face, FaceMath.LIPS_INNER)
            val ring = c.mask()
            c.fillLandmarks(ring, face, FaceMath.LIPS_OUTER)
            c.cut(ring, inner)
            val cover = c.soften(ring, 0.006f * fw)
            c.cut(cover, inner)
            when (finish) {
                "ombre" -> {
                    // Colour fades from the inner mouth edge to a quarter of its strength at the outer edge.
                    val near = c.soften(inner, 0.012f * fw)
                    val grad = FloatArray(c.n)
                    for (i in 0 until c.n) if (cover[i] > 0f) grad[i] = cover[i] * (0.25f + 0.75f * (near[i] / 0.4f).coerceIn(0f, 1f))
                    c.paint(c.tint, grad, col, a)
                }
                "gloss" -> {
                    c.paint(c.tint, cover, col, 0.9f * a)
                    val h = c.mask()
                    val mw = hypot(gx(61) - gx(291), gy(61) - gy(291))
                    glossSpot(h, 14, 17, 0.175f * mw)
                    glossSpot(h, 13, 0, 0.09f * mw)
                    val soft = c.soften(h, max(0f, 0.004f * fw))
                    for (i in 0 until c.n) if (soft[i] > 0f) soft[i] *= cover[i]
                    c.paint(c.over, soft, WHITE, 0.4f * a)
                }
                "shimmer" -> {
                    c.paint(c.tint, cover, col, a)
                    c.sparkle(cover, 0.008f * fw, 0.5f * a, 31, WHITE)
                }
                "glitter" -> {
                    c.paint(c.tint, cover, col, a)
                    c.glitter(cover, 0.022f * fw, 0.95f * a, 37)
                }
                "pearl" -> {
                    c.paint(c.tint, cover, col, 0.85f * a)
                    c.pearl(cover, MakeupCanvas.PINK_PEARL, 0.55f * a, 41)
                }
                else -> c.paint(c.tint, cover, col, a)
            }
        }

        // Soft highlight ellipse halfway between two lip landmarks, [rx] px wide, a third of their gap tall.
        private fun glossSpot(m: FloatArray, a: Int, b: Int, rx: Float) {
            val u = (face.x(a) + face.x(b)) / 2f
            val v = (face.y(a) + face.y(b)) / 2f
            val gap = hypot(gx(a) - gx(b), gy(a) - gy(b))
            c.fillEllipse(m, u, v, max(1.5f, rx), max(1.2f, 0.45f * gap), tilt, 1f, 0.8f)
        }

        fun blush(it: MakeupItem) {
            val m = c.mask()
            val col = color(it, MakeupCatalog.BLUSH_COLORS)
            for ((apple, ear) in listOf(50 to 234, 280 to 454)) {
                val (ax, ay) = f(apple)
                val (ex, ey) = f(ear)
                val left = ax < 0f
                when (style(it, MakeupCatalog.BLUSH_STYLES)) {
                    "wide" -> ell(m, (ax + ex) / 2f, (ay + ey) / 2f, 0.2f, 0.09f)
                    // Axis tilted up towards the temple: left cheek +20°, right cheek −20° in the frame.
                    "lifted" -> ell(m, ax + 0.5f * (ex - ax), ay + 0.5f * (ey - ay) - 0.06f, 0.16f, 0.09f, (if (left) 1f else -1f) * 20f * PI.toFloat() / 180f)
                    else -> ell(m, ax, ay, 0.14f, 0.11f)
                }
            }
            // Soft light alone barely shows on fair skin; a light tint gives the cheek its colour.
            val s = finishLight(m, 0f)
            c.paint(c.tint, s, col, 0.3f * amount(it))
            c.paint(c.light, s, col, 0.6f * amount(it))
        }

        fun contour(it: MakeupItem) {
            val s = style(it, MakeupCatalog.CONTOUR_STYLES)
            val full = s == "full"
            val m = c.mask()
            if (s == "cheek" || full) {
                for ((ear, corner) in listOf(234 to 61, 454 to 291)) {
                    val (ex, ey) = f(ear)
                    val (cx, cy) = f(corner)
                    seg(m, ex + 0.12f * (cx - ex), ey + 0.12f * (cy - ey), ex + 0.68f * (cx - ex), ey + 0.68f * (cy - ey), 0.06f)
                }
            }
            if (s == "nose" || full) {
                val (tx, ty) = f(168)
                val (bx, by) = f(1)
                for (side in listOf(-1f, 1f)) seg(m, tx + side * 0.12f, ty, bx + side * 0.12f, by - 0.05f, 0.035f)
            }
            if (s == "jaw" || full) {
                // Lower oval from the right ear round the chin to the left ear, pulled 0.1 frame units into the face.
                val lower = FaceMath.OVAL.copyOfRange(8, 29)
                var px0 = 0f
                var py0 = 0f
                var have = false
                for (idx in lower) {
                    val (x, y) = f(idx)
                    val cx = x * 0.93f
                    val cy = y - 0.1f
                    if (have) seg(m, px0, py0, cx, cy, 0.05f)
                    px0 = cx; py0 = cy; have = true
                }
            }
            c.paint(c.light, finishLight(m, 0.012f * fw), color(it, MakeupCatalog.CONTOUR_COLORS), 0.7f * amount(it))
        }

        fun highlight(it: MakeupItem) {
            val s = style(it, MakeupCatalog.HIGHLIGHT_STYLES)
            val full = s == "full"
            val m = c.mask()
            if (s == "cheek" || full) {
                for ((apple, eye) in listOf(50 to 33, 280 to 263)) {
                    val (ax, ay) = f(apple)
                    val (ex, ey) = f(eye)
                    val left = ax < 0f
                    ell(m, ax + 0.4f * (ex - ax), ay + 0.4f * (ey - ay), 0.13f, 0.07f, (if (left) 1f else -1f) * 25f * PI.toFloat() / 180f)
                }
            }
            if (s == "nose" || full) {
                val (tx, ty) = f(168)
                val (bx, by) = f(1)
                seg(m, tx, ty + 0.1f, tx + 0.85f * (bx - tx), ty + 0.85f * (by - ty), 0.03f)
            }
            if (s == "chin" || full) {
                val (x, y) = f(152)
                ell(m, x, y - 0.22f, 0.17f, 0.1f)
            }
            val lit = finishLight(m, 0.01f * fw)
            val a = amount(it)
            // The soft highlight peaks well below 1; glitter and pearl read at full strength at its centre.
            val peak = lit.maxOrNull()?.takeIf { it > 0f } ?: 1f
            val strong = FloatArray(lit.size) { i -> (lit[i] / peak).coerceAtMost(1f) }
            when (if (it.finish in MakeupCatalog.HIGHLIGHT_FINISHES) it.finish else MakeupCatalog.HIGHLIGHT_FINISHES[0]) {
                "shimmer" -> {
                    c.paint(c.light, lit, color(it, MakeupCatalog.HIGHLIGHT_COLORS), 0.8f * a)
                    c.sparkle(lit, 0.008f * fw, 0.6f * a, 43, WHITE)
                }
                "glitter" -> {
                    c.paint(c.light, lit, color(it, MakeupCatalog.HIGHLIGHT_COLORS), 0.6f * a)
                    c.glitter(strong, 0.024f * fw, 0.9f * a, 47)
                }
                "pearl" -> c.pearl(strong, if (it.color == 0L) MakeupCanvas.PINK_PEARL else it.color, 0.9f * a, 53)
                else -> c.paint(c.light, lit, color(it, MakeupCatalog.HIGHLIGHT_COLORS), 0.8f * a)
            }
        }

        fun brows(it: MakeupItem) {
            val s = style(it, MakeupCatalog.BROW_STYLES)
            val m = c.mask()
            for (brow in listOf(FaceMath.BROW_L, FaceMath.BROW_R)) {
                fillBrow(m, brow, 0.01f * fw)
                if (s != "natural") template(m, brow, s)
            }
            val soft = c.soften(m, 0.008f * fw)
            c.cut(soft, keepOut)
            // Tint alone turns half-covered skin a flat grey; soft light with the same colour darkens it warmly, like pencil.
            val col = color(it, MakeupCatalog.BROW_COLORS)
            c.paint(c.tint, soft, col, 0.7f * amount(it))
            c.paint(c.light, soft, col, amount(it))
        }

        // Brow polygon: first half and reversed second half of the list make a ring (both edges run outer to inner).
        private fun fillBrow(m: FloatArray, brow: IntArray, pad: Float) {
            val half = brow.size / 2
            val ring = IntArray(brow.size) { if (it < half) brow[it] else brow[brow.size - 1 - (it - half)] }
            fillDilated(m, ring, pad)
        }

        private fun template(m: FloatArray, brow: IntArray, style: String) {
            val half = brow.size / 2
            val (ox0, oy0) = f(brow[0]); val (ox1, oy1) = f(brow[half])
            val (ix0, iy0) = f(brow[half - 1]); val (ix1, iy1) = f(brow[brow.size - 1])
            val ox = (ox0 + ox1) / 2f; val oy = (oy0 + oy1) / 2f
            val ix = (ix0 + ix1) / 2f; val iy = (iy0 + iy1) / 2f
            val steps = 14
            val xs = FloatArray(steps * 2)
            val ys = FloatArray(steps * 2)
            for (k in 0 until steps) {
                val sInner = k / (steps - 1f)
                val cx = ix + (ox - ix) * sInner
                val cy = iy + (oy - iy) * sInner
                val (raise, thick) = when (style) {
                    "arched" -> {
                        val pk = 2f / 3f
                        val bump = if (sInner < pk) sin(PI.toFloat() / 2f * sInner / pk) else cos(PI.toFloat() / 2f * (sInner - pk) / (1f - pk))
                        0.06f * bump to 0.085f * (1f - 0.5f * MakeupCanvas.smooth((sInner - 0.8f) / 0.2f))
                    }
                    "soft" -> 0.025f * sin(PI.toFloat() * sInner) to (0.12f - 0.05f * sInner)
                    else -> 0f to 0.09f * (1f - 0.5f * MakeupCanvas.smooth((sInner - 0.8f) / 0.2f))
                }
                xs[k] = cx
                ys[k] = cy - raise - thick / 2f
                xs[steps * 2 - 1 - k] = cx
                ys[steps * 2 - 1 - k] = cy - raise + thick / 2f
            }
            c.fillFramePolygon(m, fr, xs, ys)
        }

        /** Fills the ring with every vertex pushed [pad] grid pixels away from the centroid. */
        private fun fillDilated(m: FloatArray, idx: IntArray, pad: Float) {
            val xs = FloatArray(idx.size) { gx(idx[it]) }
            val ys = FloatArray(idx.size) { gy(idx[it]) }
            val cx = xs.average().toFloat()
            val cy = ys.average().toFloat()
            for (i in xs.indices) {
                val vx = xs[i] - cx
                val vy = ys[i] - cy
                val len = hypot(vx, vy)
                if (len > 1e-3f && pad > 0f) { xs[i] += vx / len * pad; ys[i] += vy / len * pad }
                xs[i] /= c.width
                ys[i] /= c.height
            }
            FaceMath.fillPolygon(m, c.width, c.height, xs, ys, 1f)
        }
    }
}
