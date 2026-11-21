package app.lumen.editor.engine

import app.lumen.editor.engine.ai.DepthMath
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.FlashState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What the flash block samples (unit 10), laid out like the SOURCE image: R = person (feathered), G = how far behind the
 * person a pixel is (0 at the person's depth or nearer, 255 at the farthest depth), B = A = 0.
 */
class FlashField(val width: Int, val height: Int, val rgba: ByteArray) {
    init {
        require(width > 0 && height > 0 && rgba.size == width * height * 4) { "bad flash field size" }
    }
}

/**
 * AI flash (spec 13 A3), pure maths mirrored by the flash block of Shaders.DEVELOP (keep in sync).
 *
 * Light "from the camera" reaches the person and falls off with distance, so the person is lit and the background keeps
 * its light or loses some of it, more the farther it is ([shade]). The person mask comes from the body tool (pose) or
 * MODNet, the depth from Depth Anything; [compose] puts both on one grid.
 */
object FlashMath {
    private const val FEATHER_FRACTION = 0.01f

    fun clamp(s: FlashState): FlashState = s.copy(
        flash = if (s.flash.isNaN()) 0f else s.flash.coerceIn(0f, 1f),
        ambient = if (s.ambient.isNaN()) 0f else s.ambient.coerceIn(-1f, 1f),
    )

    /** True when the masks exist and a slider does something. */
    fun isActive(s: FlashState): Boolean {
        val c = clamp(s)
        return s.personId != null && (c.flash > 0f || c.ambient != 0f)
    }

    /** [person] on the [depth] grid (the person's grid without depth); without depth everything counts as far behind. */
    fun compose(person: Mask, depth: Mask?): FlashField {
        val w = depth?.width ?: person.width
        val h = depth?.height ?: person.height
        val n = w * h
        val p = if (person.width == w && person.height == h) person.alpha else DepthMath.resize(person.alpha, person.width, person.height, w, h)
        val r = max(1, (FEATHER_FRACTION * min(w, h)).roundToInt())
        val f = FloatArray(n) { (p[it].toInt() and 255).toFloat() }
        // Two box passes approximate a gaussian, like the bokeh feather. Feather inward only (blurred value scaled ×2 then
        // capped by the mask): a symmetric feather lit the background next to the person, a bright halo on the device.
        val blurred = SegmenterMath.boxMean(SegmenterMath.boxMean(f, w, h, r), w, h, r)
        val soft = FloatArray(n) { min(((blurred[it] - 127.5f) * 2f).coerceIn(0f, 255f), f[it]) }
        val behind = ByteArray(n) { 255.toByte() }
        if (depth != null) {
            val hist = IntArray(256)
            var dMin = 255
            for (i in 0 until n) {
                val d = depth.alpha[i].toInt() and 255
                dMin = min(dMin, d)
                if ((p[i].toInt() and 255) > 128) hist[d]++
            }
            val count = hist.sum()
            // Median depth of the person; nobody found -> the nearest depth, so the whole frame falls off.
            var pd = 255
            if (count > 0) {
                var acc = 0
                pd = 0
                while (pd < 255 && acc + hist[pd] < (count + 1) / 2) acc += hist[pd++]
            }
            val span = max(pd - dMin, 25).toFloat()
            for (i in 0 until n) {
                val d = depth.alpha[i].toInt() and 255
                behind[i] = (((pd - d) / span).coerceIn(0f, 1f) * 255f).roundToInt().toByte()
            }
        }
        val rgba = ByteArray(n * 4)
        for (i in 0 until n) {
            rgba[i * 4] = soft[i].roundToInt().coerceIn(0, 255).toByte()
            rgba[i * 4 + 1] = behind[i]
        }
        return FlashField(w, h, rgba)
    }

    /**
     * Shades [rgb] (0..1, in place, returned) for a pixel with person weight [person] and [behind] 0..1.
     * - flash: x = c × (1 + 0.9 L) + 0.06 L with L = flash × person; the gain is scaled by the headroom (1 − c), so dark
     *   skin lifts fully and highlights never clip; then warmed a little like a flash gel (R × (1 + 0.08 L), B × (1 − 0.1 L)).
     * - ambient: k = 0.7 × ambient × (1 − person) × (0.35 + 0.65 × behind); k < 0 multiplies by 1 + k, k > 0 adds c k (1 − c).
     */
    fun shade(rgb: FloatArray, person: Float, behind: Float, flash: Float, ambient: Float): FloatArray {
        val l = flash * person
        if (l > 0f) {
            val warm = floatArrayOf(1f + 0.08f * l, 1f, 1f - 0.1f * l)
            for (i in 0..2) {
                val c = rgb[i]
                val x = c * (1f + 0.9f * l) + 0.06f * l
                rgb[i] = (c + (x - c) * (1f - c)) * warm[i]
            }
        }
        val k = 0.7f * ambient * (1f - person) * (0.35f + 0.65f * behind)
        if (k != 0f) for (i in 0..2) {
            val c = rgb[i]
            rgb[i] = if (k < 0f) c * (1f + k) else c + c * k * (1f - c)
        }
        for (i in 0..2) rgb[i] = rgb[i].coerceIn(0f, 1f)
        return rgb
    }
}
