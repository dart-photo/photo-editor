package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
        var h = crop.height * canvas.height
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
    fun outputToSource(ox: Float, oy: Float, srcW: Int, srcH: Int, crop: CropState): Pair<Float, Float> {
        val canvas = canvasSize(srcW, srcH, crop)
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
        return when (((crop.quarterTurns % 4) + 4) % 4) {
            0 -> qx / w to qy / h
            1 -> qy / w to (h - qx) / h
            2 -> (w - qx) / w to (h - qy) / h
            else -> (w - qy) / w to qx / h
        }
    }

    /** Inverse of [outputToSource]. */
    fun sourceToOutput(sx: Float, sy: Float, srcW: Int, srcH: Int, crop: CropState): Pair<Float, Float> {
        val canvas = canvasSize(srcW, srcH, crop)
        val w = srcW.toFloat()
        val h = srcH.toFloat()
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
        return ((px / canvas.width) - crop.left) / crop.width to ((py / canvas.height) - crop.top) / crop.height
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
