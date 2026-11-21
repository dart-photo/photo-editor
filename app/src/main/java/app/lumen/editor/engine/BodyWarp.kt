package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.BodyState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Automatic body reshape as a displacement field in SOURCE uv, same layout as [WarpField] (SIZE × SIZE × 2 backward
 * offsets: the pixel at grid uv samples the source at uv + offset), added to the liquify field by the renderer.
 *
 * Every term works in isotropic space (x × aspect, units of image height) and is a smooth push built from the
 * (1 − t²)² falloff; at slider 1 each term changes the local scale by at most ~25 %, so the backward map stays monotonic.
 */
object BodyWarp {
    const val SIZE = WarpField.SIZE

    /** Landmarks below this visibility are treated as unseen: terms that need them are skipped. */
    private const val MIN_VISIBILITY = 0.5f
    private const val MIN_LEN = 1e-4f

    // Largest scale change per slider (offset = distance × K × falloff), kept near or below 25 % so the map never folds.
    private const val K_SLIM = 0.12f
    private const val K_WAIST = 0.15f
    private const val K_LEGS = 0.12f
    private const val K_ARMS = 0.15f
    private const val K_CHEST = 0.12f
    private const val K_HIPS = 0.10f
    private const val K_HEAD = 0.12f
    private const val SHOULDER_SHIFT = 0.06f // of the shoulder width
    private const val NECK_LIFT = 0.12f // of the shoulder-to-nose distance
    // Straight legs: knee shift capped at this × its shortest support, so each falloff changes the scale by under ~20 %.
    private const val K_STRAIGHT = 0.12f
    private const val STRAIGHT_REACH = 1.2f // of the hip width

    // Background protection: grow the person by 3 % of the short side, then soften by two box passes (about 2 %).
    private const val PROTECT_DILATE = 0.03f
    private const val PROTECT_SOFT = 0.01f

    /** True when any shape slider (not the stretch ones) is non-zero. */
    fun isActive(s: BodyState): Boolean =
        listOf(s.slim, s.waist, s.legs, s.arms, s.chest, s.hips, s.shoulders, s.neck, s.head, s.legsStraight).any { !it.isNaN() && it != 0f }

    /** Null when nothing is reshaped. [mask] = person mask (may be null: no background protection then); [srcAspect] = width / height. */
    fun build(pose: Pose, mask: Mask?, s: BodyState, srcAspect: Float): FloatArray? {
        if (!isActive(s)) return null
        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
        val g = Grid(FloatArray(SIZE * SIZE * 2), aspect)
        fun px(i: Int) = pose.x(i) * aspect
        fun py(i: Int) = pose.y(i)
        fun seen(vararg ids: Int) = ids.all { pose.visibility(it) >= MIN_VISIBILITY }
        fun v(x: Float) = if (x.isNaN()) 0f else x.coerceIn(-1f, 1f)

        // Torso frame: axis a runs from mid-shoulder S down to mid-hip, p is across it. The shoulders must be seen; hips
        // below the frame (half-length portraits) use the model's estimate when it is plausible, else 1.7 W below S.
        if (!seen(Pose.LEFT_SHOULDER, Pose.RIGHT_SHOULDER)) return null
        val sx = (px(Pose.LEFT_SHOULDER) + px(Pose.RIGHT_SHOULDER)) / 2f
        val sy = (py(Pose.LEFT_SHOULDER) + py(Pose.RIGHT_SHOULDER)) / 2f
        val w = hypot(px(Pose.LEFT_SHOULDER) - px(Pose.RIGHT_SHOULDER), py(Pose.LEFT_SHOULDER) - py(Pose.RIGHT_SHOULDER))
        if (!(w > MIN_LEN)) return null
        var hx = (px(Pose.LEFT_HIP) + px(Pose.RIGHT_HIP)) / 2f
        var hy = (py(Pose.LEFT_HIP) + py(Pose.RIGHT_HIP)) / 2f
        val guessed = hypot(hx - sx, hy - sy)
        if (!seen(Pose.LEFT_HIP, Pose.RIGHT_HIP) && !(guessed.isFinite() && guessed in 0.8f * w..4f * w)) {
            // Perpendicular to the shoulder line, on the side away from the nose.
            var nx = -(py(Pose.LEFT_SHOULDER) - py(Pose.RIGHT_SHOULDER)) / w
            var ny = (px(Pose.LEFT_SHOULDER) - px(Pose.RIGHT_SHOULDER)) / w
            if (nx * (px(Pose.NOSE) - sx) + ny * (py(Pose.NOSE) - sy) > 0f) { nx = -nx; ny = -ny }
            hx = sx + nx * 1.7f * w
            hy = sy + ny * 1.7f * w
        }
        val len = hypot(hx - sx, hy - sy)
        if (!(len > MIN_LEN)) return null
        val ax = (hx - sx) / len
        val ay = (hy - sy) / len
        val frame = Frame(sx, sy, ax, ay, -ay, ax)

        val slim = v(s.slim)
        if (slim != 0f) {
            // Plateau between shoulders and hips, tapering over 0.25 L beyond each end.
            g.across(frame, -0.25f * len, 1.25f * len, 1.2f * w, K_SLIM * slim) { t ->
                if (t < 0f) bump(-t / (0.25f * len)) else if (t > len) bump((t - len) / (0.25f * len)) else 1f
            }
        }
        val waist = v(s.waist)
        if (waist != 0f) {
            g.across(frame, 0.3f * len, 0.9f * len, 1.2f * w, K_WAIST * waist) { t -> bump((t - 0.6f * len) / (0.3f * len)) }
        }
        val hips = v(s.hips)
        if (hips != 0f) {
            // Wider hips = the source is sampled nearer the axis, hence the negative gain.
            g.across(frame, len - 0.6f * w, len + 0.6f * w, 1.0f * w, -K_HIPS * hips) { t -> bump((t - len) / (0.6f * w)) }
        }
        val chest = v(s.chest)
        if (chest != 0f) {
            for (side in floatArrayOf(-1f, 1f)) {
                val cx = sx + ax * 0.25f * len + frame.px * 0.22f * w * side
                val cy = sy + ay * 0.25f * len + frame.py * 0.22f * w * side
                g.radial(cx, cy, 0.3f * w, -K_CHEST * chest)
            }
        }
        val shoulders = v(s.shoulders)
        if (shoulders != 0f) {
            // Shoulder line from the person's right to left; wider = content moves outward = the source is read from inside.
            val ux = (px(Pose.LEFT_SHOULDER) - px(Pose.RIGHT_SHOULDER)) / w
            val uy = (py(Pose.LEFT_SHOULDER) - py(Pose.RIGHT_SHOULDER)) / w
            val d = SHOULDER_SHIFT * w * shoulders
            g.push(px(Pose.LEFT_SHOULDER), py(Pose.LEFT_SHOULDER), 0.35f * w, -ux * d, -uy * d)
            g.push(px(Pose.RIGHT_SHOULDER), py(Pose.RIGHT_SHOULDER), 0.35f * w, ux * d, uy * d)
        }
        val neck = v(s.neck)
        val head = v(s.head)
        if ((neck != 0f || head != 0f) && seen(Pose.NOSE)) {
            val dn = hypot(px(Pose.NOSE) - sx, py(Pose.NOSE) - sy)
            if (dn > MIN_LEN) {
                if (neck != 0f) {
                    val (hcx, hcy) = headCentre(pose, aspect, withMouth = true)
                    // The head moves up, so it samples from below: along +a. The support stops short of the shoulders.
                    val d = NECK_LIFT * dn * neck
                    g.push(hcx, hcy, 0.75f * dn, ax * d, ay * d)
                }
                if (head != 0f) {
                    val ears = if (seen(Pose.LEFT_EAR, Pose.RIGHT_EAR)) {
                        hypot(px(Pose.LEFT_EAR) - px(Pose.RIGHT_EAR), py(Pose.LEFT_EAR) - py(Pose.RIGHT_EAR))
                    } else 0f
                    val (hcx, hcy) = headCentre(pose, aspect, withMouth = false)
                    // Floor on the radius so a profile view (ears on top of each other) still covers the head.
                    g.radial(hcx, hcy, max(1.5f * ears + 0.02f, 0.45f * dn), K_HEAD * head)
                }
            }
        }
        val legs = v(s.legs)
        val hipDist = hypot(px(Pose.LEFT_HIP) - px(Pose.RIGHT_HIP), py(Pose.LEFT_HIP) - py(Pose.RIGHT_HIP))
        if (legs != 0f && hipDist > MIN_LEN) {
            for ((hip, knee, ankle) in listOf(
                Triple(Pose.LEFT_HIP, Pose.LEFT_KNEE, Pose.LEFT_ANKLE),
                Triple(Pose.RIGHT_HIP, Pose.RIGHT_KNEE, Pose.RIGHT_ANKLE),
            )) {
                if (seen(hip, knee, ankle)) {
                    g.limb(floatArrayOf(px(hip), py(hip), px(knee), py(knee), px(ankle), py(ankle)), 0.45f * hipDist, K_LEGS * legs)
                }
            }
        }
        val straight = if (s.legsStraight.isNaN()) 0f else s.legsStraight.coerceIn(0f, 1f)
        if (straight > 0f && hipDist > MIN_LEN) {
            for ((hip, knee, ankle) in listOf(
                Triple(Pose.LEFT_HIP, Pose.LEFT_KNEE, Pose.LEFT_ANKLE),
                Triple(Pose.RIGHT_HIP, Pose.RIGHT_KNEE, Pose.RIGHT_ANKLE),
            )) {
                if (seen(hip, knee, ankle)) {
                    g.straighten(floatArrayOf(px(hip), py(hip), px(knee), py(knee), px(ankle), py(ankle)), STRAIGHT_REACH * hipDist, straight)
                }
            }
        }
        val arms = v(s.arms)
        if (arms != 0f) {
            for ((sh, el, wr) in listOf(
                Triple(Pose.LEFT_SHOULDER, Pose.LEFT_ELBOW, Pose.LEFT_WRIST),
                Triple(Pose.RIGHT_SHOULDER, Pose.RIGHT_ELBOW, Pose.RIGHT_WRIST),
            )) {
                if (seen(sh, el, wr)) {
                    g.limb(floatArrayOf(px(sh), py(sh), px(el), py(el), px(wr), py(wr)), 0.25f * w, K_ARMS * arms)
                }
            }
        }
        if (!g.touched) return null
        val f = g.f
        if (s.protect && mask != null) {
            val weight = protectWeight(mask, aspect)
            for (i in weight.indices) {
                f[i * 2] *= weight[i]
                f[i * 2 + 1] *= weight[i]
            }
        }
        // A stacked slider set must not sample from far outside the picture.
        val m = WarpField.MAX_OFFSET
        for (i in f.indices) f[i] = if (f[i].isFinite()) f[i].coerceIn(-m, m) else 0f
        return f
    }

    /**
     * SIZE × SIZE weight 0..1 on the field grid: the person mask (max-pooled so thin limbs survive), grown by about 3 % of
     * the image short side and softened by two box passes (about 2 %), so the warp fades out away from the person.
     */
    fun protectWeight(mask: Mask, srcAspect: Float): FloatArray {
        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else 1f
        val grid = FloatArray(SIZE * SIZE)
        for (gy in 0 until SIZE) {
            val y0 = (gy.toLong() * mask.height / SIZE).toInt()
            val y1 = max(y0 + 1, ((gy + 1).toLong() * mask.height / SIZE).toInt()).coerceAtMost(mask.height)
            for (gx in 0 until SIZE) {
                val x0 = (gx.toLong() * mask.width / SIZE).toInt()
                val x1 = max(x0 + 1, ((gx + 1).toLong() * mask.width / SIZE).toInt()).coerceAtMost(mask.width)
                var best = 0
                for (y in y0 until y1) for (x in x0 until x1) best = max(best, mask.alpha[y * mask.width + x].toInt() and 0xFF)
                grid[gy * SIZE + gx] = best / 255f
            }
        }
        // Short side = the smaller image dimension; one grid cell spans aspect / SIZE (x) and 1 / SIZE (y) image heights.
        val cellX = aspect / SIZE
        val cellY = 1f / SIZE
        val short = min(aspect, 1f)
        val grown = dilate(grid, (PROTECT_DILATE * short / cellX).roundToInt(), (PROTECT_DILATE * short / cellY).roundToInt())
        val soft = max(1, (PROTECT_SOFT * short / max(cellX, cellY)).roundToInt())
        return SegmenterMath.boxMean(SegmenterMath.boxMean(grown, SIZE, SIZE, soft), SIZE, SIZE, soft)
    }

    /** Separable max filter (window rx × ry cells). */
    private fun dilate(src: FloatArray, rx: Int, ry: Int): FloatArray {
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            var m = 0f
            for (k in max(0, x - rx)..min(SIZE - 1, x + rx)) m = max(m, src[y * SIZE + k])
            tmp[y * SIZE + x] = m
        }
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            var m = 0f
            for (k in max(0, y - ry)..min(SIZE - 1, y + ry)) m = max(m, tmp[k * SIZE + x])
            out[y * SIZE + x] = m
        }
        return out
    }

    /** Smooth bump: 1 at t = 0, 0 at |t| ≥ 1, flat at both ends. */
    private fun bump(t: Float): Float {
        val q = abs(t)
        if (q >= 1f) return 0f
        val k = 1f - q * q
        return k * k
    }

    /** Mean of the nose and the visible ear (and mouth) points, isotropic. */
    private fun headCentre(pose: Pose, aspect: Float, withMouth: Boolean): Pair<Float, Float> {
        val ids = if (withMouth) {
            intArrayOf(Pose.NOSE, Pose.LEFT_EAR, Pose.RIGHT_EAR, Pose.MOUTH_LEFT, Pose.MOUTH_RIGHT)
        } else intArrayOf(Pose.NOSE, Pose.LEFT_EAR, Pose.RIGHT_EAR)
        var sx = 0f
        var sy = 0f
        var n = 0
        for (i in ids) {
            if (i != Pose.NOSE && pose.visibility(i) < MIN_VISIBILITY) continue
            sx += pose.x(i) * aspect
            sy += pose.y(i)
            n++
        }
        return sx / n to sy / n
    }

    /** Origin plus unit axis (a) and unit cross direction (p), isotropic. */
    private class Frame(val ox: Float, val oy: Float, val ax: Float, val ay: Float, val px: Float, val py: Float)

    /** The field plus the grid maths; every term visits only its own bounding box. */
    private class Grid(val f: FloatArray, val aspect: Float) {
        var touched = false

        private fun cells(minX: Float, minY: Float, maxX: Float, maxY: Float, body: (idx: Int, x: Float, y: Float) -> Unit) {
            val x0 = max(0, floor(minX / aspect * SIZE - 0.5f).toInt())
            val x1 = min(SIZE - 1, ceil(maxX / aspect * SIZE - 0.5f).toInt())
            val y0 = max(0, floor(minY * SIZE - 0.5f).toInt())
            val y1 = min(SIZE - 1, ceil(maxY * SIZE - 0.5f).toInt())
            if (x1 < x0 || y1 < y0) return
            touched = true
            for (gy in y0..y1) {
                val y = (gy + 0.5f) / SIZE
                for (gx in x0..x1) body((gy * SIZE + gx) * 2, (gx + 0.5f) / SIZE * aspect, y)
            }
        }

        private fun add(idx: Int, dx: Float, dy: Float) {
            f[idx] += dx / aspect
            f[idx + 1] += dy
        }

        /**
         * Push along the frame's cross axis, proportional to the distance d from the axis: offset = d × [gain] × falloff(d / [reach])
         * × along(t), for t in (tMin, tMax) along the axis. Positive gain samples from further out = contraction.
         */
        fun across(fr: Frame, tMin: Float, tMax: Float, reach: Float, gain: Float, along: (Float) -> Float) {
            val xs = floatArrayOf(
                fr.ox + fr.ax * tMin + fr.px * reach, fr.ox + fr.ax * tMin - fr.px * reach,
                fr.ox + fr.ax * tMax + fr.px * reach, fr.ox + fr.ax * tMax - fr.px * reach,
            )
            val ys = floatArrayOf(
                fr.oy + fr.ay * tMin + fr.py * reach, fr.oy + fr.ay * tMin - fr.py * reach,
                fr.oy + fr.ay * tMax + fr.py * reach, fr.oy + fr.ay * tMax - fr.py * reach,
            )
            cells(xs.min(), ys.min(), xs.max(), ys.max()) { idx, x, y ->
                val rx = x - fr.ox
                val ry = y - fr.oy
                val t = rx * fr.ax + ry * fr.ay
                if (t > tMin && t < tMax) {
                    val d = rx * fr.px + ry * fr.py
                    val k = d * gain * bump(abs(d) / reach) * along(t)
                    add(idx, fr.px * k, fr.py * k)
                }
            }
        }

        /** Offset = (p − c) × [gain] × falloff: positive samples from further out (shrink), negative from nearer (bulge). */
        fun radial(cx: Float, cy: Float, r: Float, gain: Float) {
            cells(cx - r, cy - r, cx + r, cy + r) { idx, x, y ->
                val dx = x - cx
                val dy = y - cy
                val q = hypot(dx, dy) / r
                if (q < 1f) {
                    val k = gain * bump(q)
                    add(idx, dx * k, dy * k)
                }
            }
        }

        /** Backward shift (dx, dy) in isotropic units, fading out over [r] around (cx, cy). */
        fun push(cx: Float, cy: Float, r: Float, dx: Float, dy: Float) {
            cells(cx - r, cy - r, cx + r, cy + r) { idx, x, y ->
                val q = hypot(x - cx, y - cy) / r
                if (q < 1f) {
                    val k = bump(q)
                    add(idx, dx * k, dy * k)
                }
            }
        }

        /**
         * Chân thẳng: moves the knee (pts = hip, knee, ankle) toward the hip–ankle line by [amount] × the gap capped at
         * [K_STRAIGHT] × min(reach, hip–knee, knee–ankle along the line). Weight = bump along the line (1 at the knee, 0 at hip
         * and ankle) × bump of the distance to the bent leg over [reach]; the backward offset is −shift.
         */
        fun straighten(pts: FloatArray, reach: Float, amount: Float) {
            val hx = pts[0]; val hy = pts[1]; val kx = pts[2]; val ky = pts[3]; val ax = pts[4]; val ay = pts[5]
            val ex = ax - hx
            val ey = ay - hy
            val l2 = ex * ex + ey * ey
            if (!(l2 > MIN_LEN * MIN_LEN)) return
            val tk = (((kx - hx) * ex + (ky - hy) * ey) / l2).coerceIn(0.15f, 0.85f)
            var dx = hx + ex * tk - kx
            var dy = hy + ey * tk - ky
            val len = sqrt(l2)
            val cap = K_STRAIGHT * min(reach, min(tk, 1f - tk) * len)
            val d = hypot(dx, dy)
            if (!(d > MIN_LEN * 0.01f)) return
            // The slider scales the capped shift, so it acts over its whole range even on very bent legs.
            val scale = min(1f, cap / d) * amount
            dx *= scale
            dy *= scale
            cells(min(hx, min(kx, ax)) - reach, min(hy, min(ky, ay)) - reach, max(hx, max(kx, ax)) + reach, max(hy, max(ky, ay)) + reach) { idx, x, y ->
                val u = ((x - hx) * ex + (y - hy) * ey) / l2
                if (u <= 0f || u >= 1f) return@cells
                val along = bump(if (u < tk) (tk - u) / tk else (u - tk) / (1f - tk))
                var best = Float.MAX_VALUE
                for (sg in 0..1) {
                    val sx = pts[sg * 2]
                    val sy = pts[sg * 2 + 1]
                    val qx = pts[sg * 2 + 2] - sx
                    val qy = pts[sg * 2 + 3] - sy
                    val q2 = qx * qx + qy * qy
                    val t = if (q2 > 0f) (((x - sx) * qx + (y - sy) * qy) / q2).coerceIn(0f, 1f) else 0f
                    best = min(best, hypot(x - sx - qx * t, y - sy - qy * t))
                }
                val k = along * bump(best / reach)
                if (k > 0f) add(idx, -dx * k, -dy * k)
            }
        }

        /** Contraction towards a two-segment polyline (x0 y0 x1 y1 x2 y2), by the distance to its nearest point. */
        fun limb(pts: FloatArray, reach: Float, gain: Float) {
            cells(
                min(pts[0], min(pts[2], pts[4])) - reach, min(pts[1], min(pts[3], pts[5])) - reach,
                max(pts[0], max(pts[2], pts[4])) + reach, max(pts[1], max(pts[3], pts[5])) + reach,
            ) { idx, x, y ->
                var bestD = Float.MAX_VALUE
                var bx = 0f
                var by = 0f
                for (sg in 0..1) {
                    val ax = pts[sg * 2]
                    val ay = pts[sg * 2 + 1]
                    val ex = pts[sg * 2 + 2] - ax
                    val ey = pts[sg * 2 + 3] - ay
                    val l2 = ex * ex + ey * ey
                    val t = if (l2 > 0f) (((x - ax) * ex + (y - ay) * ey) / l2).coerceIn(0f, 1f) else 0f
                    val dx = x - (ax + ex * t)
                    val dy = y - (ay + ey * t)
                    val d = hypot(dx, dy)
                    if (d < bestD) { bestD = d; bx = dx; by = dy }
                }
                val q = bestD / reach
                if (q < 1f) {
                    val k = gain * bump(q)
                    add(idx, bx * k, by * k)
                }
            }
        }
    }
}
