package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import app.lumen.editor.engine.LabMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/** DDColor tiny (pack "color", 13 A5): predicts an ab map for a photo; [apply] recombines it with any resolution's L. */
object Colorizer {
    const val MODEL = "ddcolor_tiny_int8w.onnx"
    const val SIDE = 512
    private const val BAND = 256

    /** The 512 × 512 ab map of [photo] (R = a + 128, G = b + 128), ready for PatchStore. */
    suspend fun abMap(runner: ModelRunner, photo: Bitmap): Bitmap {
        val tensor = withContext(Dispatchers.Default) {
            val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
            val small = Bitmap.createScaledBitmap(src, SIDE, SIDE, true)
            val px = IntArray(SIDE * SIDE).also { small.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
            if (small !== src) small.recycle()
            if (src !== photo) src.recycle()
            LabMath.greyTensor(px, SIDE, SIDE)
        }
        val (ab, _) = runner.runFirst(MODEL, tensor, longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong()))
        require(ab.size >= 2 * SIDE * SIDE) { "unexpected DDColor output" }
        return withContext(Dispatchers.Default) {
            Bitmap.createBitmap(LabMath.encodeAb(ab, SIDE, SIDE), SIDE, SIDE, Bitmap.Config.ARGB_8888)
        }
    }

    /** A colourised copy of [photo] ([map] = [abMap] output) at [strength]; band by band so a 12 MP export stays light. */
    fun apply(photo: Bitmap, map: Bitmap, strength: Float): Bitmap {
        val out = photo.copy(Bitmap.Config.ARGB_8888, true) ?: return photo
        val mw = map.width
        val mh = map.height
        val mpx = IntArray(mw * mh).also { map.getPixels(it, 0, mw, 0, 0, mw, mh) }
        val w = out.width
        val h = out.height
        val band = IntArray(w * min(BAND, h))
        var y0 = 0
        while (y0 < h) {
            val rows = min(BAND, h - y0)
            out.getPixels(band, 0, w, 0, y0, w, rows)
            LabMath.colorize(band, w, rows, mpx, mw, mh, strength, y0 = y0, fullH = h)
            out.setPixels(band, 0, w, 0, y0, w, rows)
            y0 += rows
        }
        return out
    }
}
