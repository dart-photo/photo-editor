package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import app.lumen.editor.model.CutoutState
import kotlin.math.max

/**
 * "Nền: Ảnh" (06 §6.4 đổi nền bằng ảnh): the cutout renders its background transparent, then another photo is drawn
 * underneath. The plate covers the whole output (no empty borders), can be zoomed 1..4× and moved within what the zoom
 * leaves room for.
 */
object BackgroundPlate {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 4f

    /**
     * Where the plate ([pw] × [ph]) goes on an output of [ow] × [oh]: (left, top, right, bottom) in output pixels.
     * Cover fit times [scale]; [x], [y] in −1..1 slide it across the overflow (0 = centred, −1 = left/top edge shown).
     */
    fun placement(pw: Int, ph: Int, ow: Int, oh: Int, scale: Float, x: Float, y: Float): FloatArray {
        if (pw <= 0 || ph <= 0 || ow <= 0 || oh <= 0) return floatArrayOf(0f, 0f, ow.toFloat(), oh.toFloat())
        val s = max(ow.toFloat() / pw, oh.toFloat() / ph) * scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val w = pw * s
        val h = ph * s
        // Overflow beyond the output on each axis; x/y move the plate within it.
        val left = (ow - w) / 2f + (w - ow) / 2f * -x.coerceIn(-1f, 1f)
        val top = (oh - h) / 2f + (h - oh) / 2f * -y.coerceIn(-1f, 1f)
        return floatArrayOf(left, top, left + w, top + h)
    }

    /** True when [c] asks for a photo background that can be drawn. */
    fun active(c: CutoutState, hasMask: Boolean): Boolean = hasMask && c.background == "image" && c.bgImage != null

    /** [rendered] (transparent where the background was) over [plate]; a new opaque bitmap of the same size. */
    fun underlay(rendered: Bitmap, plate: Bitmap, c: CutoutState): Bitmap {
        val out = Bitmap.createBitmap(rendered.width, rendered.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = placement(plate.width, plate.height, out.width, out.height, c.bgScale, c.bgX, c.bgY)
        canvas.drawBitmap(plate, null, RectF(r[0], r[1], r[2], r[3]), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawBitmap(rendered, 0f, 0f, null)
        return out
    }
}
