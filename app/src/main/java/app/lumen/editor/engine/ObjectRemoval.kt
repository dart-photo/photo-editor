package app.lumen.editor.engine

import android.graphics.Bitmap
import app.lumen.editor.engine.ai.ModelRunner
import app.lumen.editor.model.RemovalPatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Object removal with MI-GAN (pack "inpaint", migan_pipeline_v2.onnx). */
object ObjectRemoval {
    const val MODEL = "migan_pipeline_v2.onnx"

    /**
     * Inpaints [photo] where [hole] (photo.width × photo.height, 255 = remove) is set. Returns the patch bitmap and its
     * rectangle in source uv (left, top, right, bottom), or null when the hole is empty.
     */
    suspend fun inpaint(runner: ModelRunner, photo: Bitmap, hole: ByteArray): Pair<Bitmap, FloatArray>? {
        val w = photo.width
        val h = photo.height
        require(hole.size >= w * h) { "hole must match the photo" }
        val prep = withContext(Dispatchers.Default) {
            val grown = RemovalMath.dilate(hole, w, h, RemovalMath.dilationRadius(w, h))
            val box = RemovalMath.bounds(grown, w, h, RemovalMath.marginRadius(w, h)) ?: return@withContext null
            // getPixels fails on hardware bitmaps; copy those, and recycle only our own copy
            val copy = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else null
            val px = IntArray(w * h)
            try {
                (copy ?: photo).getPixels(px, 0, w, 0, 0, w, h)
            } finally {
                copy?.recycle()
            }
            Triple(RemovalMath.toNchw(px, w, h), RemovalMath.maskBytes(grown), box)
        } ?: return null
        val (image, mask, box) = prep
        fun shape(c: Long) = longArrayOf(1, c, h.toLong(), w.toLong())
        val result = runner.runBytes(MODEL, mapOf("image" to (image to shape(3)), "mask" to (mask to shape(1))), "result")
        return withContext(Dispatchers.Default) {
            val px = RemovalMath.fromNchwCrop(result, w, h, box)
            val patch = Bitmap.createBitmap(px, box[2] - box[0], box[3] - box[1], Bitmap.Config.ARGB_8888)
            patch to floatArrayOf(box[0].toFloat() / w, box[1].toFloat() / h, box[2].toFloat() / w, box[3].toFloat() / h)
        }
    }

    /**
     * [base] with every patch drawn over its rectangle at [alpha] (a copy when anything is drawn); [load] reads a patch by id.
     */
    fun applyPatches(base: Bitmap, patches: List<RemovalPatch>, alpha: Float = 1f, load: (String) -> Bitmap?): Bitmap {
        if (patches.isEmpty() || alpha <= 0f) return base
        val out = base.copy(Bitmap.Config.ARGB_8888, true) ?: return base
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        for (p in patches) {
            val bmp = load(p.id) ?: continue
            val dst = android.graphics.RectF(p.left * out.width, p.top * out.height, p.right * out.width, p.bottom * out.height)
            canvas.drawBitmap(bmp, null, dst, paint)
        }
        return out
    }
}
