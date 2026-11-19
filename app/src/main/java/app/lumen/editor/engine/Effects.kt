package app.lumen.editor.engine

import app.lumen.editor.model.EffectState

/** Art effects catalogue; [Effect.code] is the value the shader switches on, so keep codes in step with Shaders.DEVELOP. */
object Effects {
    data class Effect(val id: String, val name: String, val code: Int, val amountLabel: String?)

    val all: List<Effect> = listOf(
        Effect("none", "Gốc", 0, null),
        Effect("duotone", "Hai màu", 1, "Sắc màu"),
        Effect("halftone", "Chấm in", 2, "Cỡ chấm"),
        Effect("glitch", "Nhiễu sóng", 3, "Độ lệch"),
        Effect("posterize", "Áp phích", 4, "Số mức"),
        Effect("sketch", "Phác thảo", 5, "Độ đậm nét"),
        Effect("pixel", "Điểm ảnh", 6, "Cỡ ô"),
        Effect("mirror", "Đối xứng", 7, null),
    )

    private val none = all.first()

    /** A draft from a newer build may carry an id we do not know; show the photo untouched. */
    fun byId(id: String): Effect = all.firstOrNull { it.id == id } ?: none

    fun clamp(e: EffectState): EffectState {
        val id = if (all.any { it.id == e.id }) e.id else "none"
        val intensity = if (e.intensity.isNaN()) 1f else e.intensity.coerceIn(0f, 1f)
        val amount = if (e.amount.isNaN()) 0.5f else e.amount.coerceIn(0f, 1f)
        return EffectState(id, intensity, amount)
    }
}
