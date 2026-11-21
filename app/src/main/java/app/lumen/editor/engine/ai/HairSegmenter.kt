package app.lumen.editor.engine.ai

import android.content.Context
import android.graphics.Bitmap
import app.lumen.editor.data.ModelStore
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Hair mask with MediaPipe Multiclass Selfie Segmentation (assets/models/selfie_multiclass_256x256.tflite, class 1 = hair),
 * refined against the photo so single strands survive. Runs fully on the device.
 */
class HairSegmenter(context: Context, private val store: ModelStore) {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private var segmenter: ImageSegmenter? = null

    /** Refined hair mask laid out like [source] (long side ≤ 1024); all zero when there is no hair. Runs off the main thread. */
    suspend fun segment(source: Bitmap): Mask = withContext(Dispatchers.Default) {
        lock.withLock {
            val model = segmenter ?: create().also { segmenter = it }
            // Closing a bitmap-backed MPImage recycles its bitmap, so MediaPipe always gets a private ARGB_8888 copy:
            // handing it the caller's bitmap (the editor preview) would recycle the preview.
            val argb = source.copy(Bitmap.Config.ARGB_8888, false)
            try {
                val (conf, cw, ch) = hairConfidence(model, argb)
                val (small, gw, gh) = HairMath.downscale(conf, cw, ch, HairMath.MAX_SIDE)
                // No pixel the model believes in: skip the refine and return the honest empty mask.
                if (small.none { it > 0.02f }) return@withLock Mask(gw, gh, ByteArray(gw * gh))
                Mask(gw, gh, HairMath.refine(small, lumaOn(source, gw, gh), gw, gh))
            } finally {
                if (!argb.isRecycled) argb.recycle()
            }
        }
    }

    /**
     * Body-skin mask (class 2: arms, legs, neck, torso; not the face) laid out like [source] (long side ≤ 1024), 0..255
     * confidence, unrefined: the smoothing feathers it inward anyway (13 B13). Runs off the main thread.
     */
    suspend fun bodySkin(source: Bitmap): Mask = withContext(Dispatchers.Default) {
        lock.withLock {
            val model = segmenter ?: create().also { segmenter = it }
            // MediaPipe recycles the bitmap of the image it is given, so it gets its own copy.
            val argb = source.copy(Bitmap.Config.ARGB_8888, false)
            try {
                val (conf, cw, ch) = classConfidence(model, argb, BODY_SKIN_CLASS)
                val (small, gw, gh) = HairMath.downscale(conf, cw, ch, HairMath.MAX_SIDE)
                Mask(gw, gh, ByteArray(gw * gh) { (small[it].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte() })
            } finally {
                if (!argb.isRecycled) argb.recycle()
            }
        }
    }

    private fun hairConfidence(model: ImageSegmenter, image: Bitmap): Triple<FloatArray, Int, Int> = classConfidence(model, image, HAIR_CLASS)

    /** Class [cls] of the six confidence masks: float32 planes of the INPUT's size (the task resizes back), row-major, 0..1. */
    private fun classConfidence(model: ImageSegmenter, image: Bitmap, cls: Int): Triple<FloatArray, Int, Int> {
        val input = BitmapImageBuilder(image).build()
        try {
            val result = model.segment(input)
            val masks = result.confidenceMasks().orElse(null)
            try {
                if (masks == null || masks.size <= cls) {
                    return Triple(FloatArray(image.width * image.height), image.width, image.height)
                }
                val m = masks[cls]
                val w = m.width
                val h = m.height
                val buf = ByteBufferExtractor.extract(m).asReadOnlyBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer()
                val out = FloatArray(w * h)
                buf.position(0)
                buf.get(out, 0, min(out.size, buf.remaining()))
                for (i in out.indices) out[i] = if (out[i].isNaN()) 0f else out[i].coerceIn(0f, 1f)
                return Triple(out, w, h)
            } finally {
                masks?.forEach { it.close() }
            }
        } finally {
            input.close()
        }
    }

    private fun lumaOn(source: Bitmap, gw: Int, gh: Int): FloatArray {
        val guide = if (gw == source.width && gh == source.height) source else Bitmap.createScaledBitmap(source, gw, gh, true)
        try {
            val px = IntArray(gw * gh)
            guide.getPixels(px, 0, gw, 0, 0, gw, gh)
            return FloatArray(gw * gh) {
                val p = px[it]
                (0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)) / 255f
            }
        } finally {
            if (guide !== source) guide.recycle()
        }
    }

    private fun create(): ImageSegmenter {
        val options = ImageSegmenter.ImageSegmenterOptions.builder()
            .setBaseOptions(ModelAssets.baseOptions(store, "selfie_multiclass_256x256.tflite"))
            .setRunningMode(RunningMode.IMAGE)
            .setOutputConfidenceMasks(true)
            .setOutputCategoryMask(false)
            .build()
        return ImageSegmenter.createFromOptions(appContext, options)
    }

    fun close() {
        segmenter?.close()
        segmenter = null
    }

    private companion object {
        /** Multiclass selfie classes: 0 background, 1 hair, 2 body skin, 3 face skin, 4 clothes, 5 others. */
        const val HAIR_CLASS = 1
        const val BODY_SKIN_CLASS = 2
    }
}
