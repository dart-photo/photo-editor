package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Faces and 478 landmarks with MediaPipe Face Landmarker (assets/models/face_landmarker.task, 11 §2). Runs fully on the device. */
class FaceDetector(context: Context) {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private var landmarker: FaceLandmarker? = null

    /** Faces in [source], sorted left to right, points in source uv; empty when there is none. Runs off the main thread. */
    suspend fun detect(source: Bitmap): List<Face> = withContext(Dispatchers.Default) {
        lock.withLock {
            val model = landmarker ?: create().also { landmarker = it }
            // MediaPipe wants ARGB_8888; convert (and later recycle) a copy of anything else.
            val argb = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
            try {
                val w = argb.width
                val h = argb.height
                val raw = ArrayList(run(model, argb))
                // The detector sees a 128 px view, so faces under ~10 % of the frame are missed; look again in overlapping crops.
                for (tile in FaceMath.tiles(w, h)) {
                    if (raw.size >= MAX_FACES * 2) break
                    val crop = Bitmap.createBitmap(argb, tile[0], tile[1], tile[2], tile[3])
                    try {
                        run(model, crop).mapNotNullTo(raw) { FaceMath.fromTile(it, tile, w, h) }
                    } finally {
                        if (crop !== argb) crop.recycle()
                    }
                }
                FaceMath.normalize(FaceMath.dedupe(raw).take(MAX_FACES), source.width, source.height)
            } finally {
                if (argb !== source) argb.recycle()
            }
        }
    }

    private fun run(model: FaceLandmarker, image: Bitmap): List<FloatArray> =
        model.detect(BitmapImageBuilder(image).build()).faceLandmarks().mapNotNull { marks ->
            if (marks.size < Face.COUNT) return@mapNotNull null
            FloatArray(Face.COUNT * 2).also { p ->
                for (i in 0 until Face.COUNT) { p[i * 2] = marks[i].x(); p[i * 2 + 1] = marks[i].y() }
            }
        }

    private fun create(): FaceLandmarker {
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("models/face_landmarker.task").build())
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(MAX_FACES)
            .setMinFaceDetectionConfidence(0.5f)
            .setOutputFaceBlendshapes(false)
            .build()
        return FaceLandmarker.createFromOptions(appContext, options)
    }

    fun close() {
        landmarker?.close()
        landmarker = null
    }

    private companion object {
        const val MAX_FACES = 6
    }
}
