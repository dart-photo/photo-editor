package app.lumen.editor.engine.ai

import android.graphics.Bitmap

/** Relative depth with Depth Anything V2 Small (06 §6.5, assets/models/MODELS.md). Task 1. */
object DepthEstimator {
    /** Depth of [source] as a [Mask] laid out like the source (long side <= 1024), 255 = nearest, 0 = farthest. */
    suspend fun estimate(runner: ModelRunner, source: Bitmap): Mask = throw NotImplementedError("batch 10 task 1")
}
