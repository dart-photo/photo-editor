package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap

/** Faces and 478 landmarks with MediaPipe Face Landmarker (assets/models/face_landmarker.task, 11 §2). Task 1. */
@Suppress("UNUSED_PARAMETER")
class FaceDetector(context: Context) {
    /** Faces in [source], sorted left to right, points in source uv; empty when there is none. Runs off the main thread. */
    suspend fun detect(source: Bitmap): List<Face> = throw NotImplementedError("batch 11 task 1")

    fun close() {}
}
