package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** The edit states of the two extra render passes of sky replacement (design: "three passes"). Pure. */
object SkyPasses {
    /**
     * The new sky gets the photo's global look (adjustments, curves, HSL, selective colour, split toning, filters, effect) plus the chosen
     * sky colour look, so it never looks pasted onto a styled photo. No crop, regions, local points, faces or layers.
     */
    fun plateState(s: EditState): EditState {
        val look = s.sky.look?.let { SkyPresets.byId(it) }?.region
        val a = s.adjust
        val adjust = if (look == null) a else a.copy(
            exposure = add(a.exposure, look.exposure),
            contrast = add(a.contrast, look.contrast),
            highlights = add(a.highlights, look.highlights),
            shadows = add(a.shadows, look.shadows),
            saturation = add(a.saturation, look.saturation),
            temperature = add(a.temperature, look.temperature),
            tint = add(a.tint, look.tint),
            clarity = add(a.clarity, look.clarity),
        )
        return EditState(adjust = adjust, curves = s.curves, hsl = s.hsl, selective = s.selective, splitTone = s.splitTone, filter = s.filter, effect = s.effect)
    }

    /** The sky mask follows the photo's geometry (crop and perspective, liquify, body reshape) and nothing else. */
    fun geometryState(s: EditState): EditState = EditState(crop = s.crop, warp = s.warp, body = s.body)

    private fun add(a: Float, b: Float) = (a + b).coerceIn(-1f, 1f)

}
