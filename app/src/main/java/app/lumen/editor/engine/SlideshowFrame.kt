package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.max

/** Draws one slideshow frame from its [SlideLayer]s; the preview and both exports call this, so they match. */
object SlideshowFrame {
    fun draw(canvas: Canvas, width: Float, height: Float, layers: List<SlideLayer>, photo: (Int) -> Bitmap?) {
        canvas.drawColor(0xFF000000.toInt())
        // Fresh paint: the export thread and the preview may draw at the same time.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (layer in layers) {
            val bmp = photo(layer.index) ?: continue
            if (layer.alpha <= 0f) continue
            // Cover fit, then the Ken Burns zoom around the centre plus its drift, then the slide offset.
            val s = max(width / bmp.width, height / bmp.height) * layer.scale
            val w = bmp.width * s
            val h = bmp.height * s
            val cx = width / 2f + layer.panX * width + layer.shiftX * width
            val cy = height / 2f + layer.panY * height
            paint.alpha = (layer.alpha.coerceIn(0f, 1f) * 255f).toInt()
            canvas.drawBitmap(bmp, null, RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f), paint)
        }
    }
}
