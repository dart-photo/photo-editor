package app.lumen.editor.engine

import app.lumen.editor.model.FrameState
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import app.lumen.editor.R
import androidx.annotation.StringRes
import app.lumen.editor.ui.i18n.Strings

/** Pure geometry for the single-photo frame: canvas size and where the image sits on it. */
object FrameMath {
    const val MAX_SIDE = 8192

    private val BACKGROUNDS = setOf("color", "gradient", "blur", "mirror", "edge")

    data class SizePreset(val id: String, @StringRes val labelRes: Int, val w: Int, val h: Int) {
        val label: String get() = Strings.t(labelRes)
    }

    // 0:0 means "same as the image"; pixel sizes only matter through their ratio.
    val SIZE_PRESETS: List<SizePreset> = listOf(
        SizePreset("original", R.string.core_frame_original, 0, 0),
        SizePreset("1_1", R.string.core_frame_1_1, 1, 1),
        SizePreset("4_5", R.string.core_frame_4_5, 4, 5),
        SizePreset("3_4", R.string.core_frame_3_4, 3, 4),
        SizePreset("2_3", R.string.core_frame_2_3, 2, 3),
        SizePreset("9_16", R.string.core_frame_9_16, 9, 16),
        SizePreset("16_9", R.string.core_frame_16_9, 16, 9),
        SizePreset("fb_cover", R.string.core_frame_fb_cover, 820, 312),
        SizePreset("story", R.string.core_frame_story, 1080, 1920),
        SizePreset("post", R.string.core_frame_post, 1080, 1350),
        SizePreset("a4", R.string.core_frame_a4, 1000, 1414),
        SizePreset("postcard", R.string.core_frame_postcard, 3, 2),
    )

    /** Reflects x into 0..size with period 2*size, so the mirror fill continues the photo across its edge. */
    fun mirror(x: Float, size: Float): Float {
        if (x.isNaN() || size.isNaN() || size <= 0f) return 0f
        val period = 2f * size
        var m = x % period
        if (m < 0f) m += period
        return if (m > size) period - m else m
    }

    data class Layout(val canvasW: Int, val canvasH: Int, val left: Int, val top: Int, val imageW: Int, val imageH: Int)

    private fun safe(v: Float, lo: Float, hi: Float, fallback: Float): Float =
        if (v.isNaN()) fallback else v.coerceIn(lo, hi)

    fun clamp(f: FrameState): FrameState {
        // One zero side makes the ratio meaningless, so both fall back to "same as the image".
        val ratioOk = f.aspectW > 0 && f.aspectH > 0
        return f.copy(
            aspectW = if (ratioOk) f.aspectW else 0,
            aspectH = if (ratioOk) f.aspectH else 0,
            padding = safe(f.padding, 0f, 0.3f, 0.05f),
            cornerRadius = safe(f.cornerRadius, 0f, 0.2f, 0f),
            background = if (f.background in BACKGROUNDS) f.background else "color",
            style = if (f.style in FrameDecor.STYLES) f.style else "none",
        )
    }

    /** Canvas and image placement: the image keeps its aspect, is centred, and is inset by the padding. */
    fun layout(imageW: Int, imageH: Int, f: FrameState): Layout {
        val c = clamp(f)
        val iw = max(imageW, 1)
        val ih = max(imageH, 1)
        val p = c.padding.toDouble()
        var w: Int
        var h: Int
        if (c.aspectW > 0 && c.aspectH > 0) {
            val r = c.aspectW.toDouble() / c.aspectH
            // Smallest side S so that the image plus margins (p x short side) fits a canvas of ratio r.
            val s = if (r >= 1.0) {
                max(iw / (r - 2 * p), ih / (1 - 2 * p))
            } else {
                max(iw / (1 - 2 * p), ih / (1 / r - 2 * p))
            }
            val side = ceil(s).coerceAtLeast(1.0)
            if (r >= 1.0) {
                h = side.toInt()
                w = ceil(side * r).toInt()
            } else {
                w = side.toInt()
                h = ceil(side / r).toInt()
            }
            w = max(w, iw)
            h = max(h, ih)
        } else {
            // Canvas follows the image; margin is an integer so both axes grow by the same pixels.
            val shortSide = min(iw, ih)
            val m = (p * shortSide / (1 - 2 * p)).roundToInt()
            w = iw + 2 * m
            // Polaroid (13 D7): two more margins at the bottom, so it ends up three times the others.
            h = ih + 2 * m + (if (c.style == "polaroid") 2 * m else 0)
        }
        val k = min(1.0, MAX_SIDE.toDouble() / max(w, h))
        val cw = max(1, (w * k).roundToInt())
        val ch = max(1, (h * k).roundToInt())
        val dw = if (k < 1.0) (iw * k).roundToInt().coerceIn(1, cw) else min(iw, cw)
        val dh = if (k < 1.0) (ih * k).roundToInt().coerceIn(1, ch) else min(ih, ch)
        // Polaroid puts a quarter of the spare height above the photo and the rest below.
        val top = if (c.style == "polaroid") ((ch - dh) / 4.0).roundToInt() else (ch - dh) / 2
        return Layout(cw, ch, (cw - dw) / 2, top, dw, dh)
    }
}
