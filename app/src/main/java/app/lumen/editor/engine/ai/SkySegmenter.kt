package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import app.lumen.editor.engine.SkyMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finds the sky with DeepLab v3 MobileNetV2 ADE20K (bundled sky_deeplab_mnv2_ade20k_int8.onnx; see MODELS.md and
 * scripts/convert-sky-model.sh) and refines it to the photo's edges. Never recycles the caller's bitmap.
 */
object SkySegmenter {
    const val MODEL = "sky_deeplab_mnv2_ade20k_int8.onnx"
    private const val INPUT_NAME = "MobilenetV2/MobilenetV2/input:0"
    private const val OUTPUT_NAME = "logits/semantic/BiasAdd:0"

    /** The refined sky mask at [photo]'s size (255 = sky), or null when the photo has no sky. */
    suspend fun find(runner: ModelRunner, photo: Bitmap): Mask? {
        val w = photo.width
        val h = photo.height
        val (nw, nh, gw, gh) = SkyMath.fit(w, h).let { listOf(it[0], it[1], it[2], it[3]) }
        val prep = withContext(Dispatchers.Default) {
            val readable = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
            try {
                val px = IntArray(w * h)
                readable.getPixels(px, 0, w, 0, 0, w, h)
                val small = Bitmap.createScaledBitmap(readable, nw, nh, true)
                val spx = IntArray(nw * nh)
                small.getPixels(spx, 0, nw, 0, 0, nw, nh)
                if (small !== readable) small.recycle()
                px to SkyMath.input(spx, nw, nh)
            } finally {
                if (readable !== photo) readable.recycle()
            }
        }
        val (full, input) = prep
        val logits = runner.run(MODEL, INPUT_NAME, input, longArrayOf(1, SkyMath.INPUT.toLong(), SkyMath.INPUT.toLong(), 3), OUTPUT_NAME)
        return withContext(Dispatchers.Default) {
            val prob = SkyMath.skyProbability(logits, gw, gh)
            val coarse = SkyMath.topConnected(prob, gw, gh) ?: return@withContext null
            Mask(w, h, SkyMath.refine(coarse, gw, gh, full, w, h))
        }
    }
}
