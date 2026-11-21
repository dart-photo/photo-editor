package app.lumen.editor.engine

import app.lumen.editor.model.CutoutState

/** Pure rules for the cutout look (background, outline, shadow), kept apart from GL so they can be unit tested. */
object CutoutLook {
    val BACKGROUNDS: List<String> = listOf("keep", "transparent", "color", "gradient", "blur", "image")
    /** The index is what the shader receives, so keep the order in step with cutoutCover in Shaders.kt. */
    val STYLES: List<String> = listOf("solid", "dashed", "glow", "double", "pencil", "dots")
    private val MODES = listOf("subject", "portrait")

    // A draft from disk may hold anything; NaN would poison every uniform it reaches.
    private fun unit(v: Float, default: Float, lo: Float = 0f, hi: Float = 1f): Float =
        if (v.isNaN()) default else v.coerceIn(lo, hi)

    /** Repairs a draft: unknown mode -> subject, unknown background -> keep, unknown style -> solid, 0..1 fields clamped, shift -1..1, shadow offset -0.1..0.1, angle wrapped, NaN -> default. */
    fun clamp(c: CutoutState): CutoutState {
        val d = CutoutState()
        val angle = if (c.angle.isNaN() || c.angle.isInfinite()) d.angle else ((c.angle % 360f) + 360f) % 360f
        return c.copy(
            mode = if (c.mode in MODES) c.mode else "subject",
            // A photo background without its photo (lost source) falls back to keeping the original.
            background = if (c.background in BACKGROUNDS && !(c.background == "image" && c.bgImage == null)) c.background else "keep",
            feather = unit(c.feather, d.feather),
            shift = unit(c.shift, d.shift, lo = -1f),
            blur = unit(c.blur, d.blur),
            outlineWidth = unit(c.outlineWidth, d.outlineWidth),
            shadow = unit(c.shadow, d.shadow),
            angle = angle,
            outlineStyle = if (c.outlineStyle in STYLES) c.outlineStyle else "solid",
            outline2Width = unit(c.outline2Width, d.outline2Width),
            shadowX = unit(c.shadowX, d.shadowX, lo = -0.1f, hi = 0.1f),
            shadowY = unit(c.shadowY, d.shadowY, lo = -0.1f, hi = 0.1f),
            shadowBlur = unit(c.shadowBlur, d.shadowBlur),
            edgeSmooth = unit(c.edgeSmooth, d.edgeSmooth),
            hairRefine = unit(c.hairRefine, d.hairRefine),
            bgScale = unit(c.bgScale, d.bgScale, lo = BackgroundPlate.MIN_SCALE, hi = BackgroundPlate.MAX_SCALE),
            bgX = unit(c.bgX, d.bgX, lo = -1f),
            bgY = unit(c.bgY, d.bgY, lo = -1f),
        )
    }

    /** True when the cutout changes nothing in the render (no mask, or background keep with both outlines 0 and shadow 0). */
    fun isIdentity(c: CutoutState, hasMask: Boolean): Boolean {
        if (!hasMask) return true
        val k = clamp(c)
        return k.background == "keep" && k.outlineWidth <= 0f && k.outline2Width <= 0f && k.shadow <= 0f
    }

    /** True when the export should keep alpha (background transparent). */
    fun needsAlpha(c: CutoutState): Boolean = c.background == "transparent"

    /** Outline width as a fraction of the output short side at slider value 1 (both outlines). */
    const val OUTLINE_SCALE = 0.02f

    fun styleIndex(style: String): Int = STYLES.indexOf(style).coerceAtLeast(0)

    /** Space between the first band and the second outline: the "double" look keeps a thin gap, the rest none. */
    fun outlineGap(style: String, w1: Float): Float = if (style == "double") 0.15f * w1 else 0f

    // Everything below mirrors cutoutCover / cutEdge in the cutout block of Shaders.kt (same maths, distances in output pixels).

    /** One-pixel antialiased step: 0 at x <= -0.5, 1 at x >= 0.5. */
    fun edge(x: Float): Float = (x + 0.5f).coerceIn(0f, 1f)

    /** A plain band [start, start + w] at distance [d] outside the subject (the second outline). */
    fun bandCoverage(d: Float, start: Float, w: Float): Float {
        if (d <= 0f || w <= 0f) return 0f
        return edge(d - start) * edge(start + w - d)
    }

    /**
     * Coverage 0..1 of the first outline at distance [d] outside the subject (0 inside it). [turn] 0..1 is the angle around
     * the subject centroid, [count] the number of dashes / dots around the outline and [cellLen] the length of one of them
     * along it; [noiseA] / [noiseB] are 0..1 hashes of the output position (pencil only).
     */
    fun outlineCoverage(
        style: String, d: Float, w: Float, turn: Float, count: Float, cellLen: Float, noiseA: Float, noiseB: Float,
    ): Float {
        if (d <= 0f || w <= 0f) return 0f
        return when (style) {
            "glow" -> if (d < w) (1f - d / w).let { it * it } else 0f
            "double" -> maxOf(edge(w / 3f - d), edge(d - 2f * w / 3f) * edge(w - d))
            "pencil" -> edge(w * (0.8f + 0.4f * noiseA) - d) * (if (noiseB > 0.3f) 1f else 0.55f)
            "dots" -> {
                val u = (fract(turn * count) - 0.5f) * cellLen
                val v = d - 0.5f * w
                edge(0.5f * w - kotlin.math.sqrt(u * u + v * v))
            }
            "dashed" -> edge(w - d) * (if (fract(turn * count) < 0.5f) 1f else 0f)
            else -> edge(w - d)
        }
    }

    private fun fract(x: Float): Float = x - kotlin.math.floor(x)
}
