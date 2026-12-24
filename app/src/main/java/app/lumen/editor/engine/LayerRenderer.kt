package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.MagnifierLayer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.Stroke
import app.lumen.editor.model.TextLayer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Draws overlay layers onto a finished image; shared by preview and export. */
object LayerRenderer {
    private const val MASK_MAX = 1024f

    // Mask bitmaps by shape and size; the preview redraws every frame, so do not rebuild them each time.
    private val maskCache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 4
    }

    // Tinted sticker outlines by source, width and colour; built once, the preview redraws every frame.
    private val outlineCache = object : LinkedHashMap<String, Pair<Bitmap, Float>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Bitmap, Float>>?) = size > 6
    }

    // Pictures with their eraser strokes applied, by source, size and strokes; the preview redraws every frame.
    private val erasedCache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 4
    }

    /** [bmp] with [l]'s eraser strokes cleared to transparent; [bmp] itself when there are none. */
    private fun erased(l: ImageLayer, bmp: Bitmap): Bitmap {
        if (l.erase.isEmpty()) return bmp
        val key = "${l.source}|${bmp.width}x${bmp.height}|${l.erase.hashCode()}"
        synchronized(erasedCache) { erasedCache[key]?.let { if (!it.isRecycled) return it } }
        val out = bmp.copy(Bitmap.Config.ARGB_8888, true) ?: return bmp
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        }
        for (st in l.erase) {
            val p = st.points
            if (p.size < 2) continue
            paint.strokeWidth = st.width * out.width
            val path = android.graphics.Path().apply {
                moveTo(p[0] * out.width, p[1] * out.height)
                // A tap is one point: a zero-length line still draws a round dot.
                if (p.size == 2) lineTo(p[0] * out.width + 0.01f, p[1] * out.height)
                var i = 2
                while (i + 1 < p.size) { lineTo(p[i] * out.width, p[i + 1] * out.height); i += 2 }
            }
            c.drawPath(path, paint)
        }
        synchronized(erasedCache) { erasedCache[key] = out }
        return out
    }

    // Pictures with their tone ("Khớp màu", brightness, warmth) applied, by source, size, strokes and tone.
    private val tonedCache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 4
    }

    /** [bmp] (already erased) through [l]'s tone look-up table; [bmp] itself when the tone changes nothing. */
    private fun toned(l: ImageLayer, bmp: Bitmap): Bitmap {
        val lut = PictureTone.lut(l.tone, l.toneBrightness, l.toneWarmth) ?: return bmp
        val key = "${l.source}|${bmp.width}x${bmp.height}|${l.erase.hashCode()}|${l.tone.hashCode()}|${l.toneBrightness}|${l.toneWarmth}"
        synchronized(tonedCache) { tonedCache[key]?.let { if (!it.isRecycled) return it } }
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val out = Bitmap.createBitmap(PictureTone.apply(px, lut), bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        synchronized(tonedCache) { tonedCache[key] = out }
        return out
    }

    /** Outline bitmap for [l] drawn from [bmp] and its pad as a fraction of the image width; null when the layer has none. */
    private fun outline(l: ImageLayer, bmp: Bitmap): Pair<Bitmap, Float>? {
        if (l.outlineWidth <= 0f) return null
        val key = "${l.source}|${bmp.width}x${bmp.height}|${l.outlineWidth}|${l.outlineColor}|${l.erase.hashCode()}"
        synchronized(outlineCache) { outlineCache[key]?.let { return it } }
        val k = StickerOutline.gridScale(bmp.width, bmp.height)
        val sw = max(1, (bmp.width * k).toInt())
        val sh = max(1, (bmp.height * k).toInt())
        val small = if (sw == bmp.width && sh == bmp.height) bmp else Bitmap.createScaledBitmap(bmp, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== bmp) small.recycle()
        val o = StickerOutline.alpha(ByteArray(sw * sh) { (px[it] ushr 24).toByte() }, sw, sh, l.outlineWidth) ?: return null
        val rgb = l.outlineColor.toInt() and 0xFFFFFF
        val ca = (l.outlineColor ushr 24).toInt() and 255
        val tinted = IntArray(o.width * o.height) { i -> (((o.alpha[i].toInt() and 255) * ca / 255) shl 24) or rgb }
        val result = Bitmap.createBitmap(tinted, o.width, o.height, Bitmap.Config.ARGB_8888) to o.pad.toFloat() / sw
        synchronized(outlineCache) { outlineCache[key] = result }
        return result
    }

    /**
     * Text block laid out at a given output size, in pixels. The content box is [width] × [height] from (0, 0); [arc] bends a
     * single [line] of text; a speech bubble's body has half size [bubbleHw] × [bubbleHh] around the box centre (0 = none).
     */
    private class TextBlock(
        val layout: StaticLayout,
        val paint: TextPaint,
        val textSize: Float,
        val width: Float,
        val height: Float,
        val pad: Float,
        val arc: ArcMath.Arc?,
        val line: String,
        val bubbleHw: Float,
        val bubbleHh: Float,
    ) {
        /** Half size of the box that hit tests, masks and the selection frame use. */
        val halfW: Float get() = max(width / 2f + pad, bubbleHw)
        val halfH: Float get() = max(height / 2f + pad, bubbleHh)
    }

    private fun typeface(l: TextLayer): Typeface = FontTypefaces.get(l.font, l.bold, l.italic)

    private fun block(l: TextLayer, width: Float, height: Float): TextBlock? {
        if (l.text.isBlank()) return null
        val size = l.scale * min(width, height)
        if (size < 1f) return null
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = typeface(l)
            letterSpacing = l.letterSpacing.coerceIn(0f, 0.6f)
        }
        var maxLine = 1f
        for (line in l.text.split('\n')) maxLine = max(maxLine, Layout.getDesiredWidth(line, paint))
        val w = ceil(maxLine).toInt()
        val align = when (l.align) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val layout = StaticLayout.Builder.obtain(l.text, 0, l.text.length, paint, w).setAlignment(align).setLineSpacing(0f, l.lineSpacing.coerceIn(0.8f, 1.6f)).build()
        val pad = if (l.background != 0L) {
            if (l.backgroundStyle == "pill") 0.36f * size else 0.25f * size
        } else 0f
        // Arc text is one line: a bent paragraph would need one circle per line and reads badly.
        val line = l.text.replace('\n', ' ')
        val arc = if (l.arc != 0f) ArcMath.geometry(Layout.getDesiredWidth(line, paint), size, l.arc) else null
        val bw = arc?.boxW ?: w.toFloat()
        val bh = arc?.boxH ?: layout.height.toFloat()
        val bubble = if (l.bubble != "none") BubbleMath.body(l.bubble, bw / 2f + pad, bh / 2f + pad, size) else (0f to 0f)
        return TextBlock(layout, paint, size, bw, bh, pad, arc, line, bubble.first, bubble.second)
    }

    /** Area the text group layer must cover: glyphs, bubble with its tail, outline and glow, so nothing hits a hard edge. */
    private fun textBounds(l: TextLayer, b: TextBlock): RectF {
        val m = b.pad + b.textSize
        val r = RectF(-m, -m, b.width + m, b.height + m)
        if (b.bubbleHw > 0f) {
            val bb = BubbleMath.bounds(l.bubble, b.bubbleHw, b.bubbleHh, l.tailX, l.tailY)
            val e = 0.1f * b.textSize
            r.union(b.width / 2f + bb[0] - e, b.height / 2f + bb[1] - e, b.width / 2f + bb[2] + e, b.height / 2f + bb[3] + e)
        }
        return r
    }

    private fun drawContent(canvas: Canvas, b: TextBlock, paint: TextPaint) {
        val arc = b.arc
        if (arc == null) {
            b.layout.draw(canvas)
            return
        }
        val sc = canvas.save()
        canvas.translate(-arc.minX, -arc.minY)
        val path = Path().apply { addArc(RectF(-arc.radius, -arc.radius, arc.radius, arc.radius), arc.startDeg, arc.signedSweepDeg) }
        canvas.drawTextOnPath(b.line, path, 0f, 0f, paint)
        canvas.restoreToCount(sc)
    }

    /** Speech bubble (13 D2) behind the text: body with tail, thought dots or callout arrow, filled then outlined. */
    private fun drawBubble(canvas: Canvas, l: TextLayer, b: TextBlock) {
        val sc = canvas.save()
        canvas.translate(b.width / 2f, b.height / 2f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = l.bubbleColor.toInt() }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 0.06f * b.textSize
            color = (if (l.bubbleStroke != 0L) l.bubbleStroke else l.bubbleColor).toInt()
        }
        val o = BubbleMath.outline(l.bubble, b.bubbleHw, b.bubbleHh, l.tailX, l.tailY)
        val path = Path()
        for (i in 0 until o.size / 2) if (i == 0) path.moveTo(o[0], o[1]) else path.lineTo(o[i * 2], o[i * 2 + 1])
        path.close()
        BubbleMath.arrow(l.bubble, b.bubbleHw, b.bubbleHh, l.tailX, l.tailY)?.let { a ->
            canvas.drawLine(a[0], a[1], a[2], a[3], line)
            val head = Path().apply { moveTo(a[4], a[5]); lineTo(a[6], a[7]); lineTo(a[8], a[9]); close() }
            canvas.drawPath(head, Paint(line).apply { style = Paint.Style.FILL_AND_STROKE })
        }
        for (d in BubbleMath.dots(l.bubble, b.bubbleHw, b.bubbleHh, l.tailX, l.tailY)) {
            canvas.drawCircle(d[0], d[1], d[2], fill)
            if (l.bubbleStroke != 0L) canvas.drawCircle(d[0], d[1], d[2], line)
        }
        canvas.drawPath(path, fill)
        if (l.bubbleStroke != 0L) canvas.drawPath(path, line)
        canvas.restoreToCount(sc)
    }

    private fun drawText(canvas: Canvas, l: TextLayer, b: TextBlock) {
        val h = b.height
        if (b.bubbleHw > 0f) drawBubble(canvas, l, b)
        if (l.background != 0L) {
            val lineH = if (b.arc != null) b.textSize else h / max(1, b.layout.lineCount)
            val baseColor = l.background.toInt()
            val alpha = (Color.alpha(baseColor) * l.backgroundAlpha.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
            val bgColor = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            val padY = if (l.backgroundStyle == "pill") 0.20f * b.textSize else b.pad
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val effectiveStyle = if (l.backgroundStyle == "strip" && b.arc != null) "rounded" else l.backgroundStyle
            when (effectiveStyle) {
                "rect" -> canvas.drawRect(RectF(-b.pad, -padY, b.width + b.pad, h + padY), bg)
                "pill" -> {
                    // Cap radius to single-line height so multi-line blocks never clip outer characters.
                    val r = min((h + padY * 2f) / 2f, lineH * 0.65f)
                    canvas.drawRoundRect(RectF(-b.pad, -padY, b.width + b.pad, h + padY), r, r, bg)
                }
                "outline" -> {
                    bg.style = Paint.Style.STROKE
                    bg.strokeWidth = max(2f, 0.06f * b.textSize)
                    canvas.drawRoundRect(RectF(-b.pad, -padY, b.width + b.pad, h + padY), 0.2f * lineH, 0.2f * lineH, bg)
                }
                "strip" -> {
                    val rx = 0.16f * lineH
                    val padH = 0.20f * b.textSize
                    val padV = 0.08f * b.textSize
                    // Union all line strips into one Path so semi-transparent fills never double-darken where lines meet.
                    val union = Path()
                    val tmp = Path()
                    for (i in 0 until b.layout.lineCount) {
                        val ll = b.layout.getLineLeft(i)
                        val lr = b.layout.getLineRight(i)
                        if (lr <= ll) continue
                        val lt = b.layout.getLineTop(i).toFloat()
                        val lb = b.layout.getLineBottom(i).toFloat()
                        tmp.reset()
                        tmp.addRoundRect(RectF(ll - padH, lt - padV, lr + padH, lb + padV), rx, rx, Path.Direction.CW)
                        union.op(tmp, Path.Op.UNION)
                    }
                    canvas.drawPath(union, bg)
                }
                else -> canvas.drawRoundRect(RectF(-b.pad, -padY, b.width + b.pad, h + padY), 0.2f * lineH, 0.2f * lineH, bg)
            }
        }
        val p = b.paint
        if (l.glow > 0f) {
            // Outer glow (13 D2): an unshifted blurred copy in the glow colour; its radius stays well inside the group bounds.
            p.style = Paint.Style.FILL
            p.color = l.color.toInt()
            p.setShadowLayer(l.glow * 0.45f * b.textSize, 0f, 0f, l.glowColor.toInt())
            drawContent(canvas, b, p)
            p.clearShadowLayer()
        }
        if (l.shadow > 0f) {
            val r = l.shadow * 0.15f * b.textSize
            p.style = Paint.Style.FILL
            p.color = l.color.toInt()
            p.setShadowLayer(r, r, r, 0xB0000000.toInt())
            drawContent(canvas, b, p)
            p.clearShadowLayer()
        }
        if (l.strokeWidth > 0f) {
            p.style = Paint.Style.STROKE
            p.strokeJoin = Paint.Join.ROUND
            p.strokeWidth = l.strokeWidth * b.textSize
            p.color = l.strokeColor.toInt()
            drawContent(canvas, b, p)
        }
        p.style = Paint.Style.FILL
        p.color = l.color.toInt()
        drawContent(canvas, b, p)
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
        drawStrokeInternal(canvas, StrokeMath.clamp(raw), width, height)
    }

    /** Zero-copy live preview draw for already-clamped points while the user is actively dragging a brush. */
    fun drawLiveStroke(canvas: Canvas, s: Stroke, width: Float, height: Float) {
        drawStrokeInternal(canvas, s, width, height)
    }

    private fun drawStrokeInternal(canvas: Canvas, s: Stroke, width: Float, height: Float) {
        if (s.points.size < 2 || s.opacity <= 0f) return
        val widthPx = s.width * min(width, height)
        val grouped = s.brush != "eraser" && s.opacity < 1f
        val saved = if (grouped) canvas.saveLayerAlpha(0f, 0f, width, height, (s.opacity * 255f).toInt()) else -1
        if (s.brush == "pattern") {
            drawPattern(canvas, s, width, height)
            if (grouped) canvas.restoreToCount(saved)
            return
        }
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

    // Unit-box paths per pattern; stamps only scale and rotate them, so they are built once.
    private val patternPaths = HashMap<String, Path>()

    private fun patternPath(name: String): Path = synchronized(patternPaths) {
        patternPaths.getOrPut(name) {
            val o = PatternBrush.outline(name)
            Path().apply {
                for (i in 0 until o.size / 2) if (i == 0) moveTo(o[0], o[1]) else lineTo(o[i * 2], o[i * 2 + 1])
                close()
            }
        }
    }

    /** Pattern brush (13 D1): each stamp is the unit outline moved, turned and scaled; a bubble is a ring with a highlight. */
    private fun drawPattern(canvas: Canvas, s: Stroke, width: Float, height: Float) {
        val name = PatternBrush.nameOrHeart(s.pattern)
        val path = patternPath(name)
        val short = min(width, height)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = s.color.toInt() }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = s.color.toInt(); strokeWidth = 0.09f }
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xCCFFFFFF.toInt() }
        for (st in PatternBrush.stamps(s, width, height)) {
            val px = st.size * short
            if (px < 0.5f) continue
            val sc = canvas.save()
            canvas.translate(st.x * width, st.y * height)
            canvas.rotate(st.rotation)
            canvas.scale(px, px)
            if (name == "bubble") {
                canvas.drawCircle(0f, 0f, 0.455f, ring)
                canvas.drawCircle(-0.2f, -0.2f, 0.08f, shine)
            } else {
                canvas.drawPath(path, fill)
            }
            canvas.restoreToCount(sc)
        }
    }

    private fun drawPaintLayer(canvas: Canvas, l: PaintLayer, width: Float, height: Float) {
        if (l.strokes.isEmpty()) return
        // Own layer so the eraser removes brush strokes only, never the photo underneath.
        val saved = canvas.saveLayerAlpha(0f, 0f, width, height, (l.opacity * 255f).toInt())
        for (s in l.strokes) drawStroke(canvas, s, width, height)
        canvas.restoreToCount(saved)
    }

    private fun toBlendMode(name: String): BlendMode = when (name) {
        "multiply" -> BlendMode.MULTIPLY
        "screen" -> BlendMode.SCREEN
        "overlay" -> BlendMode.OVERLAY
        "softlight" -> BlendMode.SOFT_LIGHT
        "darken" -> BlendMode.DARKEN
        "lighten" -> BlendMode.LIGHTEN
        else -> BlendMode.SRC_OVER
    }

    private fun drawShape(canvas: Canvas, l: ShapeLayer, width: Float, height: Float) {
        val w = l.scale * width
        val h = w / l.aspect
        val short = min(width, height)
        val isLine = l.shape == "line"
        // A line has no area, so give it a visible default thickness.
        val strokePx = if (isLine && l.strokeWidth == 0f) 0.006f * short else l.strokeWidth * short
        val colour = if (isLine) (if (l.strokeColor != 0L) l.strokeColor else l.fill).toInt() else l.strokeColor.toInt()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = l.fill.toInt() }
        // Gradient spans the shape's own box so it looks the same at any size; a hidden fill stays hidden.
        if (l.fill != 0L && l.fill2 != 0L && !isLine) {
            fillPaint.shader = LinearGradient(0f, -h / 2f, 0f, h / 2f, l.fill.toInt(), l.fill2.toInt(), Shader.TileMode.CLAMP)
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeWidth = strokePx
            color = colour
        }
        val saved = canvas.saveLayerAlpha(-w / 2f - strokePx, -h / 2f - strokePx, w / 2f + strokePx, h / 2f + strokePx, (l.opacity * 255f).toInt())
        val box = RectF(-w / 2f, -h / 2f, w / 2f, h / 2f)
        when (l.shape) {
            "line" -> canvas.drawLine(-w / 2f, 0f, w / 2f, 0f, linePaint)
            "ellipse" -> {
                if (l.fill != 0L) canvas.drawOval(box, fillPaint)
                if (strokePx > 0f) canvas.drawOval(box, linePaint)
            }
            "rect" -> {
                if (l.fill != 0L) canvas.drawRect(box, fillPaint)
                if (strokePx > 0f) canvas.drawRect(box, linePaint)
            }
            else -> {
                val o = ShapeMath.outline(l.shape)
                val path = Path()
                for (i in 0 until o.size / 2) {
                    val x = o[i * 2] * w
                    val y = o[i * 2 + 1] * h
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                if (l.fill != 0L) canvas.drawPath(path, fillPaint)
                if (strokePx > 0f) canvas.drawPath(path, linePaint)
            }
        }
        canvas.restoreToCount(saved)
    }

    /** Watermark mode: one group layer so overlapping repeats fade together instead of stacking. */
    private fun drawTiledText(canvas: Canvas, l: TextLayer, width: Float, height: Float) {
        val b = block(l, width, height) ?: return
        val h = b.height
        val short = min(width, height)
        // Pitch = block size + gap, so repeats do not collide at the default spacing.
        val gap = l.tileGap + max(b.width, h) / short
        val saved = canvas.saveLayerAlpha(0f, 0f, width, height, (l.opacity * 255f).toInt())
        for ((px, py) in ShapeMath.tileCentres(gap, width / height)) {
            val s = canvas.save()
            canvas.translate(px * width, py * height)
            canvas.rotate(l.rotation)
            canvas.translate(-b.width / 2f, -h / 2f)
            drawText(canvas, l, b)
            canvas.restoreToCount(s)
        }
        canvas.restoreToCount(saved)
    }

    /**
     * Draws [layers] over an output of [width] × [height]. [subject] is the subject matte over the whole output (alpha =
     * subject, any size, see SubjectMatte); layers marked behindSubject are cut by it so they look behind the person.
     * [photo] is the rendered OUTPUT image under the layers (any size; it may be the very bitmap [canvas] draws on):
     * magnifiers enlarge it, and without it they show an empty lens.
     */
    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        layers: List<Layer>,
        subject: Bitmap? = null,
        photo: Bitmap? = null,
        image: (String) -> Bitmap?,
    ) {
        // Copied before anything is drawn, so a magnifier shows the photo even when the canvas draws onto that same bitmap.
        val lensCrops = if (photo == null) emptyMap() else layers.filterIsInstance<MagnifierLayer>().associate { m ->
            val l = LayerMath.clamp(m) as MagnifierLayer
            m.id to lensCrop(photo, MagnifierMath.sourceRect(l, photo.width, photo.height))
        }
        for (raw in layers) {
            val layer = LayerMath.clamp(raw)
            if (layer.opacity <= 0f) continue
            // Blend modes need the layer drawn in isolation, then composited with the mode.
            val blendSaved = if (layer.blend != "normal") {
                canvas.saveLayer(0f, 0f, width, height, Paint().apply { blendMode = toBlendMode(layer.blend) })
            } else {
                -1
            }
            // Own layer so DST_OUT removes the subject from this layer only, never from the photo or other layers.
            val cut = if (layer.behindSubject && layer !is PaintLayer) subject else null
            val cutSaved = if (cut != null) canvas.saveLayer(0f, 0f, width, height, null) else -1
            if (layer is MagnifierLayer) {
                drawMagnifier(canvas, layer, width, height, photo, lensCrops[layer.id])
            } else {
                drawOne(canvas, width, height, layer, image)
            }
            if (cut != null) {
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
                canvas.drawBitmap(cut, null, RectF(0f, 0f, width, height), paint)
                canvas.restoreToCount(cutSaved)
            }
            if (blendSaved >= 0) canvas.restoreToCount(blendSaved)
        }
    }

    // Lens crops by photo (identity + pixel generation) and square; the live overlay redraws every frame while dragging.
    private val cropCache = object : LinkedHashMap<String, Bitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 4
    }

    /** Pixels of [photo] inside [r] (left, top, right, bottom); parts past the photo's edge stay transparent. */
    private fun lensCrop(photo: Bitmap, r: IntArray): Bitmap {
        val key = "${System.identityHashCode(photo)}|${photo.generationId}|${r.joinToString(",")}"
        synchronized(cropCache) { cropCache[key]?.let { return it } }
        val crop = Bitmap.createBitmap(r[2] - r[0], r[3] - r[1], Bitmap.Config.ARGB_8888)
        Canvas(crop).drawBitmap(photo, -r[0].toFloat(), -r[1].toFloat(), null)
        synchronized(cropCache) { cropCache[key] = crop }
        return crop
    }

    /** Magnifier (13 D4): connector, thin source ring, then the zoomed circle with its border, faded together. */
    private fun drawMagnifier(canvas: Canvas, l: MagnifierLayer, width: Float, height: Float, photo: Bitmap?, crop: Bitmap?) {
        val r = MagnifierMath.radiusPx(l, width, height)
        if (r < 1f) return
        val rs = MagnifierMath.sourceRadiusPx(l, width, height)
        val sx = l.sx * width
        val sy = l.sy * height
        val tx = l.cx * width
        val ty = l.cy * height
        val bw = max(1.5f, 0.06f * r)
        val m = bw + 2f
        val bounds = RectF(min(sx - rs, tx - r) - m, min(sy - rs, ty - r) - m, max(sx + rs, tx + r) + m, max(sy + rs, ty + r) + m)
        val saved = canvas.saveLayerAlpha(bounds, (l.opacity * 255f).toInt())
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            color = l.borderColor.toInt()
            strokeWidth = bw * 0.5f
        }
        MagnifierMath.connector(l, width, height)?.let { c -> canvas.drawLine(c[0], c[1], c[2], c[3], line) }
        canvas.drawCircle(sx, sy, rs, line)
        val lens = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (photo != null && crop != null) {
            val rect = MagnifierMath.sourceRect(l, photo.width, photo.height)
            val kx = width / photo.width
            val ky = height / photo.height
            // Photo pixel p of the crop lands at T + ((left + p) × k − S) × zoom.
            val mat = Matrix().apply {
                setScale(kx * l.zoom, ky * l.zoom)
                postTranslate((rect[0] * kx - sx) * l.zoom + tx, (rect[1] * ky - sy) * l.zoom + ty)
            }
            lens.shader = BitmapShader(crop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(mat) }
        } else {
            lens.color = 0x66808080
        }
        canvas.drawCircle(tx, ty, r, lens)
        canvas.drawCircle(tx, ty, r, Paint(line).apply { strokeWidth = bw })
        canvas.restoreToCount(saved)
    }

    private fun drawOne(canvas: Canvas, width: Float, height: Float, layer: Layer, image: (String) -> Bitmap?) {
        run {
            // Paint always covers the whole output, so skip the pose transform.
            if (layer is PaintLayer) {
                drawPaintLayer(canvas, layer, width, height)
                return
            }
            if (layer is TextLayer && layer.tile) {
                drawTiledText(canvas, layer, width, height)
                return
            }
            val saved = canvas.save()
            canvas.translate(layer.cx * width, layer.cy * height)
            canvas.rotate(layer.rotation)
            val alpha = (layer.opacity * 255f).toInt()
            val half = if (layer.mask != "none") maskHalfExtent(layer, width, height, image) else null
            val feather = layer.maskFeather * (half?.let { 2f * min(it.first, it.second) } ?: 0f)
            val margin = 2f * feather + 1f
            // Content is drawn in isolation so DST_IN can cut it to the mask without touching the photo underneath.
            val maskLayer = if (half != null) {
                canvas.saveLayer(-half.first - margin, -half.second - margin, half.first + margin, half.second + margin, null)
            } else {
                -1
            }
            val inner = canvas.save()
            when (layer) {
                is TextLayer -> block(layer, width, height)?.let { b ->
                    canvas.translate(-b.width / 2f, -b.height / 2f)
                    // Group alpha so overlapping bubble/glow/shadow/stroke/fill fade together.
                    canvas.saveLayerAlpha(textBounds(layer, b), alpha)
                    drawText(canvas, layer, b)
                }
                is ImageLayer -> image(layer.source)?.let { toned(layer, erased(layer, it)) }?.let { bmp ->
                    val w = layer.scale * width
                    val h = w * bmp.height / bmp.width
                    if (layer.flipH) canvas.scale(-1f, 1f)
                    val ring = outline(layer, bmp)
                    if (ring != null) {
                        // Outline under the image, both in one group so the layer opacity fades them together.
                        val p = ring.second * w
                        canvas.saveLayerAlpha(-w / 2f - p, -h / 2f - p, w / 2f + p, h / 2f + p, alpha)
                        canvas.drawBitmap(ring.first, null, RectF(-w / 2f - p, -h / 2f - p, w / 2f + p, h / 2f + p), Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = if (ring != null) 255 else alpha }
                    canvas.drawBitmap(bmp, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), paint)
                }
                is PaintLayer -> Unit // handled above
                is ShapeLayer -> drawShape(canvas, layer, width, height)
                is MagnifierLayer -> Unit
            }
            canvas.restoreToCount(inner)
            if (half != null) {
                drawMask(canvas, layer.mask, half.first, half.second, feather, margin)
                canvas.restoreToCount(maskLayer)
            }
            canvas.restoreToCount(saved)
        }
    }

    /** Half size (px) of the layer's own box in its rotated frame; null when a mask does not apply. */
    private fun maskHalfExtent(layer: Layer, width: Float, height: Float, image: (String) -> Bitmap?): Pair<Float, Float>? = when (layer) {
        is TextLayer -> if (layer.tile) null else block(layer, width, height)?.let { it.halfW to it.halfH }
        is ImageLayer -> image(layer.source)?.let { bmp ->
            val w = layer.scale * width
            (w / 2f) to (w * bmp.height / bmp.width / 2f)
        }
        is ShapeLayer -> {
            val w = layer.scale * width
            (w / 2f) to (w / layer.aspect / 2f)
        }
        is PaintLayer, is MagnifierLayer -> null
    }

    /**
     * Cuts the isolated layer to its mask. DST_IN only touches pixels under what is drawn, so the mask is a
     * bitmap covering the whole saveLayer area (transparent outside the shape) rather than a bare path.
     */
    private fun drawMask(canvas: Canvas, mask: String, hw: Float, hh: Float, feather: Float, margin: Float) {
        val o = LayerMask.outline(mask) ?: return
        val fullW = 2f * (hw + margin)
        val fullH = 2f * (hh + margin)
        if (!(fullW > 0f && fullH > 0f)) return
        // Rendered at most MASK_MAX px and scaled up: an export-size layer would otherwise need a huge bitmap.
        val k = min(1f, MASK_MAX / max(fullW, fullH))
        val bw = max(1, ceil(fullW * k).toInt())
        val bh = max(1, ceil(fullH * k).toInt())
        val key = "$mask|$bw|$bh|${(hw * k).toInt()}|${(hh * k).toInt()}|${(feather * k * 4f).toInt()}"
        val bmp = synchronized(maskCache) {
            maskCache.getOrPut(key) {
                // ARGB, not ALPHA_8: the software canvas (export, thumbnails) ignored DST_IN for an A8 bitmap.
                val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.BLACK
                    if (feather > 0f) maskFilter = BlurMaskFilter(feather * k, BlurMaskFilter.Blur.NORMAL)
                }
                val path = Path()
                for (i in 0 until o.size / 2) {
                    val x = (o[i * 2] * 2f * hw + hw + margin) * k
                    val y = (o[i * 2 + 1] * 2f * hh + hh + margin) * k
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                Canvas(b).drawPath(path, paint)
                b
            }
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        canvas.drawBitmap(bmp, null, RectF(-hw - margin, -hh - margin, hw + margin, hh + margin), paint)
    }

    fun measure(layer: Layer, width: Float, height: Float, image: (String) -> Bitmap?): LayerMath.Extent {
        val l = LayerMath.clamp(layer)
        val fallback = LayerMath.Extent(l.scale * 0.5f, l.scale * 0.5f * width / height)
        return when (l) {
            is TextLayer -> block(l, width, height)?.let { b ->
                LayerMath.Extent(b.halfW / width, b.halfH / height)
            } ?: fallback
            is ImageLayer -> image(l.source)?.let { bmp ->
                val w = l.scale * width
                LayerMath.Extent(w / 2f / width, w * bmp.height / bmp.width / 2f / height)
            } ?: fallback
            is PaintLayer -> LayerMath.Extent(0.5f, 0.5f)
            is MagnifierLayer -> min(width, height).let { short -> LayerMath.Extent(l.scale * short / width, l.scale * short / height) }
            // A line is nearly flat, so keep a minimum touch height.
            is ShapeLayer -> LayerMath.Extent(
                l.scale * 0.5f,
                max(l.scale * 0.5f / l.aspect * width / height, if (l.shape == "line") 0.02f else 0f),
            )
        }
    }
}
