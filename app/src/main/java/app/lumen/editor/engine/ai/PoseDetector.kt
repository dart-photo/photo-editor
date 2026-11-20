package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap

/**
 * Body pose and person mask with MediaPipe Pose Landmarker full (assets/models/pose_landmarker_full.task).
 * Filled in by batch 14 task 1.
 */
class PoseDetector(context: Context) {
    @Suppress("unused")
    private val appContext = context.applicationContext

    /** The most prominent person in [source] and their mask (long side ≤ 1024), or null when nobody is found. */
    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun detect(source: Bitmap): Pair<Pose, Mask>? = throw UnsupportedOperationException("batch 14 task 1")

    fun close() {}
}
