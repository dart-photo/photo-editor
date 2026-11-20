package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.MaskRefine
import app.lumen.editor.model.HairState

/**
 * What the hair block of the develop shader samples: RGBA8 laid out like the SOURCE (sampled in source uv),
 * R = hair coverage (model mask + brush), G = position along the hair from roots (0) to tips (1) for gradient / rainbow,
 * B, A = 0. [meanLuma] 0..1 = average luma of the photo under the hair (the recolour keeps strands relative to it).
 */
class HairField(val width: Int, val height: Int, val rgba: ByteArray, val meanLuma: Float) {
    init {
        require(width > 0 && height > 0 && rgba.size == width * height * 4) { "bad hair field size" }
    }
}

/** Builds a [HairField] from the stored mask, the brush strokes and the photo. */
object HairFieldMath {
    private const val MIN_COVERAGE = 0.0005f
    private const val DEFAULT_LUMA = 0.3f

    /**
     * [luma] = photo luma 0..1 on the mask grid (mask.width × mask.height), or null; [faces] = detected faces (orient the
     * root → tip axis), may be empty; [srcAspect] = source width / height. Null when no hair is left after the brush.
     */
    fun compose(mask: Mask, s: HairState, faces: List<Face>, luma: FloatArray?, srcAspect: Float): HairField? {
        val w = mask.width
        val h = mask.height
        val n = w * h
        val a = mask.alpha.copyOf()
        for (st in s.strokes) MaskRefine.stamp(a, w, h, st)

        var covered = 0
        for (b in a) if ((b.toInt() and 255) > 127) covered++
        if (covered < n * MIN_COVERAGE || covered == 0) return null

        val aspect = if (srcAspect.isFinite() && srcAspect > 0f) srcAspect else w.toFloat() / h
        // Head axis in isotropic space (x scaled by aspect): the largest face's forehead → chin, else image down.
        var dirX = 0f
        var dirY = 1f
        val face = faces.maxByOrNull { (it.right - it.left) * (it.bottom - it.top) }
        if (face != null) {
            val f = FaceFrame(face, aspect)
            dirX = -f.axisY
            dirY = f.axisX
        }
        val proj = FloatArray(n)
        val covProj = FloatArray(covered)
        var c = 0
        for (y in 0 until h) {
            val v = (y + 0.5f) / h
            for (x in 0 until w) {
                val i = y * w + x
                val p = (x + 0.5f) / w * aspect * dirX + v * dirY
                proj[i] = p
                if ((a[i].toInt() and 255) > 127) covProj[c++] = p
            }
        }
        covProj.sort()
        val lo = covProj[((covered - 1) * 0.02f).toInt()]
        val hi = covProj[((covered - 1) * 0.98f).toInt()]
        val span = hi - lo

        val rgba = ByteArray(n * 4)
        var lumaSum = 0.0
        var weight = 0.0
        val useLuma = luma != null && luma.size >= n
        for (i in 0 until n) {
            val r = a[i].toInt() and 255
            val t = if (span > 1e-6f) ((proj[i] - lo) / span).coerceIn(0f, 1f) else 0f
            rgba[i * 4] = r.toByte()
            rgba[i * 4 + 1] = (t * 255f + 0.5f).toInt().toByte()
            if (useLuma && r > 0) {
                lumaSum += luma[i].toDouble() * r
                weight += r
            }
        }
        val mean = if (useLuma && weight > 0.0) (lumaSum / weight).toFloat().coerceIn(0f, 1f) else DEFAULT_LUMA
        return HairField(w, h, rgba, mean)
    }
}
