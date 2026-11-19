package app.lumen.editor.engine

import app.lumen.editor.model.TextLayer

/** One-tap text presets; each only touches look fields, never content or pose. All designs are original. */
object TextStyles {
    class Style(val id: String, val name: String, val apply: (TextLayer) -> TextLayer)

    val all: List<Style> = listOf(
        Style("title", "Tiêu đề") {
            it.copy(font = "serif", bold = true, italic = false, color = 0xFFFFFFFF, strokeColor = 0xFF1A1A1A, strokeWidth = 0.08f, shadow = 0.4f, background = 0)
        },
        Style("subtitle", "Phụ đề") {
            it.copy(font = "sans", bold = false, italic = false, color = 0xFFFFFFFF, strokeColor = 0xFF000000, strokeWidth = 0f, shadow = 0f, background = 0x99000000)
        },
        Style("sticker", "Nhãn dán") {
            it.copy(font = "sans", bold = true, italic = false, color = 0xFF1A1A1A, strokeColor = 0xFFFFFFFF, strokeWidth = 0.14f, shadow = 0.3f, background = 0)
        },
        Style("outline", "Viền nổi") {
            it.copy(font = "sans", bold = true, italic = false, color = 0xFFFDD835, strokeColor = 0xFFD81B60, strokeWidth = 0.1f, shadow = 0f, background = 0)
        },
        Style("softshadow", "Bóng mềm") {
            it.copy(font = "serif", bold = false, italic = true, color = 0xFFFFF3E0, strokeColor = 0xFF000000, strokeWidth = 0f, shadow = 0.8f, background = 0)
        },
        Style("minimal", "Tối giản") {
            it.copy(font = "mono", bold = false, italic = false, color = 0xFF000000, strokeColor = 0xFF000000, strokeWidth = 0f, shadow = 0f, background = 0x99FFFFFF)
        },
    )

    fun byId(id: String): Style? = all.firstOrNull { it.id == id }
}
