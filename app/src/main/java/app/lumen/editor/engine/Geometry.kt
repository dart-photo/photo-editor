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
