package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.Stroke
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

    private fun strokePath(s: Stroke, w: Float, h: Float): Path {
        val p = Path()
        val n = s.points.size / 2
        fun x(i: Int) = s.points[i * 2] * w
        fun y(i: Int) = s.points[i * 2 + 1] * h
        p.moveTo(x(0), y(0))
        if (n == 2) p.lineTo(x(1), y(1))
        // Quadratic through midpoints keeps the curve smooth without overshooting the touch points.
        if (n >= 3) {
            for (i in 1 until n - 1) p.quadTo(x(i), y(i), (x(i) + x(i + 1)) / 2f, (y(i) + y(i + 1)) / 2f)
            p.lineTo(x(n - 1), y(n - 1))
        }
        return p
    }

    private fun strokePaint(color: Int, widthPx: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = widthPx
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** Draws one stroke at the given output size; an eraser stroke clears whatever the current layer holds. */
    fun drawStroke(canvas: Canvas, raw: Stroke, width: Float, height: Float) {
        val s = StrokeMath.clamp(raw)
        if (s.points.size < 2 || s.opacity <= 0f) return
        val widthPx = s.width * min(width, height)
        val grouped = s.brush != "eraser" && s.opacity < 1f
        val saved = if (grouped) canvas.saveLayerAlpha(0f, 0f, width, height, (s.opacity * 255f).toInt()) else -1
        val dot = s.points.size == 2 || StrokeMath.isDot(s)
        val path = if (dot) null else strokePath(s, width, height)
        val cx = s.points[0] * width
        val cy = s.points[1] * height

        fun paint(color: Int, wPx: Float, blur: Float = 0f, dash: Boolean = false, clear: Boolean = false): Paint {
            val p = strokePaint(color, wPx)
            if (blur > 0f) p.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            if (dash) p.pathEffect = DashPathEffect(floatArrayOf(2f * wPx, 2f * wPx), 0f)
            if (clear) p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            return p
        }

        fun draw(p: Paint) {
            if (path != null) {
                canvas.drawPath(path, p)
            } else {
                // A single touch must still leave a round dot, which a zero-length path would not.
                val fill = Paint(p).apply { style = Paint.Style.FILL; pathEffect = null }
                canvas.drawCircle(cx, cy, p.strokeWidth / 2f, fill)
            }
        }

        val color = s.color.toInt()
        when (s.brush) {
            "neon" -> {
                draw(paint(color, widthPx * 2.2f, blur = max(1f, widthPx)))
                draw(paint(Color.WHITE, widthPx * 0.45f))
            }
            "dashed" -> draw(paint(color, widthPx, dash = true))
            "eraser" -> draw(paint(Color.BLACK, widthPx, clear = true))
            else -> draw(paint(color, widthPx))
        }
        if (grouped) canvas.restoreToCount(saved)
    }

    private fun drawPaintLayer(canvas: Canvas, l: PaintLayer, width: Float, height: Float) {
        if (l.strokes.isEmpty()) return
        // Own layer so the eraser removes brush strokes only, never the photo underneath.
        val saved = canvas.saveLayerAlpha(0f, 0f, width, height, (l.opacity * 255f).toInt())
        for (s in l.strokes) drawStroke(canvas, s, width, height)
        canvas.restoreToCount(saved)
    }

    fun draw(canvas: Canvas, width: Float, height: Float, layers: List<Layer>, image: (String) -> Bitmap?) {
        for (raw in layers) {
            val layer = LayerMath.clamp(raw)
            if (layer.opacity <= 0f) continue
            // Paint always covers the whole output, so skip the pose transform.
            if (layer is PaintLayer) {
                drawPaintLayer(canvas, layer, width, height)
                continue
            }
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
                is PaintLayer -> Unit // handled above
                // Drawn by the shapes track.
                is ShapeLayer -> Unit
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
            is ShapeLayer -> LayerMath.Extent(l.scale * 0.5f, l.scale * 0.5f / l.aspect * width / height)
        }
    }
}
