package app.lumen.editor.engine

import app.lumen.editor.model.MaskedRegion

/**
 * A sky look: adjustments of a "sky" region, optional adjustments of the rest of the photo ([ground]: the same mask
 * inverted, so the light of the scene matches the sky), and whether a star field is added (night).
 */
class SkyPreset(val id: String, val region: MaskedRegion, val ground: MaskedRegion? = null, val stars: Boolean = false)

/** Day and night sky presets (Chỉnh cảnh → Bầu trời); they only touch the sky (SkyMask), the rest of the photo stays. */
object SkyPresets {
    private fun r(exposure: Float = 0f, contrast: Float = 0f, highlights: Float = 0f, shadows: Float = 0f, saturation: Float = 0f, temperature: Float = 0f, tint: Float = 0f, clarity: Float = 0f) =
        MaskedRegion(kind = "sky", exposure = exposure, contrast = contrast, highlights = highlights, shadows = shadows, saturation = saturation, temperature = temperature, tint = tint, clarity = clarity, feather = 0f)

    private fun g(exposure: Float = 0f, contrast: Float = 0f, highlights: Float = 0f, saturation: Float = 0f, temperature: Float = 0f, tint: Float = 0f) =
        r(exposure = exposure, contrast = contrast, highlights = highlights, saturation = saturation, temperature = temperature, tint = tint).copy(invert = true)

    val ALL = listOf(
        // Clear blue day: deeper, cooler blue, highlights held so white clouds keep their shape.
        SkyPreset("blue", r(exposure = -0.1f, contrast = 0.15f, highlights = -0.3f, saturation = 0.45f, temperature = -0.25f, clarity = 0.2f)),
        // Dramatic clouds: darker, contrasty, lots of cloud detail.
        SkyPreset("clouds", r(exposure = -0.2f, contrast = 0.4f, highlights = -0.5f, shadows = 0.1f, saturation = 0.1f, clarity = 0.6f)),
        // Golden sunset: warm orange-pink.
        SkyPreset("sunset", r(exposure = -0.05f, contrast = 0.1f, saturation = 0.4f, temperature = 0.6f, tint = 0.25f), ground = g(exposure = -0.1f, temperature = 0.25f, tint = 0.05f)),
        // Blue hour: dusk blue, a touch of violet.
        SkyPreset("blue_hour", r(exposure = -0.35f, contrast = 0.1f, saturation = 0.3f, temperature = -0.5f, tint = 0.12f), ground = g(exposure = -0.3f, saturation = -0.1f, temperature = -0.25f)),
        // Starry night: a dark navy sky with a star field.
        SkyPreset("night", r(exposure = -0.95f, contrast = 0.25f, highlights = -0.6f, saturation = 0.2f, temperature = -0.55f, tint = 0.05f), ground = g(exposure = -0.6f, contrast = 0.1f, highlights = -0.3f, saturation = -0.3f, temperature = -0.35f), stars = true),
    )

    fun byId(id: String): SkyPreset? = ALL.firstOrNull { it.id == id }

    /** Id prefix of the star-field picture layer, so switching presets replaces it. */
    const val STARS_LAYER = "sky-stars-"
}
