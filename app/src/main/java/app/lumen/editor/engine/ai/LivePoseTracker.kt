package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap
import app.lumen.editor.data.ModelStore
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker

/**
 * The body in camera frames for the camera's pose tips: MediaPipe Pose Landmarker (the downloaded "pose" pack) in VIDEO
 * mode, one person, no mask. Call [detect] from one thread with increasing timestamps on small frames (≈ 320 px).
 * Returns 33 (u, v, visibility) triples in the frame's uv, or null when nobody is found. Runs fully on the device.
 */
class LivePoseTracker(context: Context, private val store: ModelStore) : AutoCloseable {
    private val appContext = context.applicationContext
    private var landmarker: PoseLandmarker? = null
    private var lastTs = -1L

    fun detect(frame: Bitmap, timestampMs: Long): FloatArray? {
        val model = landmarker ?: create().also { landmarker = it }
        val ts = if (timestampMs <= lastTs) lastTs + 1 else timestampMs
        lastTs = ts
        val marks = model.detectForVideo(BitmapImageBuilder(frame).build(), ts).landmarks().firstOrNull() ?: return null
        if (marks.size < Pose.COUNT) return null
        return FloatArray(Pose.COUNT * 3).also { p ->
            for (i in 0 until Pose.COUNT) {
                p[i * 3] = marks[i].x(); p[i * 3 + 1] = marks[i].y(); p[i * 3 + 2] = marks[i].visibility().orElse(0f)
            }
        }
    }

    private fun create(): PoseLandmarker = PoseLandmarker.createFromOptions(
        appContext,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(ModelAssets.baseOptions(store, "pose_landmarker_full.task"))
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build(),
    )

    override fun close() {
        landmarker?.close()
        landmarker = null
    }
}
