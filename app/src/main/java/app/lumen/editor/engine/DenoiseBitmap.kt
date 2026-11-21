package app.lumen.editor.engine

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import kotlin.math.min

/**
 * Runs [DenoiseMath] over a Bitmap tile by tile, so a 12 MP export never holds more than two bitmaps plus one tile of
 * floats. Returns [src] itself when [level] is off; otherwise a new ARGB_8888 bitmap (the caller owns both).
 */
object DenoiseBitmap {
    private const val TILE = 512

    fun apply(src: Bitmap, level: Int): Bitmap {
        val l = DenoiseMath.level(level) ?: return src
        // getPixels fails on hardware bitmaps; copy those.
        val input = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
        val w = input.width
        val h = input.height
        val short = min(w, h)
        val out = createBitmap(w, h)
        for (t in DenoiseMath.tiles(w, h, TILE, DenoiseMath.margin(l, short))) {
            val tw = t.ex1 - t.ex0
            val th = t.ey1 - t.ey0
            val sub = IntArray(tw * th)
            input.getPixels(sub, 0, tw, t.ex0, t.ey0, tw, th)
            val res = DenoiseMath.filter(sub, tw, th, level, short)
            // Write only the core: offset into the result is (y0 - ey0) rows, (x0 - ex0) columns.
            out.setPixels(res, (t.y0 - t.ey0) * tw + (t.x0 - t.ex0), tw, t.x0, t.y0, t.x1 - t.x0, t.y1 - t.y0)
        }
        if (input !== src) input.recycle()
        return out
    }
}
