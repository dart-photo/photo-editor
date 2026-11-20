package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap

/**
 * Hair mask with MediaPipe Multiclass Selfie Segmentation (assets/models/selfie_multiclass_256x256.tflite, class 1 = hair),
 * refined against the photo so single strands survive. Filled in by batch 13 task 1.
 */
class HairSegmenter(context: Context) {
    @Suppress("unused")
    private val appContext = context.applicationContext

    /** Refined hair mask laid out like [source] (long side ≤ 1024); all zero when there is no hair. Runs off the main thread. */
    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun segment(source: Bitmap): Mask = throw UnsupportedOperationException("batch 13 task 1")

    fun close() {}
}
