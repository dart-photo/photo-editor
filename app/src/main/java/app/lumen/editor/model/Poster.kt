package app.lumen.editor.model

import kotlinx.serialization.Serializable

/** Rectangle in canvas fractions; short names keep saved template JSON small. */
@Serializable
data class PosterRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    fun contains(x: Float, y: Float) = x in l..r && y in t..b
}

/** Photo cell: [mask] rect | round | ellipse | arch; [corner] and [strokeWidth] are fractions of the shorter side. */
@Serializable
data class PosterCell(val rect: PosterRect, val mask: String = "rect", val corner: Float = 0f, val stroke: Long = 0L, val strokeWidth: Float = 0f)

/**
 * Text box: built-in templates name their default text by [key] (a localised string), saved ones carry [text].
 * [size] = largest font size as a fraction of the shorter side; [align] left | center.
 */
@Serializable
data class PosterText(
    val rect: PosterRect,
    val key: String = "",
    val text: String = "",
    val color: Long = 0xFF000000,
    val size: Float = 0.06f,
    val bold: Boolean = false,
    val serif: Boolean = false,
    val uppercase: Boolean = false,
    val align: String = "center",
    val vAlign: Float = 0.5f,
    val outline: Boolean = false,
)

/** Decorative shape: [kind] rect | ellipse | line (from the rect's top-left to its bottom-right). */
@Serializable
data class PosterShape(val rect: PosterRect, val kind: String = "rect", val fill: Long = 0L, val stroke: Long = 0L, val strokeWidth: Float = 0f, val corner: Float = 0f)

/**
 * Poster template (13 E1): fixed canvas ratio, background (vertical gradient when [background2] is not 0), shapes under the
 * photos, photo cells, shapes over the photos, then text boxes on top.
 */
@Serializable
data class PosterTemplate(
    val id: String,
    val name: String = "",
    val aspectW: Int = 3,
    val aspectH: Int = 4,
    val background: Long = 0xFFFFFFFF,
    val background2: Long = 0L,
    val shapes: List<PosterShape> = emptyList(),
    val cells: List<PosterCell> = emptyList(),
    val overShapes: List<PosterShape> = emptyList(),
    val texts: List<PosterText> = emptyList(),
)
