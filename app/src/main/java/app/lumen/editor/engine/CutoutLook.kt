package app.lumen.editor.engine

import app.lumen.editor.model.CutoutState

/** Pure rules for the cutout look (background, outline, shadow), kept apart from GL so they can be unit tested. */
object CutoutLook {
    val BACKGROUNDS: List<String> = listOf("keep", "transparent", "color", "gradient", "blur")
    private val MODES = listOf("subject", "portrait")

    // A draft from disk may hold anything; NaN would poison every uniform it reaches.
    private fun unit(v: Float, default: Float, lo: Float = 0f): Float = if (v.isNaN()) default else v.coerceIn(lo, 1f)

    /** Repairs a draft: unknown mode -> subject, unknown background -> keep, feather/blur/outline/shadow 0..1, shift -1..1, angle wrapped, NaN -> default. */
    fun clamp(c: CutoutState): CutoutState {
        val d = CutoutState()
        val angle = if (c.angle.isNaN() || c.angle.isInfinite()) d.angle else ((c.angle % 360f) + 360f) % 360f
        return c.copy(
            mode = if (c.mode in MODES) c.mode else "subject",
            background = if (c.background in BACKGROUNDS) c.background else "keep",
            feather = unit(c.feather, d.feather),
            shift = unit(c.shift, d.shift, lo = -1f),
            blur = unit(c.blur, d.blur),
            outlineWidth = unit(c.outlineWidth, d.outlineWidth),
            shadow = unit(c.shadow, d.shadow),
            angle = angle,
        )
    }

    /** True when the cutout changes nothing in the render (no mask, or background keep with outline 0 and shadow 0). */
    fun isIdentity(c: CutoutState, hasMask: Boolean): Boolean {
        if (!hasMask) return true
        val k = clamp(c)
        return k.background == "keep" && k.outlineWidth <= 0f && k.shadow <= 0f
    }

    /** True when the export should keep alpha (background transparent). */
    fun needsAlpha(c: CutoutState): Boolean = c.background == "transparent"
}
