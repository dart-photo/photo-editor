package app.lumen.editor.engine

import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.Stroke
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure-Kotlin region masks in SOURCE uv space; [weight] mirrors regionWeight() in the develop shader. */
object RegionMask {
    /** Brush mask texture side; the (up to 4) regions share one RGBA texture, one channel each. */
    const val TEX = 256

    private const val MIN_RADIUS = 0.02f
    private const val MAX_RADIUS = 1.5f
    private const val MIN_POS = -0.5f
    private const val MAX_POS = 1.5f
    private const val MIN_WIDTH = 0.002f
    private const val MAX_WIDTH = 0.3f
    private val KINDS = setOf("radial", "linear", "brush", "subject", "sky")

    // A NaN or infinity from a corrupt draft falls back instead of reaching the shader.
    private fun fix(v: Float, lo: Float, hi: Float, fallback: Float) = if (!v.isFinite()) fallback else min(hi, max(lo, v))

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = min(1f, max(0f, (x - e0) / (e1 - e0)))
        return t * t * (3f - 2f * t)
    }

    /** Repairs a draft region: unknown kind -> "radial", radii 0.02..1.5, feather 0..1, adjustments -1..1, NaN -> default, positions -0.5..1.5. */
    fun clamp(r: MaskedRegion): MaskedRegion {
        val d = MaskedRegion()
        return r.copy(
            kind = if (r.kind in KINDS) r.kind else "radial",
            x = fix(r.x, MIN_POS, MAX_POS, d.x),
            y = fix(r.y, MIN_POS, MAX_POS, d.y),
            x2 = fix(r.x2, MIN_POS, MAX_POS, d.x2),
            y2 = fix(r.y2, MIN_POS, MAX_POS, d.y2),
            rx = fix(r.rx, MIN_RADIUS, MAX_RADIUS, d.rx),
            ry = fix(r.ry, MIN_RADIUS, MAX_RADIUS, d.ry),
            rotation = if (r.rotation.isFinite()) r.rotation else d.rotation,
            feather = fix(r.feather, 0f, 1f, d.feather),
            exposure = fix(r.exposure, -1f, 1f, 0f),
            contrast = fix(r.contrast, -1f, 1f, 0f),
            highlights = fix(r.highlights, -1f, 1f, 0f),
            shadows = fix(r.shadows, -1f, 1f, 0f),
            saturation = fix(r.saturation, -1f, 1f, 0f),
            temperature = fix(r.temperature, -1f, 1f, 0f),
            tint = fix(r.tint, -1f, 1f, 0f),
            clarity = fix(r.clarity, -1f, 1f, 0f),
            filter = fix(r.filter, -1f, 1f, 0f),
        )
    }

    /** Repaired list, at most [MaskedRegion.MAX] (keep the first). */
    fun clampAll(list: List<MaskedRegion>): List<MaskedRegion> = list.take(MaskedRegion.MAX).map(::clamp)

    /** Source uv -> short-side units, so circles stay round on any aspect (same as uSrcSize / uShort in the shader). */
    private fun scaleX(aspect: Float) = if (aspect >= 1f) aspect else 1f
    private fun scaleY(aspect: Float) = if (aspect >= 1f) 1f else 1f / aspect

    private fun safeAspect(a: Float) = if (a.isNaN() || a <= 0f || a.isInfinite()) 1f else a

    /** Pulls one channel of a [rasterize] result out as a TEX×TEX float mask 0..1. */
    fun channel(rgba: ByteArray, ch: Int): FloatArray {
        val out = FloatArray(TEX * TEX)
        for (i in out.indices) out[i] = (rgba[i * 4 + ch].toInt() and 0xFF) / 255f
        return out
    }

    private fun sampleMask(mask: FloatArray, u: Float, v: Float): Float {
        // Bilinear with texel centres at (i + 0.5), edge clamped: what GL_LINEAR + CLAMP_TO_EDGE does.
        val fx = u * TEX - 0.5f
        val fy = v * TEX - 0.5f
        val x0 = floor(fx)
        val y0 = floor(fy)
        val tx = fx - x0
        val ty = fy - y0
        fun at(x: Int, y: Int) = mask[y.coerceIn(0, TEX - 1) * TEX + x.coerceIn(0, TEX - 1)]
        val xi = x0.toInt()
        val yi = y0.toInt()
        val top = at(xi, yi) * (1f - tx) + at(xi + 1, yi) * tx
        val bottom = at(xi, yi + 1) * (1f - tx) + at(xi + 1, yi + 1) * tx
        return top * (1f - ty) + bottom * ty
    }

    /**
     * Weight 0..1 of a region at source uv (same formula as the shader): radial = 1 inside the ellipse, smooth fade over `feather` × radius outside;
     * linear = 1 before (x, y), smooth fade to 0 at (x2, y2) along that direction; brush = value of the rasterised mask; invert -> 1 - w.
     * subject = the cutout mask value at the point ([subject], 0..1; null = no cutout mask -> weight 0, even inverted), invert -> background.
     * Distances use the source aspect (width / height).
     */
    fun weight(r: MaskedRegion, u: Float, v: Float, srcAspect: Float, brushMask: FloatArray? = null, subject: Float? = null): Float {
        if (r.kind == "subject" && subject == null) return 0f
        val aspect = safeAspect(srcAspect)
        val sx = scaleX(aspect)
        val sy = scaleY(aspect)
        val w: Float = when (r.kind) {
            "subject" -> min(1f, max(0f, subject ?: 0f))
            // A sky region's mask is filled into its brush channel (rasterize), so both read the same way.
            "brush", "sky" -> if (brushMask != null && brushMask.size >= TEX * TEX) sampleMask(brushMask, u, v) else 0f
            "linear" -> {
                val ax = (u - r.x) * sx
                val ay = (v - r.y) * sy
                val dx = (r.x2 - r.x) * sx
                val dy = (r.y2 - r.y) * sy
                // A zero-length gradient would divide by zero; 0.01 makes it a near-hard edge instead.
                val len = max(sqrt(dx * dx + dy * dy), 0.01f)
                val t = (ax * dx + ay * dy) / (len * len)
                1f - smooth(0f, 1f, t)
            }
            else -> {
                val dx = (u - r.x) * sx
                val dy = (v - r.y) * sy
                val a = (r.rotation * (PI / 180.0)).toFloat()
                val c = cos(a)
                val s = sin(a)
                val lx = (c * dx + s * dy) / max(r.rx, MIN_RADIUS)
                val ly = (-s * dx + c * dy) / max(r.ry, MIN_RADIUS)
                val q = sqrt(lx * lx + ly * ly)
                1f - smooth(1f, 1f + max(r.feather, 0.01f), q)
            }
        }
        return if (r.invert) 1f - w else w
    }

    /**
     * Multiplier of the filter strength at a point, mirrors regionFilterScale() in the shader: clamp(1 + Σ weightᵢ · filterᵢ, 0, 2).
     * [brushMasks] = per-region channels from [channel] (index = region index); [subject] = cutout mask value or null when there is none.
     */
    fun filterScale(
        regions: List<MaskedRegion>, u: Float, v: Float, srcAspect: Float,
        brushMasks: List<FloatArray?>? = null, subject: Float? = null,
    ): Float {
        var k = 1f
        for ((i, r) in regions.take(MaskedRegion.MAX).withIndex()) {
            if (r.filter == 0f) continue
            k += weight(r, u, v, srcAspect, brushMasks?.getOrNull(i), subject) * r.filter
        }
        return min(2f, max(0f, k))
    }

    /** RGBA bytes TEX×TEX×4: channel i = brush mask of region i, or its sky mask (0 for other regions). Round soft dabs along each stroke; "eraser" strokes subtract. */
    fun rasterize(regions: List<MaskedRegion>, srcAspect: Float, masks: (String) -> app.lumen.editor.engine.ai.Mask? = { null }): ByteArray {
        val out = ByteArray(TEX * TEX * 4)
        val aspect = safeAspect(srcAspect)
        for ((ch, r) in regions.take(MaskedRegion.MAX).withIndex()) {
            if (r.kind == "sky") {
                // The sky mask, resampled onto the channel; a missing mask leaves the channel empty (weight 0).
                val m = r.maskId?.let(masks) ?: continue
                for (y in 0 until TEX) for (x in 0 until TEX) {
                    val v = SkyMask.sample(m, (x + 0.5f) / TEX, (y + 0.5f) / TEX)
                    out[(y * TEX + x) * 4 + ch] = (v * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                }
                continue
            }
            if (r.kind != "brush") continue
            for (s in r.strokes) rasterStroke(out, ch, s, aspect)
        }
        return out
    }

    private fun rasterStroke(out: ByteArray, ch: Int, s: Stroke, aspect: Float) {
        val erase = s.brush == "eraser"
        val w = if (s.width.isNaN()) 0.05f else min(MAX_WIDTH, max(MIN_WIDTH, s.width))
        // Width is a fraction of the SOURCE short side; convert to uv per axis so dabs stay round in the image.
        val ruvX = if (aspect >= 1f) w / 2f / aspect else w / 2f
        val ruvY = if (aspect >= 1f) w / 2f else w / 2f * aspect
        val rx = max(ruvX * TEX, 0.75f)
        val ry = max(ruvY * TEX, 0.75f)
        val step = max(1f, min(rx, ry) * 0.4f)
        var px = Float.NaN
        var py = Float.NaN
        var i = 0
        while (i + 1 < s.points.size) {
            val x = s.points[i] * TEX
            val y = s.points[i + 1] * TEX
            i += 2
            if (!x.isFinite() || !y.isFinite()) continue
            if (px.isNaN()) {
                dab(out, ch, x, y, rx, ry, erase)
            } else {
                val dx = x - px
                val dy = y - py
                // Cap the dab count so a wild out-of-range point cannot stall the GL thread.
                val n = min(4096, max(1, ceil(sqrt(dx * dx + dy * dy) / step).toInt()))
                for (k in 1..n) dab(out, ch, px + dx * k / n, py + dy * k / n, rx, ry, erase)
            }
            px = x
            py = y
        }
    }

    private fun dab(out: ByteArray, ch: Int, cx: Float, cy: Float, rx: Float, ry: Float, erase: Boolean) {
        if (cx < -TEX.toFloat() || cx > 2f * TEX || cy < -TEX.toFloat() || cy > 2f * TEX) return
        val y0 = max(0, floor(cy - ry).toInt())
        val y1 = min(TEX - 1, ceil(cy + ry).toInt())
        val x0 = max(0, floor(cx - rx).toInt())
        val x1 = min(TEX - 1, ceil(cx + rx).toInt())
        for (y in y0..y1) {
            val ny = (y + 0.5f - cy) / ry
            for (x in x0..x1) {
                val nx = (x + 0.5f - cx) / rx
                val d = sqrt(nx * nx + ny * ny)
                if (d >= 1f) continue
                // Solid core with a soft rim, so painted regions blend instead of showing a hard edge.
                val f = 1f - smooth(0.4f, 1f, d)
                val idx = (y * TEX + x) * 4 + ch
                val cur = out[idx].toInt() and 0xFF
                val next = if (erase) cur * (1f - f) else max(cur.toFloat(), f * 255f)
                out[idx] = (next + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
    }
}
