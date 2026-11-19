package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import app.lumen.editor.model.FrameState
import kotlin.math.max
import kotlin.math.min

/** Puts the finished image on its canvas (padding, background, rounded corners, shadow). Never touches the input bitmap. */
object FrameRenderer {
    private const val BLUR_LONG_SIDE = 64
    private const val BLUR_DIM = 0x26000000    // 15% black
    private const val SHADOW_COLOR = 0x59000000    // 35% black

    fun apply(image: Bitmap, frame: FrameState): Bitmap {
        if (!frame.active) return image
        val f = FrameMath.clamp(frame)
        val lay = FrameMath.layout(image.width, image.height, f)
        val out = Bitmap.createBitmap(lay.canvasW, lay.canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        drawBackground(canvas, paint, image, f, lay)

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
        return out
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
            else -> canvas.drawColor(f.color.toInt())
        }
    }
}
