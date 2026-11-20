package app.lumen.editor.engine

import android.graphics.Bitmap
import app.lumen.editor.engine.ai.ModelRunner
import app.lumen.editor.model.RemovalPatch

/** Object removal with MI-GAN (pack "inpaint", migan_pipeline_v2.onnx). Filled in by batch 20 task 2. */
object ObjectRemoval {
    const val MODEL = "migan_pipeline_v2.onnx"

    /**
     * Inpaints [photo] where [hole] (photo.width × photo.height, 255 = remove) is set. Returns the patch bitmap and its
     * rectangle in source uv (left, top, right, bottom), or null when the hole is empty.
     */
    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun inpaint(runner: ModelRunner, photo: Bitmap, hole: ByteArray): Pair<Bitmap, FloatArray>? =
        throw UnsupportedOperationException("batch 20 task 2")

    /** [base] with every patch drawn over its rectangle (a copy when anything is drawn); [load] reads a patch by id. */
    fun applyPatches(base: Bitmap, patches: List<RemovalPatch>, load: (String) -> Bitmap?): Bitmap {
        if (patches.isEmpty()) return base
        val out = base.copy(Bitmap.Config.ARGB_8888, true) ?: return base
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        for (p in patches) {
            val bmp = load(p.id) ?: continue
            val dst = android.graphics.RectF(p.left * out.width, p.top * out.height, p.right * out.width, p.bottom * out.height)
            canvas.drawBitmap(bmp, null, dst, paint)
        }
        return out
    }
}
