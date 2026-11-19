package app.lumen.editor.collage

import kotlin.math.abs
import kotlin.math.ln

object TemplateRanking {
    /** Orders templates so cells best match the photos' aspect ratios (w/h), best first. */
    fun rank(templates: List<CollageTemplates.Template>, aspects: List<Float>, canvasAspect: Float): List<CollageTemplates.Template> {
        fun score(t: CollageTemplates.Template): Double = CollageLayout.compute(t.root).cells.sumOf { c ->
            val photo = aspects.getOrNull(c.slot)?.takeIf { it > 0f } ?: return@sumOf 0.0
            val cell = c.width * canvasAspect / c.height.coerceAtLeast(1e-6f)
            abs(ln((cell / photo).coerceAtLeast(1e-6f).toDouble()))
        }
        // sortedBy is stable, so equal scores keep the built-in order.
        return templates.sortedBy { score(it) }
    }
}
