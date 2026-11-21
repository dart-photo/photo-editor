package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.CloneStroke
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dust and scratches on old photos (13 A6). Pure maths on a luma grid (long side ≤ 1024) covering the whole photo.
 * Candidates = morphological top-hat (bright: luma − opening, dark: closing − luma) with a window of ~1.2 % of the long side:
 * it responds to features narrower than the window and, unlike a plain DoG, not to edges. A pixel counts when it is over
 * max(6 %, 4 × the local mean response), so texture (foliage, fabric) raises its own bar. Components are then sorted by
 * size and length: small compact ones are specks (healed), long thin BRIGHT ones are scratches (MI-GAN); long dark lines are
 * left alone because hair, wires and twigs look the same. Eyes and brows are excluded (catch-lights).
 */
object DustMath {
    private const val WINDOW = 0.006f
    private const val MIN_THRESH = 0.06f
    private const val LOCAL_K = 4f
    private const val LOCAL_R = 0.03f
    private const val SCRATCH_LEN = 0.025f
    private const val MIN_SCRATCH_LEN = 12f
    private const val SCRATCH_WIDTH = 0.004f
    private const val MAX_SPECKS = 400

    /** One speck in grid pixels (centre, radius). */
    data class Speck(val x: Float, val y: Float, val r: Float)

    /** [scratch] = w × h hole (255 = repaint) or null when no scratch was found. */
    class Result(val specks: List<Speck>, val scratch: ByteArray?)

    /**
     * [luma] 0..1 (w × h), [faces] in uv. [allow] (w × h, ≠ 0 = may be touched) limits the search, e.g. to body skin;
     * [darkOnly] keeps dark specks only (skin blemishes) and no scratches.
     */
    fun detect(luma: FloatArray, w: Int, h: Int, faces: List<Face>, allow: ByteArray? = null, darkOnly: Boolean = false): Result {
        val long = max(w, h)
        val k = max(2, (WINDOW * long).roundToInt())
        val opened = maxFilter(minFilter(luma, w, h, k), w, h, k)
        val closed = minFilter(maxFilter(luma, w, h, k), w, h, k)
        val bright = FloatArray(w * h) { max(0f, luma[it] - opened[it]) }
        val dark = FloatArray(w * h) { max(0f, closed[it] - luma[it]) }
        val specks = ArrayList<Pair<Speck, Float>>()
        var scratch: ByteArray? = null
        val lenMin = max(MIN_SCRATCH_LEN, SCRATCH_LEN * long)
        val widthMax = max(2f, SCRATCH_WIDTH * long)
        for ((resp, isBright) in listOf(dark to false, bright to true)) {
            if (isBright && darkOnly) continue
            val local = SegmenterMath.boxMean(resp, w, h, max(2, (LOCAL_R * long).roundToInt()))
            val mask = ByteArray(w * h) { i ->
                if (resp[i] > max(MIN_THRESH, LOCAL_K * local[i]) && (allow == null || allow[i].toInt() != 0)) 1 else 0
            }
            for (f in faces) FlyawayMath.excludeFeatures(mask, w, h, f)
            for (c in components(mask, w, h)) {
                val len = c.length()
                if (len <= 2 * k + 2 && c.area >= 2) {
                    var peak = 0f
                    for (i in c.pixels) peak = max(peak, resp[i])
                    specks += Speck(c.cx + 0.5f, c.cy + 0.5f, max(1.5f, len / 2f + 1f)) to peak
                } else if (isBright && !darkOnly && len >= lenMin && c.area / len <= widthMax) {
                    val s = scratch ?: ByteArray(w * h).also { scratch = it }
                    for (i in c.pixels) s[i] = 1
                }
            }
        }
        val kept = specks.sortedByDescending { it.second }.take(MAX_SPECKS).map { it.first }
        return Result(kept, scratch?.let { RepairMath.dilate(it, w, h, 1) })
    }

    /**
     * One single-point heal stroke per speck (grid [w] × [h], uv out), source = the first of eight directions at 2.5 radii
     * that stays inside the picture and off every other speck. Specks already under an [existing] heal point are skipped.
     */
    fun healStrokes(specks: List<Speck>, w: Int, h: Int, existing: List<CloneStroke> = emptyList()): List<CloneStroke> {
        val short = min(w, h).toFloat()
        val healed = ArrayList<FloatArray>()
        for (s in existing) {
            if (s.mode != "heal") continue
            var i = 0
            while (i + 1 < s.points.size) { healed += floatArrayOf(s.points[i] * w, s.points[i + 1] * h, s.width * short * 0.5f / 1.6f); i += 2 }
        }
        val out = ArrayList<CloneStroke>()
        for (sp in specks) {
            if (healed.any { hypot(it[0] - sp.x, it[1] - sp.y) < max(sp.r, it[2]) }) continue
            val d = 2.5f * sp.r + 1f
            var src: Pair<Float, Float>? = null
            for (k in 0 until 8) {
                // Right, left, down, up, then the diagonals.
                val a = (if (k < 4) intArrayOf(0, 180, 90, 270)[k] else intArrayOf(45, 135, 225, 315)[k - 4]) * Math.PI / 180.0
                val sx = sp.x + d * cos(a).toFloat()
                val sy = sp.y + d * sin(a).toFloat()
                if (sx < sp.r || sy < sp.r || sx > w - sp.r || sy > h - sp.r) continue
                if (specks.any { o -> o !== sp && hypot(o.x - sx, o.y - sy) < o.r + sp.r }) continue
                src = sx to sy
                break
            }
            val (sx, sy) = src ?: continue
            out += CloneStroke(
                mode = "heal", width = 2f * sp.r * 1.6f / short, hardness = 0.35f,
                dx = (sx - sp.x) / w, dy = (sy - sp.y) / h, points = listOf(sp.x / w, sp.y / h),
            )
        }
        return out
    }

    private class Component(val pixels: IntArray, val w: Int) {
        val area = pixels.size
        val cx: Float
        val cy: Float
        private val l1: Float

        init {
            var sx = 0.0; var sy = 0.0
            for (i in pixels) { sx += i % w; sy += i / w }
            cx = (sx / area).toFloat(); cy = (sy / area).toFloat()
            var xx = 0.0; var yy = 0.0; var xy = 0.0
            for (i in pixels) { val dx = i % w - cx; val dy = i / w - cy; xx += dx * dx; yy += dy * dy; xy += dx * dy }
            xx /= area; yy /= area; xy /= area
            // Largest eigenvalue of the covariance: the variance along the component's main axis.
            l1 = ((xx + yy) / 2 + sqrt(((xx - yy) / 2) * ((xx - yy) / 2) + xy * xy)).toFloat()
        }

        /** Main-axis length in pixels (a segment of length L has variance L² / 12), plus one for the pixel extent. */
        fun length(): Float = sqrt(12f * l1) + 1f
    }

    /** 8-connected components of the non-zero pixels. */
    private fun components(mask: ByteArray, w: Int, h: Int): List<Component> {
        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        val out = ArrayList<Component>()
        val buf = ArrayList<Int>()
        for (s in mask.indices) {
            if (seen[s] || mask[s].toInt() == 0) continue
            var sp = 0
            stack[sp++] = s
            seen[s] = true
            buf.clear()
            while (sp > 0) {
                val i = stack[--sp]
                buf += i
                val x = i % w
                val y = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val j = ny * w + nx
                    if (!seen[j] && mask[j].toInt() != 0) { seen[j] = true; stack[sp++] = j }
                }
            }
            out += Component(buf.toIntArray(), w)
        }
        return out
    }

    private fun minFilter(src: FloatArray, w: Int, h: Int, r: Int) = filter(src, w, h, r, true)
    private fun maxFilter(src: FloatArray, w: Int, h: Int, r: Int) = filter(src, w, h, r, false)

    /** Separable square min / max filter of half-size [r], edges clamped. */
    private fun filter(src: FloatArray, w: Int, h: Int, r: Int, isMin: Boolean): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var m = src[y * w + x]
            for (k in max(0, x - r)..min(w - 1, x + r)) { val v = src[y * w + k]; m = if (isMin) min(m, v) else max(m, v) }
            tmp[y * w + x] = m
        }
        for (y in 0 until h) for (x in 0 until w) {
            var m = tmp[y * w + x]
            for (k in max(0, y - r)..min(h - 1, y + r)) { val v = tmp[k * w + x]; m = if (isMin) min(m, v) else max(m, v) }
            out[y * w + x] = m
        }
        return out
    }
}
