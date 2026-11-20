package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Face restoration with GFPGAN v1.4 (pack "face", GFPGANv1.4.onnx; see MODELS.md for the licence). */
object FaceRestorer {
    const val MODEL = "GFPGANv1.4.onnx"

    /** At most this many faces per run: each one is a full 512 px pass of a large model. */
    const val MAX_FACES = 8

    /**
     * Restores each face of [faces] (points in source uv of [photo]); returns one patch per face with its rectangle in source
     * uv (left, top, right, bottom). Faces too small or outside the photo are skipped. Never recycles [photo].
     */
    suspend fun restore(runner: ModelRunner, photo: Bitmap, faces: List<Face>): List<Pair<Bitmap, FloatArray>> {
        val w = photo.width
        val h = photo.height
        val src = withContext(Dispatchers.Default) {
            val px = IntArray(w * h)
            // getPixels fails on hardware bitmaps; copy those, and recycle only our own copy
            val readable = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
            try {
                readable.getPixels(px, 0, w, 0, 0, w, h)
            } finally {
                if (readable !== photo) readable.recycle()
            }
            px
        }
        val out = ArrayList<Pair<Bitmap, FloatArray>>()
        for (face in faces.take(MAX_FACES)) {
            val prep = withContext(Dispatchers.Default) {
                val pts = FaceRestoreMath.landmarks5(face, w, h)
                if (FaceRestoreMath.eyeDistance(pts) < FaceRestoreMath.MIN_EYE_PX) return@withContext null
                val toCrop = FaceRestoreMath.similarity(pts, FaceRestoreMath.TEMPLATE)
                val box = FaceRestoreMath.patchBounds(toCrop, w, h) ?: return@withContext null
                Triple(toCrop, box, FaceRestoreMath.crop(src, w, h, toCrop))
            } ?: continue
            val (toCrop, box, input) = prep
            val shape = longArrayOf(1, 3, FaceRestoreMath.SIZE.toLong(), FaceRestoreMath.SIZE.toLong())
            val result = runner.runMany(MODEL, mapOf("input" to (input to shape)), listOf("output")).getValue("output")
            out += withContext(Dispatchers.Default) {
                val k = FaceRestoreMath.patchScale(toCrop, box)
                val (pw, ph) = FaceRestoreMath.patchSize(box, k).let { it[0] to it[1] }
                val px = FaceRestoreMath.patch(FaceRestoreMath.toRgb(result), toCrop, box, k, pw, ph)
                Bitmap.createBitmap(px, pw, ph, Bitmap.Config.ARGB_8888) to
                    floatArrayOf(box[0].toFloat() / w, box[1].toFloat() / h, box[2].toFloat() / w, box[3].toFloat() / h)
            }
        }
        return out
    }
}
