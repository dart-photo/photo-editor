package app.lumen.editor.collage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import kotlin.math.max
import kotlin.math.min

/**
 * Draws a collage onto an android.graphics.Canvas. Used for the on-screen preview
 * (via Compose's native canvas) and for export, so both always match.
 */
object CollageRenderer {

    private const val EDGE = 1e-3f

    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val selectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun cellRects(state: CollageState, width: Float, height: Float): List<Pair<Int, RectF>> {
        val gap = state.spacing * min(width, height)
        return CollageLayout.compute(state.root).cells.map { c ->
            // Inner edges get half a gap from each side; outer edges get a full gap.
            c.slot to RectF(
                c.left * width + gap / 2f + if (c.left < EDGE) gap / 2f else 0f,
                c.top * height + gap / 2f + if (c.top < EDGE) gap / 2f else 0f,
                c.right * width - gap / 2f - if (c.right > 1f - EDGE) gap / 2f else 0f,
                c.bottom * height - gap / 2f - if (c.bottom > 1f - EDGE) gap / 2f else 0f,
            )
        }
    }

    fun draw(canvas: Canvas, width: Float, height: Float, state: CollageState, bitmaps: List<Bitmap?>, selected: Int? = null) {
        // Compose's Canvas does not clip to its bounds, so drawColor would flood the whole window.
        val outer = canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        canvas.drawColor(state.background.toInt())
        val radius = state.cornerRadius * min(width, height)
        for ((slot, rect) in cellRects(state, width, height)) {
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            val bitmap = bitmaps.getOrNull(slot)
            val image = state.images.getOrNull(slot)
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
            if (bitmap != null && image != null) {
                canvas.drawBitmap(bitmap, null, imageRect(rect, bitmap.width, bitmap.height, image), imagePaint)
            } else {
                canvas.drawColor(0xFF2A2A2E.toInt())
            }
            canvas.restore()
            if (slot == selected) {
                selectPaint.color = 0xFFF4B860.toInt()
                selectPaint.strokeWidth = max(3f, min(width, height) * 0.006f)
                canvas.drawRoundRect(rect, radius, radius, selectPaint)
            }
        }
        canvas.restoreToCount(outer)
    }

    /** Centre-crop the image into [cell], then apply the slot's zoom and pan. */
    fun imageRect(cell: RectF, imgW: Int, imgH: Int, image: CellImage): RectF {
        val scale = max(cell.width() / imgW, cell.height() / imgH) * image.zoom
        val w = imgW * scale
        val h = imgH * scale
        val cx = cell.centerX() + image.offsetX * cell.width()
        val cy = cell.centerY() + image.offsetY * cell.height()
        return RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
    }

    /** Limits pan so the image always covers its cell. */
    fun clampPan(image: CellImage, cellW: Float, cellH: Float, imgW: Int, imgH: Int): CellImage {
        val zoom = image.zoom.coerceIn(1f, 5f)
        val scale = max(cellW / imgW, cellH / imgH) * zoom
        val maxX = ((imgW * scale - cellW) / 2f / cellW).coerceAtLeast(0f)
        val maxY = ((imgH * scale - cellH) / 2f / cellH).coerceAtLeast(0f)
        return image.copy(zoom = zoom, offsetX = image.offsetX.coerceIn(-maxX, maxX), offsetY = image.offsetY.coerceIn(-maxY, maxY))
    }
}
