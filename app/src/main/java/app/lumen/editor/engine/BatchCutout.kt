package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import kotlin.math.roundToInt

/** "Tách nền hàng loạt" (13 C5): applies a subject mask to a rendered photo. Pure pixels. */
object BatchCutout {
    /**
     * [px] ([w] × [h], ARGB) with the [mask] (any grid, sampled bilinearly) as alpha when [background] is transparent
     * (alpha 0), else composited over that colour into an opaque image.
     */
    fun apply(px: IntArray, w: Int, h: Int, mask: Mask, background: Long): IntArray {
        val out = IntArray(w * h)
        val sx = mask.width.toFloat() / w
        val sy = mask.height.toFloat() / h
        val clear = (background ushr 24) == 0L
        val br = ((background shr 16) and 255).toFloat()
        val bg = ((background shr 8) and 255).toFloat()
        val bb = (background and 255).toFloat()
        for (y in 0 until h) {
            val my = (y + 0.5f) * sy - 0.5f
            for (x in 0 until w) {
                val i = y * w + x
                val a = SubjectMatte.sample(mask, (x + 0.5f) * sx - 0.5f, my)
                val c = px[i]
                out[i] = if (clear) {
                    (a shl 24) or (c and 0xFFFFFF)
                } else {
                    val t = a / 255f
                    fun mix(ch: Int, b: Float) = (((c shr ch) and 255) * t + b * (1f - t)).roundToInt().coerceIn(0, 255)
                    (0xFF shl 24) or (mix(16, br) shl 16) or (mix(8, bg) shl 8) or mix(0, bb)
                }
            }
        }
        return out
    }
}
