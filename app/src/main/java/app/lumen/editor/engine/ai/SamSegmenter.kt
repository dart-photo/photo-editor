package app.lumen.editor.engine.ai

import android.graphics.Bitmap

/** Image embedding of one photo for MobileSAM: 256 × 64 × 64 floats plus the sizes needed to map prompts. */
class SamEmbedding(val data: FloatArray, val srcW: Int, val srcH: Int, val scale: Float)

/**
 * Tap-to-select with MobileSAM (assets/models/mobile_sam_encoder.onnx + mobile_sam_decoder.onnx, see MODELS.md).
 * The encoder runs once per photo; every tap only runs the small decoder. Filled in by batch 19 task 1.
 */
object SamSegmenter {
    const val ENCODER = "mobile_sam_encoder.onnx"
    const val DECODER = "mobile_sam_decoder.onnx"

    /** Embeds [photo] (any size; resized so its long side is 1024). */
    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun embed(runner: ModelRunner, photo: Bitmap): SamEmbedding = throw UnsupportedOperationException("batch 19 task 1")

    /** Mask for the prompts ([points] = (u, v, label) triples in source uv), laid out like the photo, long side ≤ 1024. */
    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun decode(runner: ModelRunner, emb: SamEmbedding, points: List<Float>): Mask = throw UnsupportedOperationException("batch 19 task 1")
}
