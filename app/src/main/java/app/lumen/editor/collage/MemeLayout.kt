package app.lumen.editor.collage

import app.lumen.editor.model.MemeCaption
import java.util.Locale

/** Rectangle in canvas fractions (0..1 on both axes). */
data class MemeRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
}

enum class MemeAlign { Left, Center }

/** Default look of a caption box; [maxSize] is the font size as a fraction of the canvas's shorter side. */
data class MemeStyle(
    val color: Long,
    val outline: Boolean,
    val uppercase: Boolean,
    val bold: Boolean,
    val align: MemeAlign,
    val maxSize: Float,
    val outlineColor: Long = 0xFF000000,
    /** Where the text block sits in its box: 0 = top, 0.5 = middle, 1 = bottom. */
    val vAlign: Float = 0.5f,
    /** Serif face (poster titles); memes keep the sans default. */
    val serif: Boolean = false,
)

data class MemeBox(val rect: MemeRect, val style: MemeStyle)

/** Filled (and optionally stroked) rectangle drawn under photos and captions; widths and corners are fractions of the shorter side. */
data class MemeShape(val rect: MemeRect, val fill: Long, val stroke: Long = 0L, val strokeWidth: Float = 0f, val corner: Float = 0f)

data class MemeLayout(val background: Long, val photos: List<MemeRect>, val boxes: List<MemeBox>, val shapes: List<MemeShape> = emptyList())

/** A caption's style after its own overrides are applied. */
data class MemeResolved(val color: Long, val outline: Boolean, val maxSize: Float)

/** Generic meme templates: photo cells, caption boxes and shapes, computed from the canvas aspect only so preview and export match. */
object MemeLayouts {
    val IDS = listOf("meme_classic", "meme_caption", "meme_poster", "meme_choice", "meme_compare", "meme_four", "meme_buttons")

    private const val WHITE = 0xFFFFFFFF
    private const val BLACK = 0xFF000000
    private const val GAP = 0.008f      // separator line, shorter-side units
    private const val PAD = 0.03f

    private fun impact(maxSize: Float, vAlign: Float) = MemeStyle(WHITE, outline = true, uppercase = true, bold = true, align = MemeAlign.Center, maxSize = maxSize, vAlign = vAlign)

    fun compute(id: String, aspect: Float): MemeLayout {
        val a = if (aspect > 0f) aspect else 1f
        // Shorter-side units to canvas fractions, so borders and gaps are even in pixels on any ratio.
        val fx = { d: Float -> if (a >= 1f) d / a else d }
        val fy = { d: Float -> if (a >= 1f) d else d * a }
        return when (id) {
            "meme_caption" -> {
                val band = fy(0.3f).coerceIn(0.15f, 0.4f)
                MemeLayout(
                    WHITE,
                    photos = listOf(MemeRect(0f, band, 1f, 1f)),
                    boxes = listOf(MemeBox(MemeRect(fx(0.05f), fy(0.04f), 1f - fx(0.05f), band - fy(0.04f)), MemeStyle(BLACK, false, false, false, MemeAlign.Left, 0.07f))),
                )
            }
            "meme_poster" -> {
                val photo = MemeRect(fx(0.1f), fy(0.1f), 1f - fx(0.1f), 0.7f)
                val g = 0.018f
                val frame = MemeRect(photo.left - fx(g), photo.top - fy(g), photo.right + fx(g), photo.bottom + fy(g))
                MemeLayout(
                    BLACK,
                    photos = listOf(photo),
                    boxes = listOf(
                        MemeBox(MemeRect(fx(0.06f), frame.bottom + 0.025f, 1f - fx(0.06f), 0.86f), MemeStyle(WHITE, false, true, false, MemeAlign.Center, 0.11f)),
                        MemeBox(MemeRect(fx(0.08f), 0.87f, 1f - fx(0.08f), 0.97f), MemeStyle(WHITE, false, false, false, MemeAlign.Center, 0.045f)),
                    ),
                    shapes = listOf(MemeShape(frame, fill = 0L, stroke = WHITE, strokeWidth = 0.005f)),
                )
            }
            "meme_choice" -> {
                val hx = fx(GAP) / 2f
                val hy = fy(GAP) / 2f
                MemeLayout(
                    WHITE,
                    photos = listOf(MemeRect(0f, 0f, 0.5f - hx, 0.5f - hy), MemeRect(0f, 0.5f + hy, 0.5f - hx, 1f)),
                    boxes = listOf(MemeRect(0f, 0f, 1f, 0.5f - hy), MemeRect(0f, 0.5f + hy, 1f, 1f)).map { row ->
                        MemeBox(MemeRect(0.5f + hx + fx(0.04f), row.top + fy(0.04f), 1f - fx(0.04f), row.bottom - fy(0.04f)), MemeStyle(BLACK, false, false, true, MemeAlign.Center, 0.08f))
                    },
                    shapes = listOf(
                        MemeShape(MemeRect(0f, 0.5f - hy, 1f, 0.5f + hy), BLACK),
                        MemeShape(MemeRect(0.5f - hx, 0f, 0.5f + hx, 1f), BLACK),
                    ),
                )
            }
            "meme_compare" -> {
                val photos = if (a >= 1f) {
                    listOf(MemeRect(0f, 0f, 0.5f - fx(GAP) / 2f, 1f), MemeRect(0.5f + fx(GAP) / 2f, 0f, 1f, 1f))
                } else {
                    listOf(MemeRect(0f, 0f, 1f, 0.5f - fy(GAP) / 2f), MemeRect(0f, 0.5f + fy(GAP) / 2f, 1f, 1f))
                }
                MemeLayout(WHITE, photos, photos.map { p -> MemeBox(MemeRect(p.left + fx(PAD), p.top + fy(PAD), p.right - fx(PAD), p.top + p.height * 0.22f), impact(0.09f, 0f)) })
            }
            "meme_four" -> {
                val hx = fx(GAP) / 2f
                val hy = fy(GAP) / 2f
                val photos = listOf(
                    MemeRect(0f, 0f, 0.5f - hx, 0.5f - hy), MemeRect(0.5f + hx, 0f, 1f, 0.5f - hy),
                    MemeRect(0f, 0.5f + hy, 0.5f - hx, 1f), MemeRect(0.5f + hx, 0.5f + hy, 1f, 1f),
                )
                MemeLayout(WHITE, photos, photos.map { p -> MemeBox(MemeRect(p.left + fx(0.02f), p.bottom - p.height * 0.28f, p.right - fx(0.02f), p.bottom - fy(0.02f)), impact(0.065f, 1f)) })
            }
            "meme_buttons" -> {
                val band = fy(0.42f).coerceIn(0.25f, 0.5f)
                val buttons = listOf(
                    MemeRect(fx(0.06f), fy(0.06f), 0.5f - fx(0.03f), band - fy(0.08f)),
                    MemeRect(0.5f + fx(0.03f), fy(0.06f), 1f - fx(0.06f), band - fy(0.08f)),
                )
                // A darker copy just below each button reads as its raised edge.
                val shadows = buttons.map { b -> MemeShape(MemeRect(b.left, b.top + fy(0.015f), b.right, b.bottom + fy(0.015f)), 0xFF8E1B1B, corner = 0.03f) }
                MemeLayout(
                    0xFFF2F2F2,
                    photos = listOf(MemeRect(0f, band, 1f, 1f)),
                    boxes = buttons.map { b -> MemeBox(MemeRect(b.left + fx(0.025f), b.top + fy(0.025f), b.right - fx(0.025f), b.bottom - fy(0.025f)), MemeStyle(WHITE, false, false, true, MemeAlign.Center, 0.06f)) },
                    shapes = shadows + buttons.map { b -> MemeShape(b, 0xFFE53935, stroke = WHITE, strokeWidth = 0.004f, corner = 0.03f) },
                )
            }
            else -> MemeLayout(
                BLACK,
                photos = listOf(MemeRect(0f, 0f, 1f, 1f)),
                boxes = listOf(
                    MemeBox(MemeRect(fx(PAD), fy(PAD), 1f - fx(PAD), 0.22f), impact(0.12f, 0f)),
                    MemeBox(MemeRect(fx(PAD), 0.78f, 1f - fx(PAD), 1f - fy(PAD)), impact(0.12f, 1f)),
                ),
            )
        }
    }

    /** Image slot shown by photo cell [cell]; cells reuse photos when fewer were picked, -1 when there are none. */
    fun slotFor(cell: Int, photoCount: Int): Int = if (photoCount <= 0) -1 else cell % photoCount

    /** One caption per template box: saved ones first, then the template's defaults. */
    fun captionsFor(existing: List<MemeCaption>, defaults: List<String>): List<MemeCaption> =
        defaults.mapIndexed { i, d -> existing.getOrNull(i) ?: MemeCaption(d) }

    fun resolve(caption: MemeCaption, style: MemeStyle) = MemeResolved(
        color = caption.color ?: style.color,
        outline = caption.outline ?: style.outline,
        maxSize = style.maxSize * caption.scale.coerceIn(0.4f, 1.6f),
    )

    fun displayText(text: String, style: MemeStyle): String = if (style.uppercase) text.uppercase(Locale.ROOT) else text

    /** Topmost caption box under a canvas-fraction point. */
    fun boxAt(layout: MemeLayout, x: Float, y: Float): Int? = layout.boxes.indices.lastOrNull { layout.boxes[it].rect.contains(x, y) }

    fun photoAt(layout: MemeLayout, x: Float, y: Float): Int? = layout.photos.indices.lastOrNull { layout.photos[it].contains(x, y) }
}
