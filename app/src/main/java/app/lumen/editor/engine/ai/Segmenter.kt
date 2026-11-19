package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns a photo into a subject mask with one of the bundled models (06 §6.1). All maths lives in [SegmenterMath]. */
object Segmenter {
    private const val MAX_MASK_SIDE = 1024

    /** Runs the model for [mode] ("subject" | "portrait") on [source]; the mask is laid out like the source, long side <= 1024. */
    suspend fun segment(runner: ModelRunner, source: Bitmap, mode: String): Mask {
        val spec = SegmenterMath.specFor(mode)
        val (iw, ih) = SegmenterMath.inputSize(spec, source.width, source.height)
        val tensor = withContext(Dispatchers.Default) {
            val scaled = Bitmap.createScaledBitmap(source, iw, ih, true)
            try {
                val px = IntArray(iw * ih)
                scaled.getPixels(px, 0, iw, 0, 0, iw, ih)
                SegmenterMath.toTensor(px, iw, ih, spec)
            } finally {
                if (scaled !== source) scaled.recycle()
            }
        }
        val out = runner.run(spec.model, spec.inputName, tensor, longArrayOf(1, 3, ih.toLong(), iw.toLong()), spec.outputName)
        check(out.size >= iw * ih) { "unexpected model output size ${out.size}" }
        return withContext(Dispatchers.Default) {
            val raw = SegmenterMath.toMask(out, iw, ih, spec)
            val scale = min(1f, MAX_MASK_SIDE.toFloat() / max(source.width, source.height))
            val gw = max(1, (source.width * scale).roundToInt())
            val gh = max(1, (source.height * scale).roundToInt())
            val guide = Bitmap.createScaledBitmap(source, gw, gh, true)
            val luma = try {
                val px = IntArray(gw * gh)
                guide.getPixels(px, 0, gw, 0, 0, gw, gh)
                FloatArray(gw * gh) {
                    val p = px[it]
                    (0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)) / 255f
                }
            } finally {
                if (guide !== source) guide.recycle()
            }
            Mask(gw, gh, SegmenterMath.guidedUpsample(raw, iw, ih, luma, gw, gh))
        }
    }
}
