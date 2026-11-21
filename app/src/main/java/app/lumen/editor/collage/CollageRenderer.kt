package app.lumen.editor.collage

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.withClip
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageMode
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.MemeCaption
import app.lumen.editor.model.PosterCell
import app.lumen.editor.model.PosterRect
import app.lumen.editor.model.PosterShape
import kotlin.math.max
import kotlin.math.min

/**
 * Draws a collage onto an android.graphics.Canvas. Used for the on-screen preview
 * (via Compose's native canvas) and for export, so both always match.
 */
object CollageRenderer {

    private const val EDGE = 1e-3f

    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val selectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bgPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // One-entry cache: the preview redraws every frame and the tiny blur source never changes between them.
    @Volatile private var blurCache: Pair<Bitmap, Bitmap>? = null    // source to tiny; one object so export and preview threads never see a mismatched pair

    private const val BLUR_LONG_SIDE = 64
    private const val BLUR_DIM = 0x26000000    // 15% black

    /** Draws the solid / gradient / blurred-photo background across the canvas. */
    private fun drawBackground(canvas: Canvas, width: Float, height: Float, state: CollageState, bitmaps: List<Bitmap?>) {
        when (state.backgroundKind) {
            "gradient" -> {
                val l = CollageBackground.gradientLine(state.gradientAngle)
                bgPaint.shader = LinearGradient(l[0] * width, l[1] * height, l[2] * width, l[3] * height, state.background.toInt(), state.background2.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width, height, bgPaint)
                bgPaint.shader = null
                return
            }
            "blur" -> {
                // Fall back to any decoded photo so the canvas is never left empty while previews load.
                val src = bitmaps.getOrNull(state.blurSlot) ?: bitmaps.firstOrNull { it != null }
                if (src != null) {
                    // Downscale to a tiny bitmap and stretch it back: a software-only blur that works on API 29 and when exporting.
                    val tiny = blurCache?.takeIf { it.first === src }?.second ?: run {
                        val k = BLUR_LONG_SIDE.toFloat() / max(src.width, src.height).coerceAtLeast(1)
                        // Halve repeatedly (a box filter each time) so the tiny image is not aliased, then
                        // enlarge it in software: one bilinear stretch from 64 px shows visible steps.
                        var cur: Bitmap = src
                        while (max(cur.width, cur.height) > BLUR_LONG_SIDE * 2) {
                            cur = Bitmap.createScaledBitmap(cur, (cur.width / 2).coerceAtLeast(1), (cur.height / 2).coerceAtLeast(1), true)
                        }
                        val small = Bitmap.createScaledBitmap(cur, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
                        val mid = Bitmap.createScaledBitmap(small, small.width * 4, small.height * 4, true)
                        Bitmap.createScaledBitmap(mid, mid.width * 4, mid.height * 4, true)
                            .also { blurCache = src to it }
                    }
                    val scale = max(width / tiny.width, height / tiny.height)
                    val w = tiny.width * scale
                    val h = tiny.height * scale
                    canvas.drawBitmap(tiny, null, RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f), bgPaint)
                    canvas.drawColor(BLUR_DIM)
                    return
                }
            }
        }
        canvas.drawColor(state.background.toInt())
    }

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

    /** Polygon cells in canvas pixels (slot, x0,y0,x1,y1...), or null when the grid uses the split tree. */
    fun polyCells(state: CollageState, width: Float, height: Float): List<Pair<Int, FloatArray>>? {
        val poly = state.poly?.takeIf { state.mode == CollageMode.Grid } ?: return null
        val aspect = if (height > 0f) width / height else 1f
        return poly.cells.indices.map { i ->
            val p = PolyLayouts.cellPolygon(poly, i, aspect, state.spacing)
            i to FloatArray(p.size) { k -> if (k % 2 == 0) p[k] * width else p[k] * height }
        }
    }

    /** Slot of the topmost cell containing the point, skipping [exclude]; follows polygons when the grid has them. */
    fun slotAt(state: CollageState, bitmaps: List<Bitmap?>, width: Float, height: Float, x: Float, y: Float, exclude: Int? = null): Int? {
        val polys = polyCells(state, width, height)
        if (polys != null) return polys.firstOrNull { (i, p) -> i != exclude && PolyLayouts.contains(p, x, y) }?.first
        return slotRects(state, bitmaps, width, height).firstOrNull { (i, r) -> i != exclude && r.contains(x, y) }?.first
    }

    /** Polygon outline as a Path, with corners rounded by [radius] when positive. */
    fun polyPath(p: FloatArray, radius: Float): Path {
        val raw = Path()
        if (p.size >= 6) {
            raw.moveTo(p[0], p[1])
            for (i in 1 until p.size / 2) raw.lineTo(p[i * 2], p[i * 2 + 1])
            raw.close()
        }
        if (radius <= 0f) return raw
        // A CornerPathEffect paint can only be applied by filling, so bake it into a new path that clipPath accepts.
        val out = Path()
        Paint().apply { pathEffect = CornerPathEffect(radius) }.getFillPath(raw, out)
        return out
    }

    /** Image size after the slot's quarter turns, i.e. what the cell actually shows. */
    fun orientedSize(bitmap: Bitmap, image: CellImage?): Pair<Int, Int> =
        if ((image?.quarterTurns ?: 0) % 2 != 0) bitmap.height to bitmap.width else bitmap.width to bitmap.height

    /** Stitch geometry for [state] with [crossSide] as the shared width (vertical) or height (horizontal). */
    fun stitchLayout(state: CollageState, sizes: List<Pair<Int, Int>>, crossSide: Int): StitchLayout.Result =
        StitchLayout.compute(
            sizes, state.mode == CollageMode.StitchVertical, crossSide, (state.spacing * crossSide).toInt(), state.subtitleBand,
            // Stale crops (photo added, removed or replaced) are ignored until they are recomputed.
            crops = if (state.shotTrim && state.shotCrops.size == state.images.size) state.shotCrops else emptyList(),
        )

    /** Per-slot oriented sizes; slots without a bitmap count as squares. */
    fun slotSizes(state: CollageState, bitmaps: List<Bitmap?>): List<Pair<Int, Int>> =
        state.images.indices.map { i -> bitmaps.getOrNull(i)?.let { orientedSize(it, state.images[i]) } ?: (1000 to 1000) }

    /** Width / height of the stitched strip, used to size the preview. */
    fun stitchAspect(state: CollageState, bitmaps: List<Bitmap?>): Float {
        val r = stitchLayout(state, slotSizes(state, bitmaps), 1000)
        return if (r.width > 0 && r.height > 0) r.width.toFloat() / r.height else 1f
    }

    /** Width / height of one photo as shown (after its quarter turns); squares when not decoded yet. */
    fun aspectOf(state: CollageState, bitmaps: List<Bitmap?>, i: Int): Float =
        bitmaps.getOrNull(i)?.let { orientedSize(it, state.images[i]).let { (w, h) -> w.toFloat() / h } } ?: 1f

    /** Free-mode photo rectangle, in canvas pixels, before its tilt is applied. */
    fun freeRect(state: CollageState, i: Int, aspect: Float, width: Float, height: Float): RectF {
        val img = FreeLayout.clamp(state.images[i])
        val w = img.size * width
        val h = w / (if (aspect > 0f) aspect else 1f)
        val cx = img.cx * width
        val cy = img.cy * height
        return RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
    }

    private fun drawFree(canvas: Canvas, width: Float, height: Float, state: CollageState, bitmaps: List<Bitmap?>, selected: Int?) {
        val side = min(width, height)
        val border = state.freeBorder.coerceIn(0f, 0.05f) * side
        borderPaint.color = 0xFFFFFFFF.toInt()
        if (state.freeShadow) borderPaint.setShadowLayer(max(2f, side * 0.015f), 0f, side * 0.006f, 0x66000000) else borderPaint.clearShadowLayer()
        for (i in state.images.indices) {
            val bitmap = bitmaps.getOrNull(i) ?: continue
            val img = FreeLayout.clamp(state.images[i])
            val rect = freeRect(state, i, aspectOf(state, bitmaps, i), width, height)
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            canvas.save()
            canvas.rotate(img.rotation, rect.centerX(), rect.centerY())
            canvas.drawRect(RectF(rect.left - border, rect.top - border, rect.right + border, rect.bottom + border), borderPaint)
            drawOriented(canvas, bitmap, rect, img)
            if (i == selected) {
                selectPaint.color = 0xFFF4B860.toInt()
                selectPaint.strokeWidth = max(3f, side * 0.006f)
                canvas.drawRect(RectF(rect.left - border, rect.top - border, rect.right + border, rect.bottom + border), selectPaint)
            }
            canvas.restore()
        }
    }

    /** Cell rectangles in canvas pixels for either mode, for hit-testing and highlights. */
    fun slotRects(state: CollageState, bitmaps: List<Bitmap?>, width: Float, height: Float): List<Pair<Int, RectF>> {
        if (state.mode == CollageMode.Grid) {
            polyCells(state, width, height)?.let { cells -> return cells.map { (i, p) -> PolyLayouts.bounds(p).let { b -> i to RectF(b[0], b[1], b[2], b[3]) } } }
            return cellRects(state, width, height)
        }
        if (state.mode == CollageMode.Free) return state.images.indices.map { i -> i to freeRect(state, i, aspectOf(state, bitmaps, i), width, height) }
        if (state.mode == CollageMode.Meme) return memeCells(state, width, height)
        if (state.mode == CollageMode.Poster) return posterCells(state, width, height)
        val vertical = state.mode == CollageMode.StitchVertical
        val r = stitchLayout(state, slotSizes(state, bitmaps), (if (vertical) width else height).toInt().coerceAtLeast(1))
        if (r.width <= 0 || r.height <= 0) return emptyList()
        val sx = width / r.width
        val sy = height / r.height
        return r.cells.mapIndexed { i, c -> i to RectF(c.left * sx, c.top * sy, c.right * sx, c.bottom * sy) }
    }

    fun draw(canvas: Canvas, width: Float, height: Float, rawState: CollageState, bitmaps: List<Bitmap?>, selected: Int? = null) {
        val state = CollageBackground.clamp(rawState)
        // Compose's Canvas does not clip to its bounds, so drawColor would flood the whole window.
        val outer = canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        if (state.mode == CollageMode.Meme) {
            drawMeme(canvas, width, height, state, bitmaps, selected)
            canvas.restoreToCount(outer)
            return
        }
        if (state.mode == CollageMode.Poster) {
            drawPoster(canvas, width, height, state, bitmaps, selected)
            canvas.restoreToCount(outer)
            return
        }
        drawBackground(canvas, width, height, state, bitmaps)
        if (state.mode == CollageMode.Free) {
            drawFree(canvas, width, height, state, bitmaps, selected)
            canvas.restoreToCount(outer)
            return
        }
        val radius = state.cornerRadius * min(width, height)
        val polys = polyCells(state, width, height)
        if (polys != null) {
            drawPolyCells(canvas, polys, radius, state, bitmaps, selected, min(width, height))
            canvas.restoreToCount(outer)
            return
        }
        val stitch = state.mode != CollageMode.Grid
        val rects: List<Pair<Int, RectF>>
        var tops: List<Float> = emptyList()
        var bottoms: List<Float> = emptyList()
        if (stitch) {
            val vertical = state.mode == CollageMode.StitchVertical
            val r = stitchLayout(state, slotSizes(state, bitmaps), (if (vertical) width else height).toInt().coerceAtLeast(1))
            // Decoded sizes can differ by a pixel from the planned ones, so fit the strip to the canvas.
            if (r.width > 0 && r.height > 0) canvas.scale(width / r.width, height / r.height)
            tops = r.sourceTop
            bottoms = r.sourceBottom
            rects = r.cells.mapIndexed { i, c -> i to RectF(c.left.toFloat(), c.top.toFloat(), c.right.toFloat(), c.bottom.toFloat()) }
        } else {
            rects = cellRects(state, width, height)
        }
        for ((slot, rect) in rects) {
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            val bitmap = bitmaps.getOrNull(slot)
            val image = state.images.getOrNull(slot)
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) })
            if (bitmap != null && image != null) {
                val (ow, oh) = orientedSize(bitmap, image)
                // Stitch cells already match the image aspect, so the cover fit does not crop.
                val top = tops.getOrElse(slot) { 0f }
                val bottom = bottoms.getOrElse(slot) { 1f }
                // Cropped strip (subtitle band, trimmed screenshot): draw the whole photo so its visible part lands in the cell; the clip hides the rest.
                val full = rect.height() / (bottom - top).coerceAtLeast(1e-3f)
                val shown = if (top > 0f || bottom < 1f) RectF(rect.left, rect.top - top * full, rect.right, rect.top - top * full + full) else rect
                drawOriented(canvas, bitmap, if (stitch) shown else imageRect(rect, ow, oh, image), image)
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

    private fun drawPolyCells(canvas: Canvas, polys: List<Pair<Int, FloatArray>>, radius: Float, state: CollageState, bitmaps: List<Bitmap?>, selected: Int?, side: Float) {
        for ((slot, p) in polys) {
            val b = PolyLayouts.bounds(p)
            val rect = RectF(b[0], b[1], b[2], b[3])
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            val path = polyPath(p, radius)
            val bitmap = bitmaps.getOrNull(slot)
            val image = state.images.getOrNull(slot)
            canvas.save()
            canvas.clipPath(path)
            if (bitmap != null && image != null) {
                val (ow, oh) = orientedSize(bitmap, image)
                // The photo covers the cell's bounding box, so it also covers the polygon.
                drawOriented(canvas, bitmap, imageRect(rect, ow, oh, image), image)
            } else {
                canvas.drawColor(0xFF2A2A2E.toInt())
            }
            canvas.restore()
            if (slot == selected) {
                selectPaint.color = 0xFFF4B860.toInt()
                selectPaint.strokeWidth = max(3f, side * 0.006f)
                canvas.drawPath(path, selectPaint)
            }
        }
    }

    /** Meme template for the canvas size; geometry depends on the aspect only. */
    fun memeLayout(state: CollageState, width: Float, height: Float): MemeLayout =
        MemeLayouts.compute(state.memeTemplate, if (height > 0f) width / height else 1f)

    private fun px(r: MemeRect, width: Float, height: Float) = RectF(r.left * width, r.top * height, r.right * width, r.bottom * height)

    /** Meme photo cells in canvas pixels, paired with the image slot each one shows (cells reuse photos when there are fewer). */
    fun memeCells(state: CollageState, width: Float, height: Float): List<Pair<Int, RectF>> {
        val n = state.images.size
        if (n == 0) return emptyList()
        return memeLayout(state, width, height).photos.mapIndexed { i, r -> MemeLayouts.slotFor(i, n) to px(r, width, height) }
    }

    /** Meme caption boxes in canvas pixels, in caption order. */
    fun memeBoxes(state: CollageState, width: Float, height: Float): List<RectF> =
        memeLayout(state, width, height).boxes.map { px(it.rect, width, height) }

    private fun drawMeme(canvas: Canvas, width: Float, height: Float, state: CollageState, bitmaps: List<Bitmap?>, selected: Int?) {
        val layout = memeLayout(state, width, height)
        val side = min(width, height)
        canvas.drawColor(layout.background.toInt())
        // Fresh paints: export runs on a background thread while the preview may be drawing.
        val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun drawShape(shape: app.lumen.editor.collage.MemeShape) {
            val r = px(shape.rect, width, height)
            val corner = shape.corner * side
            if (shape.fill != 0L) {
                shapePaint.style = Paint.Style.FILL
                shapePaint.color = shape.fill.toInt()
                canvas.drawRoundRect(r, corner, corner, shapePaint)
            }
            if (shape.stroke != 0L && shape.strokeWidth > 0f) {
                shapePaint.style = Paint.Style.STROKE
                shapePaint.strokeWidth = shape.strokeWidth * side
                shapePaint.color = shape.stroke.toInt()
                canvas.drawRoundRect(r, corner, corner, shapePaint)
            }
        }
        layout.shapes.filterNot { it.onTop }.forEach(::drawShape)
        for ((slot, rect) in memeCells(state, width, height)) {
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            val bitmap = bitmaps.getOrNull(slot)
            val image = state.images.getOrNull(slot)
            canvas.withClip(rect) {
                if (bitmap != null && image != null) {
                    val (ow, oh) = orientedSize(bitmap, image)
                    drawOriented(this, bitmap, imageRect(rect, ow, oh, image), image)
                } else {
                    drawColor(0xFF2A2A2E.toInt())
                }
            }
            if (slot == selected) {
                selectPaint.color = 0xFFF4B860.toInt()
                selectPaint.strokeWidth = max(3f, side * 0.006f)
                canvas.drawRect(rect, selectPaint)
            }
        }
        layout.shapes.filter { it.onTop }.forEach(::drawShape)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        layout.boxes.forEachIndexed { i, box ->
            drawCaption(canvas, textPaint, px(box.rect, width, height), state.memeCaptions.getOrNull(i) ?: MemeCaption(), box.style, side)
        }
    }

    private fun px(r: PosterRect, width: Float, height: Float) = RectF(r.l * width, r.t * height, r.r * width, r.b * height)

    /** Poster photo cells in canvas pixels with the slot each shows (cells reuse photos when there are fewer). */
    fun posterCells(state: CollageState, width: Float, height: Float): List<Pair<Int, RectF>> {
        val n = state.images.size
        val poster = state.poster ?: return emptyList()
        if (n == 0) return emptyList()
        return poster.cells.mapIndexed { i, c -> MemeLayouts.slotFor(i, n) to px(c.rect, width, height) }
    }

    /** Poster text boxes in canvas pixels, in caption order. */
    fun posterBoxes(state: CollageState, width: Float, height: Float): List<RectF> =
        state.poster?.texts?.map { px(it.rect, width, height) }.orEmpty()

    /** Clip outline of a poster cell; the arch is a rectangle with a half-circle top. */
    private fun cellPath(cell: PosterCell, r: RectF, side: Float): Path = Path().apply {
        when (cell.mask) {
            "round" -> addRoundRect(r, cell.corner * side, cell.corner * side, Path.Direction.CW)
            "ellipse" -> addOval(r, Path.Direction.CW)
            "arch" -> {
                val radius = min(r.width() / 2f, r.height())
                moveTo(r.left, r.bottom)
                lineTo(r.left, r.top + radius)
                arcTo(RectF(r.left, r.top, r.right, r.top + radius * 2f), 180f, 180f, false)
                lineTo(r.right, r.bottom)
                close()
            }
            else -> addRect(r, Path.Direction.CW)
        }
    }

    private fun drawShape(canvas: Canvas, paint: Paint, shape: PosterShape, width: Float, height: Float, side: Float) {
        val r = px(shape.rect, width, height)
        val corner = shape.corner * side
        for (stroke in listOf(false, true)) {
            val color = if (stroke) shape.stroke else shape.fill
            if (color == 0L || (stroke && shape.strokeWidth <= 0f)) continue
            if (shape.kind == "line" && !stroke) continue
            paint.style = if (stroke) Paint.Style.STROKE else Paint.Style.FILL
            paint.strokeWidth = shape.strokeWidth * side
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = color.toInt()
            when (shape.kind) {
                "ellipse" -> canvas.drawOval(r, paint)
                "line" -> canvas.drawLine(r.left, r.top, r.right, r.bottom, paint)
                else -> canvas.drawRoundRect(r, corner, corner, paint)
            }
        }
    }

    private fun drawPoster(canvas: Canvas, width: Float, height: Float, state: CollageState, bitmaps: List<Bitmap?>, selected: Int?) {
        val poster = state.poster ?: run { canvas.drawColor(0xFF2A2A2E.toInt()); return }
        val side = min(width, height)
        // Fresh paints: export runs on a background thread while the preview may be drawing.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (poster.background2 != 0L) {
            paint.shader = LinearGradient(0f, 0f, 0f, height, poster.background.toInt(), poster.background2.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width, height, paint)
            paint.shader = null
        } else {
            canvas.drawColor(poster.background.toInt())
        }
        poster.shapes.forEach { drawShape(canvas, paint, it, width, height, side) }
        val n = state.images.size
        poster.cells.forEachIndexed { i, cell ->
            val rect = px(cell.rect, width, height)
            if (rect.width() <= 0f || rect.height() <= 0f) return@forEachIndexed
            val slot = if (n > 0) MemeLayouts.slotFor(i, n) else -1
            val bitmap = bitmaps.getOrNull(slot)
            val image = state.images.getOrNull(slot)
            val path = cellPath(cell, rect, side)
            canvas.withClip(path) {
                if (bitmap != null && image != null) {
                    val (ow, oh) = orientedSize(bitmap, image)
                    drawOriented(this, bitmap, imageRect(rect, ow, oh, image), image)
                } else {
                    drawColor(0xFF2A2A2E.toInt())
                }
            }
            if (cell.stroke != 0L && cell.strokeWidth > 0f) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = cell.strokeWidth * side
                paint.color = cell.stroke.toInt()
                canvas.drawPath(path, paint)
            }
            if (slot == selected) {
                selectPaint.color = 0xFFF4B860.toInt()
                selectPaint.strokeWidth = max(3f, side * 0.006f)
                canvas.drawPath(path, selectPaint)
            }
        }
        poster.overShapes.forEach { drawShape(canvas, paint, it, width, height, side) }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        poster.texts.forEachIndexed { i, t ->
            drawCaption(canvas, textPaint, px(t.rect, width, height), state.posterCaptions.getOrNull(i) ?: MemeCaption(t.text), PosterTemplates.style(t), side)
        }
    }

    private const val OUTLINE = 0.16f    // outline width / font size

    /** Auto-fits and draws one caption: outline stroke first, fill on top, so the outline never covers the letters. */
    private fun drawCaption(canvas: Canvas, paint: Paint, box: RectF, caption: MemeCaption, style: MemeStyle, side: Float) {
        val text = MemeLayouts.displayText(caption.text, style)
        if (text.isBlank() || box.width() <= 0f || box.height() <= 0f) return
        val look = MemeLayouts.resolve(caption, style)
        paint.typeface = when {
            style.serif -> Typeface.create(Typeface.SERIF, if (style.bold) Typeface.BOLD else Typeface.NORMAL)
            style.bold -> Typeface.DEFAULT_BOLD
            else -> Typeface.DEFAULT
        }
        paint.textAlign = Paint.Align.LEFT
        paint.style = Paint.Style.FILL
        val outline = if (look.outline) OUTLINE else 0f
        paint.textSize = 100f
        val fm100 = paint.fontMetrics
        // Line pitch from the font's own ascent and descent, which leaves room for stacked Vietnamese accents.
        val lineHeight = (fm100.descent - fm100.ascent) / 100f + outline
        val measure = { s: String, size: Float -> paint.textSize = size; paint.measureText(s) + size * outline }
        val fit = MemeText.fit(text, box.width(), box.height(), look.maxSize * side, side * 0.012f, lineHeight, measure)
        paint.textSize = fit.size
        val ascent = paint.fontMetrics.ascent
        val pitch = fit.size * lineHeight
        val top = box.top + (box.height() - pitch * fit.lines.size) * style.vAlign.coerceIn(0f, 1f) + fit.size * outline / 2f
        val passes = if (look.outline) listOf(true, false) else listOf(false)
        for (stroke in passes) {
            if (stroke) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = fit.size * outline
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = style.outlineColor.toInt()
            } else {
                paint.style = Paint.Style.FILL
                paint.color = look.color.toInt()
            }
            fit.lines.forEachIndexed { li, line ->
                val w = paint.measureText(line)
                val x = if (style.align == MemeAlign.Center) box.centerX() - w / 2f else box.left + fit.size * outline / 2f
                canvas.drawText(line, x, top + li * pitch - ascent, paint)
            }
        }
    }

    /** Draws [bitmap] so that, after the slot's turns and flip, it fills [shown]. */
    private fun drawOriented(canvas: Canvas, bitmap: Bitmap, shown: RectF, image: CellImage) {
        val turns = ((image.quarterTurns % 4) + 4) % 4
        if (turns == 0 && !image.flipH) {
            canvas.drawBitmap(bitmap, null, shown, imagePaint)
            return
        }
        canvas.save()
        canvas.translate(shown.centerX(), shown.centerY())
        canvas.rotate(turns * 90f)
        if (image.flipH) canvas.scale(-1f, 1f)
        // With odd turns the bitmap's width runs along the shown rect's height.
        val dw = if (turns % 2 != 0) shown.height() else shown.width()
        val dh = if (turns % 2 != 0) shown.width() else shown.height()
        canvas.drawBitmap(bitmap, null, RectF(-dw / 2f, -dh / 2f, dw / 2f, dh / 2f), imagePaint)
        canvas.restore()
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
