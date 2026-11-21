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

/**
 * Filled (and optionally stroked) rectangle; widths and corners are fractions of the shorter side. Drawn under the photos,
 * or over them (still under the captions) when [onTop], e.g. a badge that straddles two photos.
 */
data class MemeShape(
    val rect: MemeRect,
    val fill: Long,
    val stroke: Long = 0L,
    val strokeWidth: Float = 0f,
    val corner: Float = 0f,
    val onTop: Boolean = false,
)

data class MemeLayout(val background: Long, val photos: List<MemeRect>, val boxes: List<MemeBox>, val shapes: List<MemeShape> = emptyList())

/** A caption's style after its own overrides are applied. */
data class MemeResolved(val color: Long, val outline: Boolean, val maxSize: Float)

/** Generic meme templates: photo cells, caption boxes and shapes, computed from the canvas aspect only so preview and export match. */
object MemeLayouts {
    val IDS = listOf(
        "meme_classic", "meme_caption", "meme_nobody", "meme_poster", "meme_choice", "meme_levels", "meme_compare", "meme_vs",
        "meme_labels", "meme_post", "meme_strip", "meme_four", "meme_chart", "meme_buttons",
    )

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
            // "Nobody: / Me:": two short left-aligned lines on a white band above the photo.
            "meme_nobody" -> {
                val band = fy(0.32f).coerceIn(0.16f, 0.42f)
                val mid = band / 2f
                val style = MemeStyle(BLACK, false, false, false, MemeAlign.Left, 0.065f)
                MemeLayout(
                    WHITE,
                    photos = listOf(MemeRect(0f, band, 1f, 1f)),
                    boxes = listOf(
                        MemeBox(MemeRect(fx(0.05f), fy(0.03f), 1f - fx(0.05f), mid), style),
                        MemeBox(MemeRect(fx(0.05f), mid, 1f - fx(0.05f), band - fy(0.03f)), style),
                    ),
                )
            }
            // Escalation ("expanding brain"): four rows, caption on the left, photo on the right, separated by lines.
            "meme_levels" -> {
                val g = fy(GAP)
                val hx = fx(GAP) / 2f
                val h = (1f - 3f * g) / 4f
                val rows = (0 until 4).map { i -> MemeRect(0f, i * (h + g), 1f, i * (h + g) + h) }
                MemeLayout(
                    WHITE,
                    photos = rows.map { MemeRect(0.5f + hx, it.top, 1f, it.bottom) },
                    boxes = rows.map { r ->
                        MemeBox(MemeRect(fx(0.04f), r.top + fy(0.015f), 0.5f - hx - fx(0.04f), r.bottom - fy(0.015f)), MemeStyle(BLACK, false, false, true, MemeAlign.Center, 0.06f))
                    },
                    shapes = (0 until 3).map { i -> MemeShape(MemeRect(0f, rows[i].bottom, 1f, rows[i + 1].top), BLACK) } +
                        MemeShape(MemeRect(0.5f - hx, 0f, 0.5f + hx, 1f), BLACK),
                )
            }
            // Versus: two photos side by side, a name under each and a round VS badge between them.
            "meme_vs" -> {
                val hx = fx(GAP) / 2f
                val split = 0.82f
                val photos = listOf(MemeRect(0f, 0f, 0.5f - hx, split), MemeRect(0.5f + hx, 0f, 1f, split))
                val r = 0.11f
                val badge = MemeRect(0.5f - fx(r), split / 2f - fy(r), 0.5f + fx(r), split / 2f + fy(r))
                MemeLayout(
                    BLACK,
                    photos = photos,
                    boxes = photos.map { p -> MemeBox(MemeRect(p.left + fx(0.02f), split + fy(0.015f), p.right - fx(0.02f), 1f - fy(0.015f)), impact(0.07f, 0.5f)) } +
                        MemeBox(MemeRect(badge.left + fx(0.02f), badge.top + fy(0.03f), badge.right - fx(0.02f), badge.bottom - fy(0.03f)), impact(0.09f, 0.5f)),
                    shapes = listOf(MemeShape(badge, 0xFFE53935, stroke = WHITE, strokeWidth = 0.006f, corner = r, onTop = true)),
                )
            }
            // Labels ("distracted boyfriend" style): one photo, three captions to drag onto the people or things in it.
            "meme_labels" -> MemeLayout(
                BLACK,
                photos = listOf(MemeRect(0f, 0f, 1f, 1f)),
                boxes = listOf(
                    MemeRect(fx(PAD), 0.55f, 0.33f, 0.75f),
                    MemeRect(0.35f, 0.15f, 0.65f, 0.33f),
                    MemeRect(0.67f, 0.5f, 1f - fx(PAD), 0.7f),
                ).map { MemeBox(it, impact(0.07f, 0.5f)) },
            )
            // Social post: round avatar, name, handle and post text above the photo.
            "meme_post" -> {
                val m = 0.05f
                val s = 0.11f
                val avatar = MemeRect(fx(m), fy(m), fx(m) + fx(s), fy(m) + fy(s))
                val textLeft = avatar.right + fx(0.03f)
                val bodyTop = avatar.bottom + fy(0.03f)
                val bodyBottom = bodyTop + fy(0.2f)
                MemeLayout(
                    WHITE,
                    photos = listOf(MemeRect(fx(m), bodyBottom + fy(0.02f), 1f - fx(m), 1f - fy(m))),
                    boxes = listOf(
                        MemeBox(MemeRect(textLeft, avatar.top, 1f - fx(m), avatar.centerY), MemeStyle(BLACK, false, false, true, MemeAlign.Left, 0.045f)),
                        MemeBox(MemeRect(textLeft, avatar.centerY, 1f - fx(m), avatar.bottom), MemeStyle(0xFF657786, false, false, false, MemeAlign.Left, 0.035f)),
                        MemeBox(MemeRect(fx(m), bodyTop, 1f - fx(m), bodyBottom), MemeStyle(BLACK, false, false, false, MemeAlign.Left, 0.055f, vAlign = 0f)),
                    ),
                    shapes = listOf(MemeShape(avatar, 0xFFB0BEC5, corner = s / 2f)),
                )
            }
            // Three-panel comic strip: left to right on wide canvases, top to bottom on tall ones; a caption bar above each photo.
            "meme_strip" -> {
                val panels = if (a >= 1f) {
                    val g = fx(GAP)
                    val w = (1f - 2f * g) / 3f
                    (0 until 3).map { i -> MemeRect(i * (w + g), 0f, i * (w + g) + w, 1f) }
                } else {
                    val g = fy(GAP)
                    val h = (1f - 2f * g) / 3f
                    (0 until 3).map { i -> MemeRect(0f, i * (h + g), 1f, i * (h + g) + h) }
                }
                val bars = panels.map { p -> MemeRect(p.left, p.top, p.right, p.top + p.height * if (a >= 1f) 0.16f else 0.24f) }
                MemeLayout(
                    BLACK,
                    photos = panels.zip(bars) { p, b -> MemeRect(p.left, b.bottom, p.right, p.bottom) },
                    boxes = bars.map { b -> MemeBox(MemeRect(b.left + fx(0.02f), b.top + fy(0.01f), b.right - fx(0.02f), b.bottom - fy(0.01f)), MemeStyle(BLACK, false, false, true, MemeAlign.Center, 0.05f)) },
                    shapes = bars.map { MemeShape(it, WHITE) },
                )
            }
            // Alignment chart: 3 × 3 grid, a label at the bottom of each cell.
            "meme_chart" -> {
                val gx = fx(GAP)
                val gy = fy(GAP)
                val w = (1f - 2f * gx) / 3f
                val h = (1f - 2f * gy) / 3f
                val photos = (0 until 9).map { i ->
                    val c = i % 3
                    val r = i / 3
                    MemeRect(c * (w + gx), r * (h + gy), c * (w + gx) + w, r * (h + gy) + h)
                }
                MemeLayout(BLACK, photos, photos.map { p -> MemeBox(MemeRect(p.left + fx(0.01f), p.bottom - p.height * 0.3f, p.right - fx(0.01f), p.bottom - fy(0.01f)), impact(0.04f, 1f)) })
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
