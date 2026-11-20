package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.CloneStroke
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Automatic blemish and mole removal (03 §3.3): finds small dark / red spots on the facial skin with a difference of
 * Gaussians and turns each into a single-point "heal" stroke whose source is nearby clean skin.
 * Everything is measured on a grid that covers the face box with the face about [GRID_FACE_W] px wide, so thresholds are
 * fractions of the face width and the cost does not depend on the photo size.
 */
object BlemishMath {
    private const val GRID_FACE_W = 400f
    private const val MAX_SPOTS = 40

    // Detector scales (fractions of the face width) and thresholds.
    private const val SIGMA_FINE = 0.004f
    private const val SIGMA_COARSE = 0.016f
    /** Luma levels a dark spot must sit below its surroundings (DoG), acne / mole. */
    private const val DARK_ACNE = 7f
    private const val DARK_MOLE = 16f
    /** Redness (r - (g + b) / 2) levels a red spot must stand above its surroundings; acne only. */
    private const val RED_ACNE = 14f

    private const val RADIUS_ACNE_MIN = 0.003f
    private const val RADIUS_ACNE_MAX = 0.02f
    private const val RADIUS_MOLE_MIN = 0.006f
    private const val RADIUS_MOLE_MAX = 0.03f

    /** Skin is the face oval shrunk by this, so the jaw-line shadow and hairline are out. */
    private const val OVAL_ERODE = 0.04f
    /** Eyes, brows, lips and nostrils are widened by this before they are cut out. */
    private const val HOLE_GROW = 0.015f
    private const val NOSTRIL_R = 0.06f

    private val NOSE = intArrayOf(129, 358, 1)

    private class Spot(val x: Float, val y: Float, val r: Float, val score: Float)

    /**
     * [argb] = the photo (w × h, the preview), [faces] = detected faces (source uv). [kind] = "acne" (small, red or dark)
     * | "mole" (darker, rounder, a little larger). Returns heal strokes in SOURCE uv; existing strokes are not repeated by the
     * caller's list (pass them in [existing] so spots already healed are skipped).
     */
    fun detect(argb: IntArray, w: Int, h: Int, faces: List<Face>, kind: String, existing: List<CloneStroke> = emptyList()): List<CloneStroke> {
        if (w <= 0 || h <= 0 || argb.size < w * h) return emptyList()
        val mole = kind == "mole"
        val healed = ArrayList<FloatArray>() // (x px, y px, radius px) of earlier heal strokes
        val short = min(w, h).toFloat()
        for (s in existing) {
            if (s.mode != "heal") continue
            var i = 0
            while (i + 1 < s.points.size) { healed += floatArrayOf(s.points[i] * w, s.points[i + 1] * h, s.width * short * 0.5f / 1.6f); i += 2 }
        }
        val out = ArrayList<CloneStroke>()
        for (face in faces) {
            if (face.tooSmall) continue
            val spots = detectFace(argb, w, h, face, mole) ?: continue
            for ((spot, src) in spots) {
                // A spot whose centre sits within one radius of an earlier heal point is already handled.
                if (healed.any { hypot(it[0] - spot.x, it[1] - spot.y) < max(spot.r, it[2]) }) continue
                out += CloneStroke(
                    mode = "heal", width = 2f * spot.r * 1.6f / short, hardness = 0.35f,
                    dx = (src.first - spot.x) / w, dy = (src.second - spot.y) / h,
                    points = listOf(spot.x / w, spot.y / h),
                )
            }
        }
        return out
    }

    /** Spots of one face with a heal source each (source pixel coordinates); null when the face box is unusable. */
    private fun detectFace(argb: IntArray, w: Int, h: Int, face: Face, mole: Boolean): List<Pair<Spot, Pair<Float, Float>>>? {
        fun px(i: Int) = face.x(i) * w
        fun py(i: Int) = face.y(i) * h
        val faceW = hypot(px(234) - px(454), py(234) - py(454))
        if (!(faceW > 8f)) return null
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (i in FaceMath.OVAL) { l = min(l, px(i)); r = max(r, px(i)); t = min(t, py(i)); b = max(b, py(i)) }
        val margin = 0.06f * faceW
        val bx0 = max(0, floor(l - margin).toInt())
        val by0 = max(0, floor(t - margin).toInt())
        val bx1 = min(w, ceil(r + margin).toInt())
        val by1 = min(h, ceil(b + margin).toInt())
        if (bx1 - bx0 < 8 || by1 - by0 < 8) return null
        val scale = GRID_FACE_W / faceW
        val gw = ceil((bx1 - bx0) * scale).toInt()
        val gh = ceil((by1 - by0) * scale).toInt()
        if (gw < 8 || gh < 8 || gw.toLong() * gh > 4_000_000L) return null
        val n = gw * gh
        val fw = GRID_FACE_W // face width in grid px

        // Luma and redness on the grid (area average when shrinking, bilinear when enlarging).
        val luma = FloatArray(n)
        val red = FloatArray(n)
        sampleGrid(argb, w, h, bx0, by0, scale, gw, gh, luma, red)

        // Grid uv of a landmark, with an optional push away from (+) / towards (-) the polygon centroid.
        fun poly(idx: IntArray, push: Float, mask: FloatArray) {
            val xs = FloatArray(idx.size) { (px(idx[it]) - bx0) * scale }
            val ys = FloatArray(idx.size) { (py(idx[it]) - by0) * scale }
            val cx = xs.average().toFloat()
            val cy = ys.average().toFloat()
            for (i in xs.indices) {
                val vx = xs[i] - cx; val vy = ys[i] - cy
                val len = hypot(vx, vy)
                if (len > 1e-3f) { xs[i] += vx / len * push; ys[i] += vy / len * push }
                xs[i] /= gw; ys[i] /= gh
            }
            FaceMath.fillPolygon(mask, gw, gh, xs, ys, 1f)
        }

        // Skin: oval shrunk inwards, minus the widened eyes, brows, lips and nostrils.
        val inside = FloatArray(n)
        poly(FaceMath.OVAL, -OVAL_ERODE * fw, inside)
        val holes = FloatArray(n)
        for (eye in listOf(FaceMath.EYE_L, FaceMath.EYE_R)) poly(eye, 0f, holes)
        for (brow in listOf(FaceMath.BROW_L, FaceMath.BROW_R)) {
            val half = brow.size / 2
            poly(IntArray(brow.size) { if (it < half) brow[it] else brow[brow.size - 1 - (it - half)] }, 0f, holes)
        }
        poly(FaceMath.LIPS_OUTER, 0f, holes)
        for (c in NOSE) {
            val cx = (px(c) - bx0) * scale
            val cy = (py(c) - by0) * scale
            val rad = NOSTRIL_R * fw
            val xs = FloatArray(12) { (cx + rad * cos(it * 2 * PI / 12).toFloat()) / gw }
            val ys = FloatArray(12) { (cy + rad * sin(it * 2 * PI / 12).toFloat()) / gh }
            FaceMath.fillPolygon(holes, gw, gh, xs, ys, 1f)
        }
        val grow = max(1, (HOLE_GROW * fw).roundToInt())
        val grown = SegmenterMath.boxMean(holes, gw, gh, grow)
        val skin = FloatArray(n) { if (inside[it] > 0f && grown[it] <= 1e-6f) 1f else 0f }

        // Normalised difference of Gaussians: holes do not leak into the measure.
        val r1 = gaussRadius(SIGMA_FINE * fw)
        val r2 = gaussRadius(SIGMA_COARSE * fw)
        val den1 = gauss(skin, gw, gh, r1)
        val den2 = gauss(skin, gw, gh, r2)
        fun dog(v: FloatArray): FloatArray {
            val m = FloatArray(n) { v[it] * skin[it] }
            val a = gauss(m, gw, gh, r1)
            val c = gauss(m, gw, gh, r2)
            return FloatArray(n) { if (den1[it] > 0.3f && den2[it] > 0.5f) a[it] / den1[it] - c[it] / den2[it] else 0f }
        }
        val darkDog = dog(luma)
        val darkT = if (mole) DARK_MOLE else DARK_ACNE
        val score = FloatArray(n)
        for (k in 0 until n) if (skin[k] > 0f) score[k] = max(0f, -darkDog[k] / darkT)
        if (!mole) {
            val redDog = dog(red)
            for (k in 0 until n) if (skin[k] > 0f) score[k] = max(score[k], redDog[k] / RED_ACNE)
        }

        val minR = (if (mole) RADIUS_MOLE_MIN else RADIUS_ACNE_MIN) * fw
        val maxR = (if (mole) RADIUS_MOLE_MAX else RADIUS_ACNE_MAX) * fw
        val maxAspect = if (mole) 1.6f else 2.5f
        val minFill = if (mole) 0.6f else 0.45f
        val lim = ceil(maxR * 2.5f).toInt()

        // Local maxima of the score, strongest first; the area above half the peak gives the radius.
        val cands = ArrayList<Spot>()
        val queue = IntArray(n)
        val seen = IntArray(n)
        var stamp = 0
        for (y in 2 until gh - 2) for (x in 2 until gw - 2) {
            val k = y * gw + x
            val s = score[k]
            if (s < 1f) continue
            var isMax = true
            loop@ for (dy in -2..2) for (dx in -2..2) if (score[k + dy * gw + dx] > s) { isMax = false; break@loop }
            if (!isMax) continue
            stamp++
            var head = 0; var tail = 0
            queue[tail++] = k; seen[k] = stamp
            var minX = x; var maxX = x; var minY = y; var maxY = y
            var tooBig = false
            val half = s * 0.5f
            while (head < tail) {
                val q = queue[head++]
                val qx = q % gw; val qy = q / gw
                if (qx < minX) minX = qx; if (qx > maxX) maxX = qx; if (qy < minY) minY = qy; if (qy > maxY) maxY = qy
                if (abs(qx - x) > lim || abs(qy - y) > lim) { tooBig = true; break }
                for (d in 0 until 4) {
                    val nx = qx + (if (d == 0) 1 else if (d == 1) -1 else 0)
                    val ny = qy + (if (d == 2) 1 else if (d == 3) -1 else 0)
                    if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue
                    val nk = ny * gw + nx
                    if (seen[nk] != stamp && score[nk] >= half) { seen[nk] = stamp; queue[tail++] = nk }
                }
            }
            if (tooBig) continue
            val area = tail
            val rad = sqrt(area / PI.toFloat())
            if (rad < minR || rad > maxR) continue
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            if (max(bw, bh).toFloat() / min(bw, bh) > maxAspect) continue
            if (area.toFloat() / (bw * bh) < minFill) continue
            // Centre of the region rather than the peak pixel.
            var sx = 0f; var sy = 0f
            for (i in 0 until tail) { sx += queue[i] % gw; sy += queue[i] / gw }
            cands += Spot(sx / tail + 0.5f, sy / tail + 0.5f, rad, s)
        }
        cands.sortByDescending { it.score }
        val spots = ArrayList<Spot>()
        for (c in cands) {
            if (spots.size >= MAX_SPOTS) break
            if (spots.any { hypot(it.x - c.x, it.y - c.y) < 2f * max(it.r, c.r) }) continue
            spots += c
        }

        // Heal source per spot, then back to source pixels.
        val res = ArrayList<Pair<Spot, Pair<Float, Float>>>()
        for (s in spots) {
            val src = pickSource(s, spots, skin, luma, gw, gh) ?: continue
            res += Spot(bx0 + s.x / scale, by0 + s.y / scale, s.r / scale, s.score) to
                (bx0 + src.first / scale to by0 + src.second / scale)
        }
        return res
    }

    private fun abs(v: Int) = if (v < 0) -v else v

    /** Of 12 directions at 2.2 / 2.6 / 3 radii, the disc fully on skin, clear of other spots, whose mean luma is closest to the ring around the spot. */
    private fun pickSource(s: Spot, spots: List<Spot>, skin: FloatArray, luma: FloatArray, gw: Int, gh: Int): Pair<Float, Float>? {
        // The source disc is the core of the stroke (the part that is fully replaced).
        val disc = max(1.5f, 1.1f * s.r)
        val ring = meanLuma(s.x, s.y, 2f * s.r, 1.3f * s.r, luma, skin, gw, gh)
        var best: Pair<Float, Float>? = null
        var bestD = Float.MAX_VALUE
        for (dist in floatArrayOf(2.2f, 2.6f, 3f)) for (a in 0 until 12) {
            val ang = a * 2.0 * PI / 12
            val cx = s.x + dist * s.r * cos(ang).toFloat()
            val cy = s.y + dist * s.r * sin(ang).toFloat()
            if (!onSkin(cx, cy, disc, skin, gw, gh)) continue
            if (spots.any { it !== s && hypot(it.x - cx, it.y - cy) < disc + 1.5f * it.r }) continue
            val d = kotlin.math.abs(meanLuma(cx, cy, disc, 0f, luma, skin, gw, gh) - ring)
            if (d < bestD) { bestD = d; best = cx to cy }
        }
        return best
    }

    private fun onSkin(cx: Float, cy: Float, rad: Float, skin: FloatArray, gw: Int, gh: Int): Boolean {
        val x0 = floor(cx - rad).toInt(); val x1 = ceil(cx + rad).toInt()
        val y0 = floor(cy - rad).toInt(); val y1 = ceil(cy + rad).toInt()
        if (x0 < 0 || y0 < 0 || x1 >= gw || y1 >= gh) return false
        for (y in y0..y1) for (x in x0..x1) if (hypot(x + 0.5f - cx, y + 0.5f - cy) <= rad && skin[y * gw + x] <= 0f) return false
        return true
    }

    /** Mean luma of the skin pixels in the annulus [inner, outer] around the centre (inner 0 = a full disc). */
    private fun meanLuma(cx: Float, cy: Float, outer: Float, inner: Float, luma: FloatArray, skin: FloatArray, gw: Int, gh: Int): Float {
        var sum = 0f; var cnt = 0
        for (y in max(0, floor(cy - outer).toInt())..min(gh - 1, ceil(cy + outer).toInt())) {
            for (x in max(0, floor(cx - outer).toInt())..min(gw - 1, ceil(cx + outer).toInt())) {
                val d = hypot(x + 0.5f - cx, y + 0.5f - cy)
                if (d > outer || d < inner || skin[y * gw + x] <= 0f) continue
                sum += luma[y * gw + x]; cnt++
            }
        }
        return if (cnt == 0) 0f else sum / cnt
    }

    /** Box radius whose three passes give about the Gaussian [sigma]: r (r + 1) = sigma². */
    private fun gaussRadius(sigma: Float) = ((-1f + sqrt(1f + 4f * sigma * sigma)) / 2f).roundToInt().coerceAtLeast(1)

    private fun gauss(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        var v = src
        repeat(3) { v = SegmenterMath.boxMean(v, w, h, r) }
        return v
    }

    private fun sampleGrid(argb: IntArray, w: Int, h: Int, bx0: Int, by0: Int, scale: Float, gw: Int, gh: Int, luma: FloatArray, red: FloatArray) {
        val foot = 1f / scale
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val cx = bx0 + (gx + 0.5f) / scale
            val cy = by0 + (gy + 0.5f) / scale
            var r = 0f; var g = 0f; var b = 0f
            if (foot <= 1f) {
                // Bilinear between the four nearest pixel centres.
                val fx = (cx - 0.5f).coerceIn(0f, w - 1f); val fy = (cy - 0.5f).coerceIn(0f, h - 1f)
                val x0 = fx.toInt(); val y0 = fy.toInt()
                val x1 = min(w - 1, x0 + 1); val y1 = min(h - 1, y0 + 1)
                val tx = fx - x0; val ty = fy - y0
                for ((px, wt) in listOf(
                    (y0 * w + x0) to (1 - tx) * (1 - ty), (y0 * w + x1) to tx * (1 - ty),
                    (y1 * w + x0) to (1 - tx) * ty, (y1 * w + x1) to tx * ty,
                )) {
                    val p = argb[px]
                    r += ((p shr 16) and 255) * wt; g += ((p shr 8) and 255) * wt; b += (p and 255) * wt
                }
            } else {
                val xa = max(0, floor(cx - foot / 2).toInt()); val xb = min(w - 1, max(xa, ceil(cx + foot / 2).toInt() - 1))
                val ya = max(0, floor(cy - foot / 2).toInt()); val yb = min(h - 1, max(ya, ceil(cy + foot / 2).toInt() - 1))
                var cnt = 0
                for (y in ya..yb) for (x in xa..xb) {
                    val p = argb[y * w + x]
                    r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255; cnt++
                }
                r /= cnt; g /= cnt; b /= cnt
            }
            val k = gy * gw + gx
            luma[k] = 0.299f * r + 0.587f * g + 0.114f * b
            red[k] = r - (g + b) / 2f
        }
    }
}
