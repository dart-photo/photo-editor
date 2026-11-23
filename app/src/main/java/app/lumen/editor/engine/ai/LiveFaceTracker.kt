package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

/**
 * Faces in camera frames for the live face stickers: MediaPipe Face Landmarker in VIDEO mode (tracks between frames, so
 * it is much cheaper than a fresh detection). Call [detect] from one thread with increasing timestamps; frames should be
 * small (≈ 320 px long side). Returns each face's 478 landmarks as uv pairs of the frame. Runs fully on the device.
 */
class LiveFaceTracker(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private var landmarker: FaceLandmarker? = null
    private var lastTs = -1L

    fun detect(frame: Bitmap, timestampMs: Long): List<FloatArray> {
        val model = landmarker ?: create().also { landmarker = it }
        // VIDEO mode refuses a timestamp that does not grow.
        val ts = if (timestampMs <= lastTs) lastTs + 1 else timestampMs
        lastTs = ts
        val result = model.detectForVideo(BitmapImageBuilder(frame).build(), ts)
        return result.faceLandmarks().mapNotNull { marks ->
            if (marks.size < Face.COUNT) return@mapNotNull null
            FloatArray(Face.COUNT * 2).also { p ->
                for (i in 0 until Face.COUNT) { p[i * 2] = marks[i].x(); p[i * 2 + 1] = marks[i].y() }
            }
        }
    }

    private fun create(): FaceLandmarker = FaceLandmarker.createFromOptions(
        appContext,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("models/face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(3)
            .setMinFaceDetectionConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build(),
    )

    override fun close() {
        landmarker?.close()
        landmarker = null
    }
}
