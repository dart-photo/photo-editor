package app.lumen.editor.collage

import app.lumen.editor.model.PosterCell
import app.lumen.editor.model.PosterRect
import app.lumen.editor.model.PosterShape
import app.lumen.editor.model.PosterTemplate
import app.lumen.editor.model.PosterText

/** The 10 built-in poster templates (13 E1, own designs) and helpers shared by the renderer, picker and store. Pure. */
object PosterTemplates {
    val MASKS = setOf("rect", "round", "ellipse", "arch")
    val SHAPES = setOf("rect", "ellipse", "line")

    private fun r(l: Float, t: Float, r: Float, b: Float) = PosterRect(l, t, r, b)

    private const val WHITE = 0xFFFFFFFF
    private const val BLACK = 0xFF000000

    val BUILT_IN: List<PosterTemplate> = listOf(
        // Travel: big rounded photo, serif title, a thin rule above the date.
        PosterTemplate(
            "poster_travel", aspectW = 3, aspectH = 4, background = 0xFFF4EDE1,
            cells = listOf(PosterCell(r(0.06f, 0.045f, 0.94f, 0.62f), "round", corner = 0.025f)),
            shapes = listOf(PosterShape(r(0.38f, 0.885f, 0.62f, 0.885f), "line", stroke = 0xFF2E2A26, strokeWidth = 0.004f)),
            texts = listOf(
                PosterText(r(0.06f, 0.645f, 0.94f, 0.78f), "title", color = 0xFF2E2A26, size = 0.11f, bold = true, serif = true),
                PosterText(r(0.1f, 0.785f, 0.9f, 0.86f), "subtitle", color = 0xFF5C554D, size = 0.045f),
                PosterText(r(0.1f, 0.9f, 0.9f, 0.96f), "date", color = 0xFF2E2A26, size = 0.035f, uppercase = true),
            ),
        ),
        // Birthday: round photo with a white ring, soft bubbles bleeding off the corners.
        PosterTemplate(
            "poster_birthday", aspectW = 3, aspectH = 4, background = 0xFFFFD6E0,
            shapes = listOf(
                PosterShape(r(-0.12f, -0.08f, 0.32f, 0.25f), "ellipse", fill = 0xFFFF8FAB),
                PosterShape(r(0.72f, 0.8f, 1.16f, 1.13f), "ellipse", fill = 0xFFFFB3C6),
                PosterShape(r(0.8f, 0.1f, 0.9f, 0.175f), "ellipse", fill = 0xFFFFFFFF),
                PosterShape(r(0.08f, 0.7f, 0.14f, 0.745f), "ellipse", fill = 0xFFC9184A),
            ),
            cells = listOf(PosterCell(r(0.2f, 0.2f, 0.8f, 0.65f), "ellipse", stroke = WHITE, strokeWidth = 0.02f)),
            texts = listOf(
                PosterText(r(0.06f, 0.04f, 0.94f, 0.18f), "birthday", color = 0xFFC9184A, size = 0.1f, bold = true),
                PosterText(r(0.1f, 0.68f, 0.9f, 0.8f), "name", color = 0xFF590D22, size = 0.09f, serif = true, bold = true),
                PosterText(r(0.1f, 0.82f, 0.9f, 0.9f), "date", color = 0xFF590D22, size = 0.04f),
            ),
        ),
        // Sale: photo on black, yellow band, red round badge over the photo edge.
        PosterTemplate(
            "poster_sale", aspectW = 4, aspectH = 5, background = 0xFF111111,
            shapes = listOf(PosterShape(r(0f, 0.6f, 1f, 1f), fill = 0xFFFFD60A)),
            cells = listOf(PosterCell(r(0f, 0f, 1f, 0.6f))),
            overShapes = listOf(PosterShape(r(0.66f, 0.47f, 0.94f, 0.695f), "ellipse", fill = 0xFFE63946, stroke = WHITE, strokeWidth = 0.008f)),
            texts = listOf(
                PosterText(r(0.68f, 0.51f, 0.92f, 0.655f), "sale_badge", color = WHITE, size = 0.08f, bold = true),
                PosterText(r(0.06f, 0.71f, 0.64f, 0.84f), "sale", color = BLACK, size = 0.13f, bold = true, uppercase = true, align = "left"),
                PosterText(r(0.06f, 0.85f, 0.94f, 0.95f), "sale_sub", color = 0xFF222222, size = 0.045f, align = "left"),
            ),
        ),
        // Quote: full-bleed photo under a dark rounded card.
        PosterTemplate(
            "poster_quote", aspectW = 1, aspectH = 1, background = BLACK,
            cells = listOf(PosterCell(r(0f, 0f, 1f, 1f))),
            overShapes = listOf(PosterShape(r(0.08f, 0.55f, 0.92f, 0.92f), fill = 0x99000000, corner = 0.025f)),
            texts = listOf(
                PosterText(r(0.12f, 0.58f, 0.88f, 0.82f), "quote", color = WHITE, size = 0.07f, serif = true),
                PosterText(r(0.12f, 0.83f, 0.88f, 0.9f), "author", color = 0xFFDDDDDD, size = 0.035f),
            ),
        ),
        // Wedding: arched photo inside a double gold frame.
        PosterTemplate(
            "poster_wedding", aspectW = 3, aspectH = 4, background = 0xFFFFFDF8,
            shapes = listOf(
                PosterShape(r(0.04f, 0.03f, 0.96f, 0.97f), stroke = 0xFFB8935A, strokeWidth = 0.005f),
                PosterShape(r(0.06f, 0.045f, 0.94f, 0.955f), stroke = 0xFFB8935A, strokeWidth = 0.002f),
            ),
            cells = listOf(PosterCell(r(0.2f, 0.09f, 0.8f, 0.6f), "arch", stroke = 0xFFB8935A, strokeWidth = 0.004f)),
            texts = listOf(
                PosterText(r(0.08f, 0.63f, 0.92f, 0.75f), "couple", color = 0xFF8C6D3F, size = 0.085f, serif = true),
                PosterText(r(0.1f, 0.76f, 0.9f, 0.82f), "save_date", color = 0xFF5E4A2C, size = 0.035f, uppercase = true),
                PosterText(r(0.1f, 0.84f, 0.9f, 0.92f), "date", color = 0xFF8C6D3F, size = 0.05f, serif = true),
            ),
        ),
        // Photo story: one large and two small photos on navy.
        PosterTemplate(
            "poster_story", aspectW = 3, aspectH = 4, background = 0xFF1D3557,
            cells = listOf(
                PosterCell(r(0.05f, 0.04f, 0.95f, 0.5f), "round", corner = 0.015f),
                PosterCell(r(0.05f, 0.515f, 0.4925f, 0.77f), "round", corner = 0.015f),
                PosterCell(r(0.5075f, 0.515f, 0.95f, 0.77f), "round", corner = 0.015f),
            ),
            texts = listOf(
                PosterText(r(0.05f, 0.79f, 0.95f, 0.9f), "story", color = WHITE, size = 0.08f, bold = true),
                PosterText(r(0.05f, 0.9f, 0.95f, 0.96f), "date", color = 0xFFA8DADC, size = 0.035f),
            ),
        ),
        // Event (story ratio): purple-to-pink gradient, framed photo, details below.
        PosterTemplate(
            "poster_event", aspectW = 9, aspectH = 16, background = 0xFF6A4C93, background2 = 0xFFF15BB5,
            shapes = listOf(PosterShape(r(0.3f, 0.9f, 0.7f, 0.9f), "line", stroke = WHITE, strokeWidth = 0.004f)),
            cells = listOf(PosterCell(r(0.08f, 0.22f, 0.92f, 0.68f), "round", corner = 0.04f, stroke = WHITE, strokeWidth = 0.008f)),
            texts = listOf(
                PosterText(r(0.08f, 0.055f, 0.92f, 0.1f), "event_tag", color = WHITE, size = 0.045f, uppercase = true),
                PosterText(r(0.08f, 0.1f, 0.92f, 0.2f), "event", color = WHITE, size = 0.11f, bold = true),
                PosterText(r(0.08f, 0.71f, 0.92f, 0.79f), "place", color = WHITE, size = 0.06f, bold = true),
                PosterText(r(0.08f, 0.8f, 0.92f, 0.87f), "time", color = WHITE, size = 0.05f),
            ),
        ),
        // Minimal: white page, left-aligned headline under a short black accent.
        PosterTemplate(
            "poster_minimal", aspectW = 4, aspectH = 5, background = WHITE,
            shapes = listOf(PosterShape(r(0.1f, 0.75f, 0.2f, 0.757f), fill = BLACK)),
            cells = listOf(PosterCell(r(0.1f, 0.08f, 0.9f, 0.72f))),
            texts = listOf(
                PosterText(r(0.1f, 0.765f, 0.9f, 0.86f), "headline", color = BLACK, size = 0.075f, bold = true, align = "left"),
                PosterText(r(0.1f, 0.865f, 0.9f, 0.94f), "body", color = 0xFF666666, size = 0.035f, align = "left", vAlign = 0f),
            ),
        ),
        // Menu: round dish photo in an orange ring, price pill.
        PosterTemplate(
            "poster_menu", aspectW = 3, aspectH = 4, background = 0xFFFFF3E0,
            shapes = listOf(
                PosterShape(r(0.12f, 0.04f, 0.88f, 0.61f), "ellipse", stroke = 0xFFFB8500, strokeWidth = 0.004f),
                PosterShape(r(0.3f, 0.77f, 0.7f, 0.86f), fill = 0xFFFB8500, corner = 0.06f),
            ),
            cells = listOf(PosterCell(r(0.15f, 0.0625f, 0.85f, 0.5875f), "ellipse")),
            texts = listOf(
                PosterText(r(0.06f, 0.62f, 0.94f, 0.75f), "dish", color = 0xFFD62828, size = 0.09f, bold = true, serif = true),
                PosterText(r(0.32f, 0.78f, 0.68f, 0.85f), "price", color = WHITE, size = 0.055f, bold = true),
                PosterText(r(0.1f, 0.88f, 0.9f, 0.95f), "shop", color = 0xFF7F4F24, size = 0.04f),
            ),
        ),
        // Magazine cover: full-bleed photo, masthead, outlined cover line.
        PosterTemplate(
            "poster_magazine", aspectW = 3, aspectH = 4, background = BLACK,
            cells = listOf(PosterCell(r(0f, 0f, 1f, 1f))),
            overShapes = listOf(PosterShape(r(0.05f, 0.85f, 0.4f, 0.85f), "line", stroke = WHITE, strokeWidth = 0.005f)),
            texts = listOf(
                PosterText(r(0.04f, 0.02f, 0.96f, 0.17f), "mag", color = WHITE, size = 0.17f, bold = true, serif = true),
                PosterText(r(0.05f, 0.58f, 0.6f, 0.76f), "cover", color = WHITE, size = 0.07f, bold = true, align = "left", outline = true),
                PosterText(r(0.05f, 0.87f, 0.95f, 0.95f), "issue", color = WHITE, size = 0.04f, align = "left", outline = true),
            ),
        ),
    )

    fun byId(id: String): PosterTemplate? = BUILT_IN.firstOrNull { it.id == id }

    /** Default text per box: the localised [labels] of its key for built-ins, the saved text otherwise. */
    fun defaults(t: PosterTemplate, labels: (String) -> String): List<String> = t.texts.map { if (it.key.isNotBlank()) labels(it.key) else it.text }

    /** Caption box look for the shared meme caption drawer. */
    fun style(text: PosterText) = MemeStyle(
        color = text.color, outline = text.outline, uppercase = text.uppercase, bold = text.bold,
        align = if (text.align == "left") MemeAlign.Left else MemeAlign.Center, maxSize = text.size, vAlign = text.vAlign, serif = text.serif,
    )

    /** Topmost text box under a canvas-fraction point. */
    fun textAt(t: PosterTemplate, x: Float, y: Float): Int? = t.texts.indices.lastOrNull { t.texts[it].rect.contains(x, y) }
}
