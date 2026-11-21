package app.lumen.editor.engine.ai

import android.graphics.Bitmap
import app.lumen.editor.data.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor

/** PP-OCRv5 text detection (pack "text") and latin recognition (pack "textread") on a bitmap (13 C3). Maths: [OcrMath]. */
object TextOcr {
    const val DET = "ppocrv5_mobile_det.onnx"
    const val REC = "latin_ppocrv5_mobile_rec.onnx"
    const val DICT = "latin_dict.txt"

    /** Probability-map boxes for [photo] and the map size (the map covers the whole photo). */
    suspend fun detect(runner: ModelRunner, photo: Bitmap): Triple<List<OcrMath.Box>, Int, Int> {
        val (nw, nh) = OcrMath.detSize(photo.width, photo.height)
        val tensor = withContext(Dispatchers.Default) { OcrMath.detTensor(pixels(photo, nw, nh), nw, nh) }
        val (prob, _) = runner.runFirst(DET, tensor, longArrayOf(1, 3, nh.toLong(), nw.toLong()))
        return withContext(Dispatchers.Default) { Triple(OcrMath.boxes(prob, nw, nh), nw, nh) }
    }

    /** Lines of [photo] in reading order, grown by [pad] × the core height. */
    suspend fun lines(runner: ModelRunner, photo: Bitmap, pad: Float = OcrMath.UNCLIP): List<OcrMath.TextLine> {
        val (boxes, pw, ph) = detect(runner, photo)
        return OcrMath.readingOrder(OcrMath.lines(boxes, pw, ph, pad))
    }

    /** Recognised text of [line] (Latin only); long lines are read in ≤ 320 px pieces cut at gaps. */
    suspend fun read(runner: ModelRunner, photo: Bitmap, line: OcrMath.TextLine, dict: List<String>): String {
        val x0 = floor(line.left * photo.width).toInt().coerceIn(0, photo.width - 1)
        val y0 = floor(line.top * photo.height).toInt().coerceIn(0, photo.height - 1)
        val x1 = ceil(line.right * photo.width).toInt().coerceIn(x0 + 1, photo.width)
        val y1 = ceil(line.bottom * photo.height).toInt().coerceIn(y0 + 1, photo.height)
        val (px, w) = withContext(Dispatchers.Default) {
            val src = argbOf(photo)
            val crop = Bitmap.createBitmap(src, x0, y0, x1 - x0, y1 - y0)
            val w = OcrMath.recWidth(crop.width, crop.height)
            val px = pixels(crop, w, OcrMath.REC_H)
            if (crop !== src) crop.recycle()
            if (src !== photo) src.recycle()
            px to w
        }
        val grey = FloatArray(px.size) { i ->
            val p = px[i]
            (0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)) / 255f
        }
        val parts = ArrayList<String>()
        for (range in OcrMath.chunks(OcrMath.inkProfile(grey, w))) {
            val cw = range.last - range.first + 1
            val sub = IntArray(cw * OcrMath.REC_H) { i -> px[(i / cw) * w + range.first + i % cw] }
            val tensor = OcrMath.recTensor(sub, cw, OcrMath.REC_H)
            val (out, shape) = runner.runFirst(REC, tensor, longArrayOf(1, 3, OcrMath.REC_H.toLong(), OcrMath.REC_W.toLong()))
            val c = shape.last().toInt()
            parts += OcrMath.ctcDecode(out, out.size / c, c, dict)
        }
        return OcrMath.joinChunks(parts)
    }

    /** The bundled recogniser dictionary (assets/models/latin_dict.txt) as the CTC index table. */
    fun dictionary(store: ModelStore): List<String> =
        OcrMath.parseDict(store.openAsset(DICT).bufferedReader(Charsets.UTF_8).use { it.readLines() })

    private fun argbOf(b: Bitmap): Bitmap = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    /** [b] resized (bilinear) to w × h, as ARGB pixels. */
    private fun pixels(b: Bitmap, w: Int, h: Int): IntArray {
        val src = argbOf(b)
        val scaled = if (src.width == w && src.height == h) src else Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h).also { scaled.getPixels(it, 0, w, 0, 0, w, h) }
        if (scaled !== src) scaled.recycle()
        if (src !== b) src.recycle()
        return px
    }
}
