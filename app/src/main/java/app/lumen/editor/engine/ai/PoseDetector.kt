package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap
import app.lumen.editor.data.ModelStore
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.min

/** Body pose and person mask with MediaPipe Pose Landmarker full (assets/models/pose_landmarker_full.task). Runs fully on the device. */
class PoseDetector(context: Context, private val store: ModelStore) {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private var landmarker: PoseLandmarker? = null

    /** The most prominent person in [source] and their mask (long side ≤ 1024), or null when nobody is found. Runs off the main thread. */
    suspend fun detect(source: Bitmap): Pair<Pose, Mask>? = withContext(Dispatchers.Default) {
        lock.withLock {
            val model = landmarker ?: create().also { landmarker = it }
            // Closing a bitmap-backed MPImage recycles its bitmap, so MediaPipe always gets a private ARGB_8888 copy.
            val argb = source.copy(Bitmap.Config.ARGB_8888, false)
            try {
                val input = BitmapImageBuilder(argb).build()
                try {
                    val result = model.detect(input)
                    val marks = result.landmarks().firstOrNull() ?: return@withLock null
                    if (marks.size < Pose.COUNT) return@withLock null
                    val xs = FloatArray(marks.size) { marks[it].x() }
                    val ys = FloatArray(marks.size) { marks[it].y() }
                    val vs = FloatArray(marks.size) { marks[it].visibility().orElse(0f) }
                    val pose = PoseMath.fromLandmarks(xs, ys, vs) ?: return@withLock null
                    val masks = result.segmentationMasks().orElse(null)
                    try {
                        val first = masks?.firstOrNull() ?: return@withLock null
                        val w = first.width
                        val h = first.height
                        // Float32, one person confidence per pixel at the input size, row-major.
                        val buf = ByteBufferExtractor.extract(first).asReadOnlyBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer()
                        val conf = FloatArray(w * h)
                        buf.position(0)
                        buf.get(conf, 0, min(conf.size, buf.remaining()))
                        pose to PoseMath.maskFrom(conf, w, h, MAX_SIDE)
                    } finally {
                        masks?.forEach { it.close() }
                    }
                } finally {
                    input.close()
                }
            } finally {
                if (!argb.isRecycled) argb.recycle()
            }
        }
    }

    private fun create(): PoseLandmarker {
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(ModelAssets.baseOptions(store, "pose_landmarker_full.task"))
            .setRunningMode(RunningMode.IMAGE)
            .setNumPoses(1)
            .setOutputSegmentationMasks(true)
            .build()
        return PoseLandmarker.createFromOptions(appContext, options)
    }

    fun close() {
        landmarker?.close()
        landmarker = null
    }

    private companion object {
        const val MAX_SIDE = 1024
    }
}
