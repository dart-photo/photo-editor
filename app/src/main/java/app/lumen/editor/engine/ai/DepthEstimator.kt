package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Relative depth with Depth Anything V2 Small (06 §6.5, assets/models/MODELS.md). All maths lives in [DepthMath]. */
object DepthEstimator {
    private const val MAX_MASK_SIDE = 1024

    /** Depth of [source] as a [Mask] laid out like the source (long side <= 1024), 255 = nearest, 0 = farthest. */
    suspend fun estimate(runner: ModelRunner, source: Bitmap): Mask {
        val (iw, ih) = DepthMath.inputSize(source.width, source.height)
        val tensor = withContext(Dispatchers.Default) {
            val scaled = Bitmap.createScaledBitmap(source, iw, ih, true)
            try {
                val px = IntArray(iw * ih)
                scaled.getPixels(px, 0, iw, 0, 0, iw, ih)
                DepthMath.toTensor(px, iw, ih)
            } finally {
                if (scaled !== source) scaled.recycle()
            }
        }
        val out = runner.run(DepthMath.MODEL, DepthMath.INPUT, tensor, longArrayOf(1, 3, ih.toLong(), iw.toLong()), DepthMath.OUTPUT)
        check(out.size >= iw * ih) { "unexpected model output size ${out.size}" }
        return withContext(Dispatchers.Default) {
            val raw = DepthMath.normalize(out, iw, ih)
            // Same grid maths as Segmenter so depth and subject mask line up cell for cell.
            val scale = min(1f, MAX_MASK_SIDE.toFloat() / max(source.width, source.height))
            val gw = max(1, (source.width * scale).roundToInt())
            val gh = max(1, (source.height * scale).roundToInt())
            Mask(gw, gh, DepthMath.resize(raw, iw, ih, gw, gh))
        }
    }
}
