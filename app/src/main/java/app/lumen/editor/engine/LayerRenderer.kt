package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.TextLayer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Draws overlay layers onto a finished image; shared by preview and export. */
object LayerRenderer {
    /** Text block laid out at a given output size, in pixels. */
    private class TextBlock(val layout: StaticLayout, val paint: TextPaint, val textSize: Float, val width: Float, val pad: Float)

    private fun typeface(l: TextLayer): Typeface {
        val base = when (l.font) {
            "serif" -> Typeface.SERIF
            "mono" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        val style = when {
            l.bold && l.italic -> Typeface.BOLD_ITALIC
            l.bold -> Typeface.BOLD
            l.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, style)
    }

    private fun block(l: TextLayer, width: Float, height: Float): TextBlock? {
        if (l.text.isBlank()) return null
        val size = l.scale * min(width, height)
        if (size < 1f) return null
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = typeface(l)
        }
        var maxLine = 1f
        for (line in l.text.split('\n')) maxLine = max(maxLine, Layout.getDesiredWidth(line, paint))
        val w = ceil(maxLine).toInt()
        val align = when (l.align) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val layout = StaticLayout.Builder.obtain(l.text, 0, l.text.length, paint, w).setAlignment(align).build()
        val pad = if (l.background != 0L) 0.25f * size else 0f
        return TextBlock(layout, paint, size, w.toFloat(), pad)
    }

    private fun drawText(canvas: Canvas, l: TextLayer, b: TextBlock) {
        val h = b.layout.height.toFloat()
        if (l.background != 0L) {
            val lineH = h / b.layout.lineCount
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = l.background.toInt() }
            canvas.drawRoundRect(RectF(-b.pad, -b.pad, b.width + b.pad, h + b.pad), 0.2f * lineH, 0.2f * lineH, bg)
        }
        val p = b.paint
        if (l.shadow > 0f) {
            val r = l.shadow * 0.15f * b.textSize
            p.style = Paint.Style.FILL
            p.color = l.color.toInt()
            p.setShadowLayer(r, r, r, 0xB0000000.toInt())
            b.layout.draw(canvas)
            p.clearShadowLayer()
        }
        if (l.strokeWidth > 0f) {
            p.style = Paint.Style.STROKE
            p.strokeJoin = Paint.Join.ROUND
            p.strokeWidth = l.strokeWidth * b.textSize
            p.color = l.strokeColor.toInt()
            b.layout.draw(canvas)
        }
        p.style = Paint.Style.FILL
        p.color = l.color.toInt()
        b.layout.draw(canvas)
    }

    fun draw(canvas: Canvas, width: Float, height: Float, layers: List<Layer>, image: (String) -> Bitmap?) {
        for (raw in layers) {
            val layer = LayerMath.clamp(raw)
            if (layer.opacity <= 0f) continue
            val saved = canvas.save()
            canvas.translate(layer.cx * width, layer.cy * height)
            canvas.rotate(layer.rotation)
            val alpha = (layer.opacity * 255f).toInt()
            when (layer) {
                is TextLayer -> block(layer, width, height)?.let { b ->
                    val h = b.layout.height.toFloat()
                    canvas.translate(-b.width / 2f, -h / 2f)
                    // Group alpha so overlapping shadow/stroke/fill fade together.
                    val extra = b.pad + b.textSize
                    canvas.saveLayerAlpha(-extra, -extra, b.width + extra, h + extra, alpha)
                    drawText(canvas, layer, b)
                }
                is ImageLayer -> image(layer.source)?.let { bmp ->
                    val w = layer.scale * width
                    val h = w * bmp.height / bmp.width
                    if (layer.flipH) canvas.scale(-1f, 1f)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
                    canvas.drawBitmap(bmp, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), paint)
                }
                // Drawn by the paint track.
                is PaintLayer -> Unit
            }
            canvas.restoreToCount(saved)
        }
    }

    fun measure(layer: Layer, width: Float, height: Float, image: (String) -> Bitmap?): LayerMath.Extent {
        val l = LayerMath.clamp(layer)
        val fallback = LayerMath.Extent(l.scale * 0.5f, l.scale * 0.5f * width / height)
        return when (l) {
            is TextLayer -> block(l, width, height)?.let { b ->
                LayerMath.Extent((b.width / 2f + b.pad) / width, (b.layout.height / 2f + b.pad) / height)
            } ?: fallback
            is ImageLayer -> image(l.source)?.let { bmp ->
                val w = l.scale * width
                LayerMath.Extent(w / 2f / width, w * bmp.height / bmp.width / 2f / height)
            } ?: fallback
            is PaintLayer -> LayerMath.Extent(0.5f, 0.5f)
        }
    }
}
