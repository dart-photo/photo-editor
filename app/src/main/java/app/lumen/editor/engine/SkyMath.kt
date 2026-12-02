package app.lumen.editor.engine

import app.lumen.editor.engine.ai.HairMath
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure maths of sky replacement: model input / output (DeepLab v3 MobileNetV2 ADE20K, 513 px, sky = class 3), the sky
 * mask (top-connected, refined to the photo's edges), placing the new sky, and the automatic colour match. ARGB IntArrays
 * and 0..255 alpha ByteArrays only, so everything is unit-testable on the JVM.
 */
object SkyMath {
    const val INPUT = 513
    const val GRID = 129
    const val CLASSES = 151
    const val SKY_CLASS = 3
    /** Less than this share of the photo is "no sky". */
    const val MIN_SHARE = 0.02f

    /** Size of the photo inside the 513 × 513 input (long side 513), and of its part of the 129 × 129 output. */
    fun fit(w: Int, h: Int): IntArray {
        val s = INPUT.toFloat() / max(w, h)
        val nw = (w * s).roundToInt().coerceIn(1, INPUT)
        val nh = (h * s).roundToInt().coerceIn(1, INPUT)
        val gw = kotlin.math.ceil(nw / INPUT.toDouble() * GRID).toInt().coerceIn(1, GRID)
        val gh = kotlin.math.ceil(nh / INPUT.toDouble() * GRID).toInt().coerceIn(1, GRID)
        return intArrayOf(nw, nh, gw, gh)
    }

    /**
     * Model input NHWC [1, 513, 513, 3] in −1..1: [argb] ([w] × [h], already scaled so the long side is 513) at the
     * top-left, padded with 0 (mid grey) as DeepLab was trained.
     */
    fun input(argb: IntArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(INPUT * INPUT * 3)
        for (y in 0 until min(h, INPUT)) for (x in 0 until min(w, INPUT)) {
            val c = argb[y * w + x]
            val o = (y * INPUT + x) * 3
            out[o] = (c shr 16 and 255) / 127.5f - 1f
            out[o + 1] = (c shr 8 and 255) / 127.5f - 1f
            out[o + 2] = (c and 255) / 127.5f - 1f
        }
        return out
    }

    /** Sky probability 0..255 over the photo's part of the output ([gw] × [gh]) from logits NHWC [1, 129, 129, 151]. */
    fun skyProbability(logits: FloatArray, gw: Int, gh: Int): ByteArray {
        require(logits.size >= GRID * GRID * CLASSES) { "logits must be 129×129×151" }
        val out = ByteArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val o = (y * GRID + x) * CLASSES
            var m = Float.NEGATIVE_INFINITY
            for (k in 0 until CLASSES) m = max(m, logits[o + k])
            var sum = 0.0
            for (k in 0 until CLASSES) sum += exp((logits[o + k] - m).toDouble())
            val p = exp((logits[o + SKY_CLASS] - m).toDouble()) / sum
            out[y * gw + x] = (p * 255.0 + 0.5).toInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    /**
     * Keeps only sky connected to the top edge (a white wall or a lake low in the frame is not sky); the probability is
     * kept as is inside the kept area. Null when less than [MIN_SHARE] of the grid is sky.
     */
    fun topConnected(prob: ByteArray, w: Int, h: Int, threshold: Int = 128): ByteArray? {
        val isSky = BooleanArray(w * h) { (prob[it].toInt() and 255) >= threshold }
        val keep = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        for (x in 0 until w) if (isSky[x]) { keep[x] = true; queue[tail++] = x }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            fun visit(j: Int) { if (isSky[j] && !keep[j]) { keep[j] = true; queue[tail++] = j } }
            if (x > 0) visit(i - 1)
            if (x < w - 1) visit(i + 1)
            if (y > 0) visit(i - w)
            if (y < h - 1) visit(i + w)
        }
        if (tail < MIN_SHARE * w * h) return null
        // Soft values just outside the kept area stay (the edge), others are cleared.
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            var near = keep[i]
            if (!near) for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx
                val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && keep[yy * w + xx]) near = true
            }
            if (near) out[i] = prob[i]
        }
        return out
    }

    /** Bilinear upscale of a [gw] × [gh] mask to [w] × [h]. */
    fun upscale(m: ByteArray, gw: Int, gh: Int, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * gh / h - 0.5f).coerceIn(0f, (gh - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, gh - 1)
            val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * gw / w - 0.5f).coerceIn(0f, (gw - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, gw - 1)
                val tx = fx - x0
                fun v(xx: Int, yy: Int) = (m[yy * gw + xx].toInt() and 255) / 255f
                out[y * w + x] = (v(x0, y0) * (1 - tx) + v(x1, y0) * tx) * (1 - ty) + (v(x0, y1) * (1 - tx) + v(x1, y1) * tx) * ty
            }
        }
        return out
    }

    /**
     * The sky mask at the photo's resolution: the coarse model mask upscaled, then a guided filter on the photo's luma so
     * the skyline follows the real edges (hair, leaves, roofs). [argb] is the photo at [w] × [h].
     */
    fun refine(coarse: ByteArray, gw: Int, gh: Int, argb: IntArray, w: Int, h: Int): ByteArray {
        val p = upscale(coarse, gw, gh, w, h)
        val luma = FloatArray(w * h) {
            val c = argb[it]
            (0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)) / 255f
        }
        val r = max(2, (min(w, h) * 0.008f).roundToInt())
        val q = HairMath.guidedFilter(luma, p, w, h, r, 1e-3f)
        return ByteArray(w * h) { (q[it].coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte() }
    }

    /** Lowest sky row as a fraction of the height (where the new sky's bottom has to reach), 0..1; 0 when no sky. */
    fun skyline(alpha: ByteArray, w: Int, h: Int): Float {
        var lowest = -1
        val counts = IntArray(h)
        for (y in 0 until h) {
            var c = 0
            for (x in 0 until w) if ((alpha[y * w + x].toInt() and 255) >= 128) c++
            counts[y] = c
            // Rows with a real stretch of sky (not one stray pixel) count.
            if (c >= max(1, w / 50)) lowest = y
        }
        return if (lowest < 0) 0f else (lowest + 1).toFloat() / h
    }

    /** Room below the skyline the plate always covers, as a fraction of the output height. */
    private const val BELOW_SKYLINE = 0.08f

    /**
     * Where the sky plate ([pw] × [ph]) goes on an output of [ow] × [oh] (left, top, right, bottom in pixels): it covers
     * the full width and from the top down to a little below the [skyline] (fraction of [oh]), zoomed 1..4×.
     * [x] −1..1 slides it sideways across what the zoom leaves room for. [y] 0 puts the plate's bottom (its horizon) just
     * below the skyline; 1 slides it down until its top meets the frame's top; −1 lifts it by the margin below the
     * skyline. The sky always covers the top of the frame and the skyline.
     */
    fun placement(pw: Int, ph: Int, ow: Int, oh: Int, skyline: Float, scale: Float, x: Float, y: Float): FloatArray {
        if (pw <= 0 || ph <= 0 || ow <= 0 || oh <= 0) return floatArrayOf(0f, 0f, ow.toFloat(), oh.toFloat())
        val margin = BELOW_SKYLINE * oh
        val bottom = min(oh.toFloat(), skyline.coerceIn(0f, 1f) * oh + margin)
        val s = max(ow.toFloat() / pw, (bottom + margin) / ph) * scale.coerceIn(1f, 4f)
        val w = pw * s
        val h = ph * s
        val left = (ow - w) / 2f + (w - ow) / 2f * -x.coerceIn(-1f, 1f)
        val yy = y.coerceIn(-1f, 1f)
        // Lowest placement: the plate's bottom at `bottom`; it can go down by the extra height or up by the margin.
        val lowestTop = bottom - h
        val top = if (yy >= 0f) lowestTop + (0f - lowestTop) * yy else lowestTop + margin * yy
        return floatArrayOf(left, min(0f, top), left + w, min(0f, top) + h)
    }

    /** Light of a sky: mean colour of its lower third (the horizon), and its overall luminance, all 0..1. */
    class Profile(val horizonR: Float, val horizonG: Float, val horizonB: Float, val luma: Float)

    fun profile(argb: IntArray, w: Int, h: Int, mask: ByteArray? = null): Profile {
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0
        var l = 0.0; var nl = 0
        val y0 = h * 2 / 3
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (mask != null && (mask[i].toInt() and 255) < 128) continue
            val c = argb[i]
            val cr = (c shr 16 and 255) / 255.0
            val cg = (c shr 8 and 255) / 255.0
            val cb = (c and 255) / 255.0
            l += 0.299 * cr + 0.587 * cg + 0.114 * cb; nl++
            if (mask != null || y >= y0) { r += cr; g += cg; b += cb; n++ }
        }
        if (nl == 0) return Profile(0.8f, 0.8f, 0.8f, 0.8f)
        if (n == 0) { n = 1; r = 0.8; g = 0.8; b = 0.8 }
        return Profile((r / n).toFloat(), (g / n).toFloat(), (b / n).toFloat(), (l / nl).toFloat())
    }

    /** Per-channel gains and saturation factor that move the foreground toward the new sky's light; [match] 0..1. */
    class Grade(val gr: Float, val gg: Float, val gb: Float, val saturation: Float)

    /**
     * The automatic colour match: white balance toward the new sky's horizon colour, exposure from the brightness change
     * between the old and new sky, less saturation for dusk / night skies. Changes are capped so people keep a natural
     * skin tone.
     */
    fun grade(newSky: Profile, oldSky: Profile, match: Float): Grade {
        val k = match.coerceIn(0f, 1f)
        val hl = max(1e-3f, (newSky.horizonR + newSky.horizonG + newSky.horizonB) / 3f)
        fun wb(c: Float) = (1f + ((c / hl) - 1f) * 0.45f * k).coerceIn(0.8f, 1.2f)
        val exposure = ((max(0.02f, newSky.luma) / max(0.05f, oldSky.luma)).pow(0.3f)).coerceIn(0.5f, 1.12f)
        val e = 1f + (exposure - 1f) * k
        val dark = ((0.4f - newSky.luma) / 0.4f).coerceIn(0f, 1f)
        val sat = 1f - 0.35f * dark * k
        return Grade(wb(newSky.horizonR) * e, wb(newSky.horizonG) * e, wb(newSky.horizonB) * e, sat)
    }

    /** Box blur of a 0..1 field (two passes), radius [r] pixels. */
    fun blur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        if (r <= 0) return src.copyOf()
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            var acc = 0f
            for (x in -r..r) acc += src[y * w + x.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[y * w + x] = acc / (2 * r + 1)
                acc += src[y * w + (x + r + 1).coerceAtMost(w - 1)] - src[y * w + (x - r).coerceAtLeast(0)]
            }
        }
        for (x in 0 until w) {
            var acc = 0f
            for (y in -r..r) acc += tmp[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = acc / (2 * r + 1)
                acc += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
            }
        }
        return out
    }

    /**
     * Final picture: [photo] (the edited render, [w] × [h]) over [sky] (the new sky already placed at [w] × [h]) through
     * [alpha] (0..1 sky). The foreground gets the [grade] by (1 − alpha), haze of the horizon colour just below the
     * [skyline], and a soft light wrap of the sky along its edges. Returns ARGB.
     */
    fun compose(photo: IntArray, sky: IntArray, alpha: FloatArray, w: Int, h: Int, grade: Grade, newSky: Profile, skyline: Float, match: Float): IntArray {
        val k = match.coerceIn(0f, 1f)
        val wrapR = max(1, (min(w, h) * 0.012f).roundToInt())
        val wrap = blur(alpha, w, h, wrapR)
        val band = max(1f, h * 0.14f)
        val lineY = skyline * h
        val hr = newSky.horizonR * 255f
        val hg = newSky.horizonG * 255f
        val hb = newSky.horizonB * 255f
        val out = IntArray(w * h)
        for (y in 0 until h) {
            // Haze peaks at the skyline and fades over [band] below it and half a band above it (no hard line where
            // foreground above the lowest sky row meets foreground below it).
            val d = (y - lineY) / band
            val haze = 0.3f * k * (if (d >= 0f) 1f - d else 1f + 2f * d).coerceAtLeast(0f)
            for (x in 0 until w) {
                val i = y * w + x
                val a = alpha[i].coerceIn(0f, 1f)
                val c = photo[i]
                var r = (c shr 16 and 255) * grade.gr
                var g = (c shr 8 and 255) * grade.gg
                var b = (c and 255) * grade.gb
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                r = l + (r - l) * grade.saturation
                g = l + (g - l) * grade.saturation
                b = l + (b - l) * grade.saturation
                if (haze > 0f) { r += (hr - r) * haze; g += (hg - g) * haze; b += (hb - b) * haze }
                // Light wrap: the sky's colour bleeds onto foreground edges next to it.
                val lw = ((wrap[i] - a).coerceAtLeast(0f)) * 0.6f * k
                val s = sky[i]
                val sr = (s shr 16 and 255).toFloat()
                val sg = (s shr 8 and 255).toFloat()
                val sb = (s and 255).toFloat()
                r += (sr - r) * lw; g += (sg - g) * lw; b += (sb - b) * lw
                val or = sr * a + r * (1 - a)
                val og = sg * a + g * (1 - a)
                val ob = sb * a + b * (1 - a)
                out[i] = (0xFF shl 24) or (clamp8(or) shl 16) or (clamp8(og) shl 8) or clamp8(ob)
            }
        }
        return out
    }

    private fun clamp8(v: Float) = (v + 0.5f).toInt().coerceIn(0, 255)
}
