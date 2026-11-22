package app.lumen.editor.engine

import androidx.annotation.StringRes
import app.lumen.editor.R
import app.lumen.editor.model.TextLayer

/**
 * Typography layouts: a few text layers designed together (fonts, sizes, colours, spacing, placement) and inserted in one
 * step around the centre; each layer stays an ordinary, editable text layer afterwards. All designs are original.
 */
object TypographyLayouts {
    /** One text of a layout: its default text and how it looks; [dy] is its offset from the layout centre (canvas height). */
    class Part(@param:StringRes val textRes: Int, val dy: Float, val look: (TextLayer) -> TextLayer)

    class Layout(val id: String, @param:StringRes val nameRes: Int, val sampleFont: String, private val parts: List<Part>) {
        val texts: List<Int> get() = parts.map { it.textRes }

        /** The layers for [texts] (in part order), centred on ([cx], [cy]); ids from [newId]. */
        fun build(texts: List<String>, cx: Float = 0.5f, cy: Float = 0.5f, newId: () -> String): List<TextLayer> =
            parts.mapIndexed { i, p ->
                p.look(TextLayer(id = newId(), text = texts.getOrElse(i) { "" })).copy(cx = cx, cy = cy + p.dy)
            }
    }

    private const val WHITE = 0xFFFFFFFF
    private const val BLACK = 0xFF000000

    private fun t(font: String, size: Float, color: Long = WHITE, bold: Boolean = false, italic: Boolean = false, spacing: Float = 0f): (TextLayer) -> TextLayer =
        { it.copy(font = font, scale = size, color = color, bold = bold, italic = italic, letterSpacing = spacing) }

    private infix fun ((TextLayer) -> TextLayer).then(more: (TextLayer) -> TextLayer): (TextLayer) -> TextLayer = { more(this(it)) }

    val ALL: List<Layout> = listOf(
        Layout("magazine", R.string.typo_magazine, "playfairdisplay", listOf(
            Part(R.string.typo_magazine_1, -0.12f, t("playfairdisplay", 0.16f, bold = true, spacing = 0.12f) then { it.copy(shadow = 0.3f) }),
            Part(R.string.typo_magazine_2, -0.02f, t("montserrat", 0.035f, spacing = 0.35f)),
            Part(R.string.typo_magazine_3, 0.05f, t("lora", 0.045f, italic = true)),
        )),
        Layout("summer", R.string.typo_summer, "pacifico", listOf(
            Part(R.string.typo_summer_1, -0.1f, t("pacifico", 0.09f, 0xFFFFD54F) then { it.copy(rotation = -8f, shadow = 0.3f) }),
            Part(R.string.typo_summer_2, 0f, t("anton", 0.18f, spacing = 0.05f) then { it.copy(shadow = 0.4f) }),
            Part(R.string.typo_summer_3, 0.1f, t("quicksand", 0.04f, bold = true, spacing = 0.2f)),
        )),
        Layout("sale", R.string.typo_sale, "anton", listOf(
            Part(R.string.typo_sale_1, -0.08f, t("anton", 0.22f, 0xFFE53935) then { it.copy(strokeColor = WHITE, strokeWidth = 0.06f) }),
            Part(R.string.typo_sale_2, 0.06f, t("bungee", 0.12f, 0xFFFFEB3B) then { it.copy(strokeColor = BLACK, strokeWidth = 0.05f, rotation = -6f) }),
            Part(R.string.typo_sale_3, 0.16f, t("bevietnampro", 0.035f, bold = true, spacing = 0.25f) then { it.copy(background = 0xE6000000) }),
        )),
        Layout("quote", R.string.typo_quote, "lora", listOf(
            Part(R.string.typo_quote_1, -0.17f, t("playfairdisplay", 0.3f) then { it.copy(opacity = 0.5f) }),
            Part(R.string.typo_quote_2, -0.02f, t("playfairdisplay", 0.055f, italic = true) then { it.copy(shadow = 0.6f, lineSpacing = 1.15f) }),
            Part(R.string.typo_quote_3, 0.1f, t("lora", 0.035f, spacing = 0.1f)),
        )),
        Layout("birthday", R.string.typo_birthday, "dancingscript", listOf(
            Part(R.string.typo_birthday_1, -0.08f, t("dancingscript", 0.09f, 0xFFF48FB1, bold = true) then { it.copy(strokeColor = WHITE, strokeWidth = 0.04f) }),
            Part(R.string.typo_birthday_2, 0.02f, t("montserrat", 0.1f, bold = true, spacing = 0.2f) then { it.copy(shadow = 0.3f) }),
            Part(R.string.typo_birthday_3, 0.11f, t("montserrat", 0.03f, spacing = 0.45f)),
        )),
        Layout("travel", R.string.typo_travel, "oswald", listOf(
            Part(R.string.typo_travel_1, -0.05f, t("oswald", 0.2f, bold = true, spacing = 0.18f) then { it.copy(shadow = 0.4f) }),
            Part(R.string.typo_travel_2, 0.05f, t("charm", 0.08f, 0xFFFFE082, bold = true) then { it.copy(shadow = 0.4f) }),
            Part(R.string.typo_travel_3, 0.14f, t("montserrat", 0.03f, spacing = 0.4f)),
        )),
        Layout("minimal", R.string.typo_minimal, "bevietnampro", listOf(
            Part(R.string.typo_minimal_1, -0.03f, t("bevietnampro", 0.05f, spacing = 0.12f) then { it.copy(background = 0x55000000) }),
            Part(R.string.typo_minimal_2, 0.05f, t("quicksand", 0.025f, spacing = 0.3f)),
        )),
        Layout("neon", R.string.typo_neon, "lobster", listOf(
            Part(R.string.typo_neon_1, -0.06f, t("lobster", 0.12f) then { it.copy(glow = 0.8f, glowColor = 0xFFFF4081) }),
            Part(R.string.typo_neon_2, 0.06f, t("chakrapetch", 0.05f, 0xFF80FFFF, bold = true, spacing = 0.3f) then { it.copy(glow = 0.6f, glowColor = 0xFF00E5FF) }),
        )),
        Layout("thanks", R.string.typo_thanks, "pattaya", listOf(
            Part(R.string.typo_thanks_1, -0.05f, t("pattaya", 0.14f, 0xFFFFF59D) then { it.copy(shadow = 0.4f) }),
            Part(R.string.typo_thanks_2, 0.06f, t("quicksand", 0.045f, bold = true, spacing = 0.1f) then { it.copy(shadow = 0.3f) }),
        )),
        Layout("food", R.string.typo_food, "sriracha", listOf(
            Part(R.string.typo_food_1, -0.06f, t("sriracha", 0.1f, 0xFFFFB74D) then { it.copy(strokeColor = 0xFF4E342E, strokeWidth = 0.04f) }),
            Part(R.string.typo_food_2, 0.06f, t("oswald", 0.05f, bold = true, spacing = 0.15f) then { it.copy(background = 0xFFD84315) }),
        )),
        Layout("cute", R.string.typo_cute, "mali", listOf(
            Part(R.string.typo_cute_1, -0.08f, t("itim", 0.045f, 0xFF5D4037) then { it.copy(background = 0xF2FFF8E1) }),
            Part(R.string.typo_cute_2, 0.03f, t("mali", 0.09f, 0xFFEC407A, bold = true) then { it.copy(strokeColor = WHITE, strokeWidth = 0.06f, rotation = -4f) }),
        )),
        Layout("news", R.string.typo_news, "bungee", listOf(
            Part(R.string.typo_news_1, -0.08f, t("bungee", 0.035f) then { it.copy(background = 0xFFD50000) }),
            Part(R.string.typo_news_2, 0.03f, t("lexend", 0.065f, bold = true) then { it.copy(shadow = 0.5f, lineSpacing = 1.1f) }),
        )),
    )

    fun byId(id: String): Layout? = ALL.firstOrNull { it.id == id }
}
