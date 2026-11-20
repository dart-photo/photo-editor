package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Image embedding of one photo for MobileSAM: 256 × 64 × 64 floats plus the sizes needed to map prompts. */
class SamEmbedding(val data: FloatArray, val srcW: Int, val srcH: Int, val scale: Float)

/**
 * Tap-to-select with MobileSAM (assets/models/mobile_sam_encoder.onnx + mobile_sam_decoder.onnx, see MODELS.md).
 * The encoder runs once per photo; every tap only runs the small decoder. All maths lives in [SamMath].
 */
object SamSegmenter {
    const val ENCODER = "mobile_sam_encoder.onnx"
    const val DECODER = "mobile_sam_decoder.onnx"

    /** Embeds [photo] (any size; resized so its long side is 1024). The caller keeps ownership of [photo]. */
    suspend fun embed(runner: ModelRunner, photo: Bitmap): SamEmbedding {
        val w = photo.width
        val h = photo.height
        val (data, iw, ih) = withContext(Dispatchers.Default) {
            // getPixels fails on hardware bitmaps; copy those, and recycle only our own copy
            val copy = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else null
            try {
                val src = copy ?: photo
                val px = IntArray(w * h)
                src.getPixels(px, 0, w, 0, 0, w, h)
                SamMath.inputImage(px, w, h)
            } finally {
                copy?.recycle()
            }
        }
        val out = runner.runMany(ENCODER, mapOf("input_image" to (data to longArrayOf(ih.toLong(), iw.toLong(), 3L))), listOf("image_embeddings"))
        val emb = out.getValue("image_embeddings")
        check(emb.size == 256 * 64 * 64) { "unexpected embedding size ${emb.size}" }
        return SamEmbedding(emb, w, h, SamMath.resizeScale(w, h))
    }

    /** Mask for the prompts ([points] = (u, v, label) triples in source uv), laid out like the photo, long side ≤ 1024. */
    suspend fun decode(runner: ModelRunner, emb: SamEmbedding, points: List<Float>): Mask {
        val (coords, labels) = SamMath.prompts(points, emb.srcW, emb.srcH, emb.scale)
        val n = labels.size.toLong()
        val inputs = mapOf(
            "image_embeddings" to (emb.data to longArrayOf(1, 256, 64, 64)),
            "point_coords" to (coords to longArrayOf(1, n, 2)),
            "point_labels" to (labels to longArrayOf(1, n)),
            "mask_input" to (FloatArray(256 * 256) to longArrayOf(1, 1, 256, 256)),
            "has_mask_input" to (floatArrayOf(0f) to longArrayOf(1)),
            "orig_im_size" to (floatArrayOf(emb.srcH.toFloat(), emb.srcW.toFloat()) to longArrayOf(2)),
        )
        // low_res_masks, not masks: the bundled decoder's own resize assumes a 1024×682 photo (see SamMath.maskFromLowRes).
        val low = runner.runMany(DECODER, inputs, listOf("low_res_masks")).getValue("low_res_masks")
        check(low.size >= 256 * 256) { "unexpected low-res mask size ${low.size}" }
        return withContext(Dispatchers.Default) { SamMath.maskFromLowRes(low, emb.srcW, emb.srcH) }
    }
}
