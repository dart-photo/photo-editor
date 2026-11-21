package app.lumen.editor.engine

import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.TextLayer
import app.lumen.editor.model.Watermark

/** Places a saved watermark (13 D5) as ordinary layers, so the editor and batch edit draw it with LayerRenderer. Pure. */
object WatermarkMath {
    val CORNERS = listOf("tl", "tr", "bl", "br", "center")

    /** Text size (fraction of the short side) per unit of logo width. */
    const val TEXT_RATIO = 0.25f

    private fun fix(v: Float, lo: Float, hi: Float, default: Float) = if (v.isNaN()) default else v.coerceIn(lo, hi)

    fun clamp(w: Watermark): Watermark = w.copy(
        corner = if (w.corner in CORNERS) w.corner else "br",
        opacity = fix(w.opacity, 0f, 1f, 0.8f),
        size = fix(w.size, 0.05f, 0.6f, 0.25f),
        margin = fix(w.margin, 0f, 0.2f, 0.04f),
    )

    /**
     * Layers for [raw] on an output of [aspect] = width / height. [logoPath] is the logo's path as the layer will load it
     * (null = no logo). [measure] gives each layer's normalised half extents. Logo above the text at every corner.
     */
    fun layers(raw: Watermark, logoPath: String?, aspect: Float, newId: () -> String, measure: (Layer) -> LayerMath.Extent): List<Layer> {
        val w = clamp(raw)
        val a = if (aspect.isNaN() || aspect <= 0f) 1f else aspect
        // Margin is relative to the short side; convert to each axis.
        val mx = if (a >= 1f) w.margin / a else w.margin
        val my = if (a >= 1f) w.margin else w.margin * a
        val gap = my * 0.5f
        val left = w.corner == "tl" || w.corner == "bl"
        val right = w.corner == "tr" || w.corner == "br"
        val align = if (left) 0 else if (right) 2 else 1
        val logo = logoPath?.let { ImageLayer(id = newId(), source = it, scale = w.size, opacity = w.opacity) }
        val text = if (w.text.isBlank()) null else TextLayer(
            id = newId(), text = w.text, color = w.color, align = align, shadow = 0.3f,
            scale = (w.size * TEXT_RATIO).coerceIn(0.02f, 0.5f), opacity = w.opacity,
        )
        val parts = listOfNotNull(logo, text)
        if (parts.isEmpty()) return emptyList()
        val ext = parts.map { measure(it) }
        val total = ext.sumOf { 2.0 * it.hh }.toFloat() + gap * (parts.size - 1)
        var top = when (w.corner) {
            "tl", "tr" -> my
            "center" -> 0.5f - total / 2f
            else -> 1f - my - total
        }
        return parts.mapIndexed { i, layer ->
            val e = ext[i]
            val cx = when {
                left -> mx + e.hw
                right -> 1f - mx - e.hw
                else -> 0.5f
            }
            val cy = top + e.hh
            top += 2f * e.hh + gap
            when (layer) {
                is ImageLayer -> layer.copy(cx = cx, cy = cy)
                is TextLayer -> layer.copy(cx = cx, cy = cy)
                else -> layer
            }
        }
    }
}
