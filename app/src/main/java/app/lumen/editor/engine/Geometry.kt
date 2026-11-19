package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure geometry shared by the GL renderer and the Compose crop overlay. */
object Geometry {

    data class Size(val width: Float, val height: Float) {
        val aspect get() = width / height
    }

    data class Box(val left: Float, val top: Float, val width: Float, val height: Float)

    /** Source size after the crop's quarter turns. */
    fun canvasSize(srcW: Int, srcH: Int, crop: CropState): Size =
        if (crop.quarterTurns % 2 == 0) Size(srcW.toFloat(), srcH.toFloat()) else Size(srcH.toFloat(), srcW.toFloat())

    /** Output pixel size of the cropped image. */
    fun outputSize(srcW: Int, srcH: Int, crop: CropState, maxSide: Int = Int.MAX_VALUE): Pair<Int, Int> {
        val canvas = canvasSize(srcW, srcH, crop)
        var w = crop.width * canvas.width
        // The stretched band makes the output taller; the maxSide cap below must see that height.
        var h = crop.height * canvas.height * stretchFactor(crop)
        val scale = min(1f, maxSide / maxOf(w, h))
        w *= scale
        h *= scale
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }

    /** Strength of the perspective warp at |h| = 1; keeps d >= 0.3 inside the canvas so nothing flips or divides by zero. */
    private const val PERSP_K = 0.35f

    /** Perspective warp of a canvas point (pixels) around the canvas centre; identity when h == v == 0. */
    fun perspective(x: Float, y: Float, canvas: Size, h: Float, v: Float): Pair<Float, Float> {
        val hw = canvas.width * 0.5f
        val hh = canvas.height * 0.5f
        val u = (x - hw) / hw
        val w = (y - hh) / hh
        val d = (1f + PERSP_K * (h * u + v * w)).coerceAtLeast(0.05f)
        return (u / d) * hw + hw to (w / d) * hh + hh
    }

    /** Exact inverse of [perspective]: d = 1 / (1 - k(h u' + v w')). */
    fun perspectiveInverse(x: Float, y: Float, canvas: Size, h: Float, v: Float): Pair<Float, Float> {
        val hw = canvas.width * 0.5f
        val hh = canvas.height * 0.5f
        val u = (x - hw) / hw
        val w = (y - hh) / hh
        val den = (1f - PERSP_K * (h * u + v * w)).coerceAtLeast(0.05f)
        val d = 1f / den
        return (u * d) * hw + hw to (w * d) * hh + hh
    }

    /** Same mapping as the shader's canvasToSrc: output (0..1, top-left) to source uv, which may fall outside 0..1. */
    fun outputToSource(ox: Float, oyStretched: Float, srcW: Int, srcH: Int, crop: CropState): Pair<Float, Float> {
        val canvas = canvasSize(srcW, srcH, crop)
        val oy = unstretchY(oyStretched, crop)
        val px0 = (crop.left + ox * crop.width) * canvas.width
        val py0 = (crop.top + oy * crop.height) * canvas.height
        // Perspective sits between the crop and the straighten rotation, like the shader's canvasToSrc.
        val (px, py) = perspective(px0, py0, canvas, crop.perspectiveH, crop.perspectiveV)
        val cx = canvas.width * 0.5f
        val cy = canvas.height * 0.5f
        val a = -Math.toRadians(crop.straighten.toDouble())
        val s = sin(a).toFloat()
        val k = cos(a).toFloat()
        val dx = px - cx
        val dy = py - cy
        var qx = k * dx - s * dy + cx
        var qy = s * dx + k * dy + cy
        if (crop.flipH) qx = canvas.width - qx
        if (crop.flipV) qy = canvas.height - qy
        val w = srcW.toFloat()
        val h = srcH.toFloat()
        val (su, sv) = when (((crop.quarterTurns % 4) + 4) % 4) {
            0 -> qx / w to qy / h
            1 -> qy / w to (h - qx) / h
            2 -> (w - qx) / w to (h - qy) / h
            else -> (w - qy) / w to qx / h
        }
        // Lens correction is last, like lensSrc at the end of the shader's canvasToSrc.
        return lensMap(su, sv, crop.lensK1, crop.lensK2, w / h)
    }

    /** Inverse of [outputToSource]. */
    fun sourceToOutput(sx0: Float, sy0: Float, srcW: Int, srcH: Int, crop: CropState): Pair<Float, Float> {
        val canvas = canvasSize(srcW, srcH, crop)
        val w = srcW.toFloat()
        val h = srcH.toFloat()
        val (sx, sy) = lensUnmap(sx0, sy0, crop.lensK1, crop.lensK2, w / h)
        val spx = sx * w
        val spy = sy * h
        var qx: Float
        var qy: Float
        when (((crop.quarterTurns % 4) + 4) % 4) {
            0 -> { qx = spx; qy = spy }
            1 -> { qx = h - spy; qy = spx }
            2 -> { qx = w - spx; qy = h - spy }
            else -> { qx = spy; qy = w - spx }
        }
        if (crop.flipH) qx = canvas.width - qx
        if (crop.flipV) qy = canvas.height - qy
        val cx = canvas.width * 0.5f
        val cy = canvas.height * 0.5f
        val a = Math.toRadians(crop.straighten.toDouble())
        val s = sin(a).toFloat()
        val k = cos(a).toFloat()
        val dx = qx - cx
        val dy = qy - cy
        val rx = k * dx - s * dy + cx
        val ry = s * dx + k * dy + cy
        val (px, py) = perspectiveInverse(rx, ry, canvas, crop.perspectiveH, crop.perspectiveV)
        return ((px / canvas.width) - crop.left) / crop.width to stretchY(((py / canvas.height) - crop.top) / crop.height, crop)
    }

    // ---- Lens correction (formulas mirrored by lensSrc in Shaders.kt) ----

    private fun lensK(k: Float): Float = if (k.isNaN()) 0f else k.coerceIn(-1f, 1f)

    private fun lensF(r: Float, k1: Float, k2: Float): Float {
        val r2 = r * r
        return 1f + 0.3f * k1 * r2 + 0.15f * k2 * r2 * r2
    }

    /**
     * Source uv -> lens-corrected source uv to sample. d = (uv - 0.5) scaled by the source aspect so circles stay round,
     * r = |d| / |corner d| (1 at the corners, clamped to 1 beyond them); f(r) = 1 + 0.3*k1*r^2 + 0.15*k2*r^4;
     * s = max(f(1), 1) so the corners never sample outside; result = 0.5 + (uv - 0.5) * f(r) / s. Identity when k1 = k2 = 0.
     */
    fun lensMap(u: Float, v: Float, k1: Float, k2: Float, srcAspect: Float): Pair<Float, Float> {
        val a = lensK(k1)
        val b = lensK(k2)
        if (a == 0f && b == 0f) return u to v
        val dx = (u - 0.5f) * srcAspect
        val dy = v - 0.5f
        val corner = 0.5f * sqrt(srcAspect * srcAspect + 1f)
        val r = min(sqrt(dx * dx + dy * dy) / corner, 1f)
        val s = maxOf(lensF(1f, a, b), 1f)
        val k = lensF(r, a, b) / s
        return 0.5f + (u - 0.5f) * k to 0.5f + (v - 0.5f) * k
    }

    /** Inverse of [lensMap]: solves r * f(r) / s = ro radially by Newton steps (monotonic for every k1, k2 except a corner of the cube where it stays finite). */
    fun lensUnmap(u: Float, v: Float, k1: Float, k2: Float, srcAspect: Float): Pair<Float, Float> {
        val a = lensK(k1)
        val b = lensK(k2)
        if (a == 0f && b == 0f) return u to v
        val dx = (u - 0.5f) * srcAspect
        val dy = v - 0.5f
        val corner = 0.5f * sqrt(srcAspect * srcAspect + 1f)
        val ro = sqrt(dx * dx + dy * dy) / corner
        if (ro < 1e-9f) return u to v
        val f1 = lensF(1f, a, b)
        val s = maxOf(f1, 1f)
        val r = if (ro >= f1 / s) {
            ro * s / f1     // beyond the corner the forward map is linear
        } else {
            var x = ro
            repeat(30) {
                val x2 = x * x
                val g = x * lensF(x, a, b) / s - ro
                val dg = ((1f + 0.9f * a * x2 + 0.75f * b * x2 * x2) / s).coerceAtLeast(0.05f)
                x = (x - g / dg).coerceIn(0f, 1f)
            }
            x
        }
        val k = s / lensF(min(r, 1f), a, b)
        return 0.5f + (u - 0.5f) * k to 0.5f + (v - 0.5f) * k
    }

    // ---- Band stretch (formulas mirrored by stretchOut in Shaders.kt) ----

    /** Repaired band: (top, bottom, amount) with top/bottom in 0..1, ordered, gap >= 0.02; amount 0..1, NaN -> default / 0. */
    fun stretchBand(crop: CropState): Triple<Float, Float, Float> {
        val t0 = if (crop.stretchTop.isNaN()) 0.55f else crop.stretchTop.coerceIn(0f, 1f)
        val b0 = if (crop.stretchBottom.isNaN()) 0.95f else crop.stretchBottom.coerceIn(0f, 1f)
        var t = min(t0, b0)
        var b = maxOf(t0, b0)
        if (b - t < 0.02f) {
            b = min(1f, t + 0.02f)
            t = b - 0.02f
        }
        val amount = if (crop.stretchAmount.isNaN()) 0f else crop.stretchAmount.coerceIn(0f, 1f)
        return Triple(t, b, amount)
    }

    /** Height factor of the stretched output: 1 + amount * (bottom - top). */
    fun stretchFactor(crop: CropState): Float {
        val (t, b, a) = stretchBand(crop)
        return 1f + a * (b - t)
    }

    /** Final (stretched) output y -> unstretched output y; piecewise linear, monotonic, 0 -> 0, 1 -> 1 (extends linearly outside 0..1). */
    fun unstretchY(y: Float, crop: CropState): Float {
        val (t, b, a) = stretchBand(crop)
        if (a == 0f) return y
        val yy = y * (1f + a * (b - t))
        val end = t + (b - t) * (1f + a)
        return when {
            yy < t -> yy
            yy < end -> t + (yy - t) / (1f + a)
            else -> b + (yy - end)
        }
    }

    /** Inverse of [unstretchY]. */
    fun stretchY(y: Float, crop: CropState): Float {
        val (t, b, a) = stretchBand(crop)
        if (a == 0f) return y
        val h = 1f + a * (b - t)
        val end = t + (b - t) * (1f + a)
        return when {
            y < t -> y / h
            y < b -> (t + (y - t) * (1f + a)) / h
            else -> (end + (y - b)) / h
        }
    }

    /** Largest box with [contentAspect] centred inside a [containerW] x [containerH] area. */
    fun fit(containerW: Float, containerH: Float, contentAspect: Float): Box {
        return if (containerW / containerH > contentAspect) {
            val w = containerH * contentAspect
            Box((containerW - w) / 2f, 0f, w, containerH)
        } else {
            val h = containerW / contentAspect
            Box(0f, (containerH - h) / 2f, containerW, h)
        }
    }

    /**
     * Largest centred crop (normalised) whose pixels stay inside the canvas after a
     * straighten rotation of [degrees], keeping the canvas aspect.
     */
    fun straightenCrop(canvas: Size, degrees: Float): Pair<Float, Float> {
        val a = Math.toRadians(abs(degrees).toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val w = canvas.width
        val h = canvas.height
        val scale = min(w / (w * c + h * s), h / (w * s + h * c))
        return scale to scale
    }

    /**
     * Largest centred normalised crop with pixel aspect [aspect] (w/h) inside the canvas.
     * Returns (normalised width, normalised height).
     */
    fun aspectCrop(canvas: Size, aspect: Float): Pair<Float, Float> {
        // normalised height needed for full width: nh = canvasW / (aspect * canvasH)
        val k = canvas.width / (aspect * canvas.height)
        return if (k <= 1f) 1f to k else (1f / k) to 1f
    }
}
