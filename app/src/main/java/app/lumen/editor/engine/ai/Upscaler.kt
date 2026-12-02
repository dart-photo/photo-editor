package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import kotlinx.coroutines.ensureActive

/** AI super-resolution with Real-ESRGAN General x4v3 (bundled realesrgan_x4v3.onnx, BSD-3-Clause; see MODELS.md). */
object Upscaler {
    const val MODEL = "realesrgan_x4v3.onnx"

    /** Largest output long side: the result and its pixel array must fit a phone's memory. */
    const val MAX_OUTPUT_SIDE = 4096

    /** Model passes needed for a [w] × [h] photo: the work an export with super-resolution has to do. */
    fun tileCount(w: Int, h: Int): Int = UpscaleMath.origins(w).size * UpscaleMath.origins(h).size

    /** [photo] upscaled by [factor] (2 or 4); [onProgress] gets 0..1 after each tile. Never recycles [photo]. Cancellable between tiles. */
    suspend fun upscale(runner: ModelRunner, photo: Bitmap, factor: Int, onProgress: (Float) -> Unit = {}): Bitmap {
        require(factor == 2 || factor == 4) { "factor must be 2 or 4" }
        val w = photo.width
        val h = photo.height
        val src = IntArray(w * h)
        val readable = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
        try {
            readable.getPixels(src, 0, w, 0, 0, w, h)
        } finally {
            if (readable !== photo) readable.recycle()
        }
        val ow = w * factor
        val oh = h * factor
        val out = IntArray(ow * oh)
        val xs = UpscaleMath.origins(w)
        val ys = UpscaleMath.origins(h)
        val total = xs.size * ys.size
        var done = 0
        for ((j, y0) in ys.withIndex()) for ((i, x0) in xs.withIndex()) {
            // A cancelled export stops after the tile in progress instead of running every remaining tile.
            kotlin.coroutines.coroutineContext.ensureActive()
            val input = UpscaleMath.extract(src, w, h, x0, y0)
            val shape = longArrayOf(1, 3, UpscaleMath.TILE.toLong(), UpscaleMath.TILE.toLong())
            val result = runner.runMany(MODEL, mapOf("image" to (input to shape)), listOf("upscaled_image")).getValue("upscaled_image")
            val tile = UpscaleMath.reduce(result, factor)
            UpscaleMath.place(out, ow, oh, tile, x0, y0, factor, UpscaleMath.overlapBefore(xs, i), UpscaleMath.overlapBefore(ys, j))
            done++
            onProgress(done.toFloat() / total)
        }
        return Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
    }
}
