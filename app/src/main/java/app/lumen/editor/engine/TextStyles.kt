package app.lumen.editor.engine

import app.lumen.editor.model.TextLayer
import app.lumen.editor.R
import androidx.annotation.StringRes
import app.lumen.editor.ui.i18n.Strings

/** One-tap text presets; each only touches look fields, never content or pose. All designs are original. */
object TextStyles {
    class Style(val id: String, @StringRes val nameRes: Int, val apply: (TextLayer) -> TextLayer) {
        val name: String get() = Strings.t(nameRes)
    }

    val all: List<Style> = listOf(
        Style("title", R.string.core_textstyle_title) {
            it.copy(font = "serif", bold = true, italic = false, color = 0xFFFFFFFF, strokeColor = 0xFF1A1A1A, strokeWidth = 0.08f, shadow = 0.4f, background = 0)
        },
        Style("subtitle", R.string.core_textstyle_subtitle) {
            it.copy(font = "sans", bold = false, italic = false, color = 0xFFFFFFFF, strokeColor = 0xFF000000, strokeWidth = 0f, shadow = 0f, background = 0x99000000, backgroundStyle = "rounded", backgroundAlpha = 1f)
        },
        Style("sticker", R.string.core_textstyle_sticker) {
            it.copy(font = "sans", bold = true, italic = false, color = 0xFF1A1A1A, strokeColor = 0xFFFFFFFF, strokeWidth = 0.14f, shadow = 0.3f, background = 0)
        },
        Style("outline", R.string.core_textstyle_outline) {
            it.copy(font = "sans", bold = true, italic = false, color = 0xFFFDD835, strokeColor = 0xFFD81B60, strokeWidth = 0.1f, shadow = 0f, background = 0)
        },
        Style("softshadow", R.string.core_textstyle_softshadow) {
            it.copy(font = "serif", bold = false, italic = true, color = 0xFFFFF3E0, strokeColor = 0xFF000000, strokeWidth = 0f, shadow = 0.8f, background = 0)
        },
        Style("minimal", R.string.core_textstyle_minimal) {
            it.copy(font = "mono", bold = false, italic = false, color = 0xFF000000, strokeColor = 0xFF000000, strokeWidth = 0f, shadow = 0f, background = 0x99FFFFFF, backgroundStyle = "rounded", backgroundAlpha = 1f)
        },
    )

    fun byId(id: String): Style? = all.firstOrNull { it.id == id }
}
