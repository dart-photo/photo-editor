package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import app.lumen.editor.model.FrameState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Puts the finished image on its canvas (padding, background, rounded corners, shadow). Never touches the input bitmap. */
object FrameRenderer {
    private const val BLUR_LONG_SIDE = 64
    private const val BLUR_DIM = 0x26000000    // 15% black
    private const val EDGE_LONG_SIDE = 128
    private const val EDGE_STRIP_PX = 2
    private const val MAX_MIRROR_TILES = 64    // per axis; beyond it the flat colour underneath shows, to bound draw calls
    private const val SHADOW_COLOR = 0x59000000    // 35% black

    fun apply(image: Bitmap, frame: FrameState): Bitmap {
        if (!frame.active) return image
        val f = FrameMath.clamp(frame)
        val lay = FrameMath.layout(image.width, image.height, f)
        val out = Bitmap.createBitmap(lay.canvasW, lay.canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        drawBackground(canvas, paint, image, f, lay)
        val marks = FrameDecor.marks(f.style, lay, f.color)
        drawMarks(canvas, marks.filter { it.under })

        val dest = RectF(lay.left.toFloat(), lay.top.toFloat(), (lay.left + lay.imageW).toFloat(), (lay.top + lay.imageH).toFloat())
        val radius = f.cornerRadius * min(lay.imageW, lay.imageH)
        if (f.shadow) {
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = SHADOW_COLOR
                maskFilter = BlurMaskFilter(max(1f, min(lay.canvasW, lay.canvasH) * 0.015f), BlurMaskFilter.Blur.NORMAL)
            }
            val offset = min(lay.canvasW, lay.canvasH) * 0.015f
            val r = RectF(dest).apply { offset(0f, offset) }
            canvas.drawRoundRect(r, radius, radius, shadow)
        }
        if (radius > 0.5f) {
            // A SRC_IN layer gives anti-aliased rounded edges, which clipPath does not on a software canvas.
            val sc = canvas.saveLayer(dest, null)
            canvas.drawRoundRect(dest, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG))
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
            canvas.drawBitmap(image, null, dest, p)
            canvas.restoreToCount(sc)
        } else {
            canvas.drawBitmap(image, null, dest, paint)
        }
        drawMarks(canvas, marks.filter { !it.under })
        return out
    }

    /** Decorative frame marks (13 D7) as anti-aliased paths, circles and stroked lines. */
    private fun drawMarks(canvas: Canvas, marks: List<FrameDecor.Mark>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (m in marks) {
            p.color = m.color.toInt()
            when (m.kind) {
                FrameDecor.Kind.CIRCLE -> {
                    p.style = Paint.Style.FILL
                    canvas.drawCircle(m.pts[0], m.pts[1], m.pts[2], p)
                }
                FrameDecor.Kind.POLY, FrameDecor.Kind.LINE -> {
                    val path = Path()
                    for (i in 0 until m.pts.size / 2) if (i == 0) path.moveTo(m.pts[0], m.pts[1]) else path.lineTo(m.pts[i * 2], m.pts[i * 2 + 1])
                    if (m.kind == FrameDecor.Kind.POLY) {
                        path.close()
                        p.style = Paint.Style.FILL
                    } else {
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = m.stroke
                        p.strokeCap = Paint.Cap.ROUND
                        p.strokeJoin = Paint.Join.ROUND
                    }
                    canvas.drawPath(path, p)
                }
            }
        }
    }

    private fun drawBackground(canvas: Canvas, paint: Paint, image: Bitmap, f: FrameState, lay: FrameMath.Layout) {
        val w = lay.canvasW.toFloat()
        val h = lay.canvasH.toFloat()
        when (f.background) {
            "gradient" -> {
                paint.shader = LinearGradient(0f, 0f, 0f, h, f.color.toInt(), f.color2.toInt(), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, paint)
                paint.shader = null
            }
            "blur" -> {
                // Halve repeatedly so the tiny copy is not aliased, then enlarge in two x4 steps: a software-only blur.
                var cur = image
                while (max(cur.width, cur.height) > BLUR_LONG_SIDE * 2) {
                    val next = Bitmap.createScaledBitmap(cur, max(1, cur.width / 2), max(1, cur.height / 2), true)
                    if (cur !== image) cur.recycle()
                    cur = next
                }
                val k = BLUR_LONG_SIDE.toFloat() / max(image.width, image.height).coerceAtLeast(1)
                val small = Bitmap.createScaledBitmap(cur, max(1, (image.width * k).toInt()), max(1, (image.height * k).toInt()), true)
                val mid = Bitmap.createScaledBitmap(small, small.width * 4, small.height * 4, true)
                val tiny = Bitmap.createScaledBitmap(mid, mid.width * 4, mid.height * 4, true)
                val scale = max(w / tiny.width, h / tiny.height)
                val dw = tiny.width * scale
                val dh = tiny.height * scale
                canvas.drawBitmap(tiny, null, RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), paint)
                canvas.drawColor(BLUR_DIM)
                // Never recycle the input; the intermediates are ours.
                for (b in listOf(cur, small, mid, tiny)) if (b !== image && !b.isRecycled) b.recycle()
            }
            "mirror" -> drawMirror(canvas, paint, image, f, lay)
            "edge" -> drawEdge(canvas, paint, image, w, h, lay)
            else -> canvas.drawColor(f.color.toInt())
        }
    }

    /** Tiles the photo outward with alternating flips; the canvas does the flipping so no extra bitmap is allocated. */
    private fun drawMirror(canvas: Canvas, paint: Paint, image: Bitmap, f: FrameState, lay: FrameMath.Layout) {
        canvas.drawColor(f.color.toInt())
        val iw = lay.imageW
        val ih = lay.imageH
        val dest = RectF(lay.left.toFloat(), lay.top.toFloat(), (lay.left + iw).toFloat(), (lay.top + ih).toFloat())
        val minI = max(floor(-lay.left.toDouble() / iw).toInt(), -MAX_MIRROR_TILES)
        val maxI = min(ceil((lay.canvasW - lay.left).toDouble() / iw).toInt(), MAX_MIRROR_TILES)
        val minJ = max(floor(-lay.top.toDouble() / ih).toInt(), -MAX_MIRROR_TILES)
        val maxJ = min(ceil((lay.canvasH - lay.top).toDouble() / ih).toInt(), MAX_MIRROR_TILES)
        for (j in minJ until maxJ) for (i in minI until maxI) {
            val sc = canvas.save()
            // Tile (i, j) is the photo shifted by whole sizes; odd tiles are flipped about their own centre.
            canvas.translate(i * iw.toFloat(), j * ih.toFloat())
            canvas.scale(if (i % 2 != 0) -1f else 1f, if (j % 2 != 0) -1f else 1f, dest.centerX(), dest.centerY())
            canvas.drawBitmap(image, null, dest, paint)
            canvas.restoreToCount(sc)
        }
    }

    /** Stretches the outermost pixels outward on a small bitmap, blurs it by down/up scaling, then draws it full size. */
    private fun drawEdge(canvas: Canvas, paint: Paint, image: Bitmap, w: Float, h: Float, lay: FrameMath.Layout) {
        var cur = image
        while (max(cur.width, cur.height) > EDGE_LONG_SIDE * 2) {
            val next = Bitmap.createScaledBitmap(cur, max(1, cur.width / 2), max(1, cur.height / 2), true)
            if (cur !== image) cur.recycle()
            cur = next
        }
        val k = EDGE_LONG_SIDE.toFloat() / max(lay.canvasW, lay.canvasH).coerceAtLeast(1)
        val sw = max(1, (lay.canvasW * k).toInt())
        val sh = max(1, (lay.canvasH * k).toInt())
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val sc = Canvas(small)
        val l = lay.left * k
        val t = lay.top * k
        val r = (lay.left + lay.imageW) * k
        val b = (lay.top + lay.imageH) * k
        val cw = cur.width
        val ch = cur.height
        val tx = min(EDGE_STRIP_PX, cw)
        val ty = min(EDGE_STRIP_PX, ch)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun strip(src: Rect, dst: RectF) { if (dst.width() > 0f && dst.height() > 0f) sc.drawBitmap(cur, src, dst, p) }
        strip(Rect(0, 0, cw, ch), RectF(l, t, r, b))
        strip(Rect(0, 0, tx, ch), RectF(0f, t, l, b))
        strip(Rect(cw - tx, 0, cw, ch), RectF(r, t, sw.toFloat(), b))
        strip(Rect(0, 0, cw, ty), RectF(l, 0f, r, t))
        strip(Rect(0, ch - ty, cw, ch), RectF(l, b, r, sh.toFloat()))
        strip(Rect(0, 0, tx, ty), RectF(0f, 0f, l, t))
        strip(Rect(cw - tx, 0, cw, ty), RectF(r, 0f, sw.toFloat(), t))
        strip(Rect(0, ch - ty, tx, ch), RectF(0f, b, l, sh.toFloat()))
        strip(Rect(cw - tx, ch - ty, cw, ch), RectF(r, b, sw.toFloat(), sh.toFloat()))
        val quarter = Bitmap.createScaledBitmap(small, max(1, sw / 4), max(1, sh / 4), true)
        val mid = Bitmap.createScaledBitmap(quarter, quarter.width * 2, quarter.height * 2, true)
        val big = Bitmap.createScaledBitmap(mid, mid.width * 2, mid.height * 2, true)
        canvas.drawBitmap(big, null, RectF(0f, 0f, w, h), paint)
        // Never recycle the input; the intermediates are ours.
        for (bm in listOf(cur, small, quarter, mid, big)) if (bm !== image && !bm.isRecycled) bm.recycle()
    }
}
