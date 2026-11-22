package app.lumen.editor.collage

import app.lumen.editor.model.CellImage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Geometry for the free-form (scrapbook) collage: photos scattered on the canvas, each with its own centre, width and tilt. */
object FreeLayout {
    private const val MIN_SIZE = 0.1f
    private const val MAX_SIZE = 1.5f
    private const val TILT = 4f

    /** Deterministic starting arrangement: a loose grid with small alternating tilts (±4°), all inside the canvas. */
    fun arrange(images: List<CellImage>, canvasAspect: Float): List<CellImage> {
        val n = images.size
        if (n == 0) return images
        val aspect = if (canvasAspect.isFinite() && canvasAspect > 0f) canvasAspect else 1f
        val cols = ceil(sqrt(n.toFloat())).toInt()
        val rows = ceil(n / cols.toFloat()).toInt()
        // Photos are assumed squarish here; the width is limited by both the column width and the row height.
        val size = minOf(0.8f / cols, 0.8f / rows / aspect)
        return images.mapIndexed { i, img ->
            val r = i / cols
            val c = i % cols
            // A short last row is centred so the scatter does not look lopsided.
            val inRow = if (r == rows - 1) n - r * cols else cols
            val cx = (c + 0.5f + (cols - inRow) / 2f) / cols
            clamp(img.copy(cx = cx, cy = (r + 0.5f) / rows, size = size, rotation = if (i % 2 == 0) -TILT else TILT))
        }
    }

    /** Keeps a photo reachable: centre inside the canvas, width in range, NaN back to defaults. */
    fun clamp(image: CellImage): CellImage = image.copy(
        cx = fin(image.cx, 0.5f).coerceIn(0f, 1f),
        cy = fin(image.cy, 0.5f).coerceIn(0f, 1f),
        size = fin(image.size, 0.45f).coerceIn(MIN_SIZE, MAX_SIZE),
        rotation = fin(image.rotation, 0f),
    )

    /** Half extents (width, height) of an unrotated photo, in canvas-height units (canvas width = [canvasAspect]). */
    fun halfExtents(image: CellImage, aspect: Float, canvasAspect: Float): Pair<Float, Float> {
        val hw = image.size * canvasAspect / 2f
        return hw to hw / (if (aspect > 0f) aspect else 1f)
    }

    /** Topmost photo under (x, y), both normalised 0..1 on the canvas; later list entries are drawn on top. */
    fun hitTest(images: List<CellImage>, aspects: List<Float>, x: Float, y: Float, canvasAspect: Float): Int? {
        for (i in images.indices.reversed()) {
            val img = images[i]
            val dx = (x - img.cx) * canvasAspect
            val dy = y - img.cy
            val rad = img.rotation * PI.toFloat() / 180f
            // Undo the photo's tilt so the test is an axis-aligned box check.
            val lx = dx * cos(rad) + dy * sin(rad)
            val ly = -dx * sin(rad) + dy * cos(rad)
            val (hw, hh) = halfExtents(img, aspects.getOrNull(i) ?: 1f, canvasAspect)
            if (abs(lx) <= hw && abs(ly) <= hh) return i
        }
        return null
    }

    /** One step up the stack (drawn later); returns the list and the photo's new index. The top photo stays. */
    fun raise(images: List<CellImage>, index: Int): Pair<List<CellImage>, Int> =
        if (index !in images.indices || index == images.lastIndex) images to index
        else images.toMutableList().also { java.util.Collections.swap(it, index, index + 1) } to index + 1

    /** One step down the stack; the bottom photo stays. */
    fun lower(images: List<CellImage>, index: Int): Pair<List<CellImage>, Int> =
        if (index !in images.indices || index == 0) images to index
        else images.toMutableList().also { java.util.Collections.swap(it, index, index - 1) } to index - 1

    fun bringToFront(images: List<CellImage>, index: Int): List<CellImage> {
        if (index !in images.indices) return images
        return images.filterIndexed { i, _ -> i != index } + images[index]
    }

    private fun fin(v: Float, default: Float) = if (v.isFinite()) v else default
}
