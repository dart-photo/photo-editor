package app.lumen.editor.engine

import app.lumen.editor.model.EffectState
import app.lumen.editor.R
import androidx.annotation.StringRes
import app.lumen.editor.ui.i18n.Strings

/** Art effects catalogue; [Effect.code] is the value the shader switches on, so keep codes in step with Shaders.DEVELOP. */
object Effects {
    data class Effect(val id: String, @StringRes val nameRes: Int, val code: Int, @StringRes val amountLabelRes: Int?) {
        /** Display text in the current UI language; panels may use the res ids with stringResource instead. */
        val name: String get() = Strings.t(nameRes)
        val amountLabel: String? get() = amountLabelRes?.let { Strings.t(it) }
    }

    val all: List<Effect> = listOf(
        Effect("none", R.string.core_effect_none, 0, null),
        Effect("duotone", R.string.core_effect_duotone, 1, R.string.core_effect_amount_duotone),
        Effect("halftone", R.string.core_effect_halftone, 2, R.string.core_effect_amount_halftone),
        Effect("glitch", R.string.core_effect_glitch, 3, R.string.core_effect_amount_glitch),
        Effect("posterize", R.string.core_effect_posterize, 4, R.string.core_effect_amount_posterize),
        Effect("sketch", R.string.core_effect_sketch, 5, R.string.core_effect_amount_sketch),
        Effect("pixel", R.string.core_effect_pixel, 6, R.string.core_effect_amount_pixel),
        Effect("mirror", R.string.core_effect_mirror, 7, null),
        // Playful camera effects (13 D / 10 §10.3).
        Effect("kaleido", R.string.core_effect_kaleido, 8, R.string.core_effect_amount_kaleido),
        Effect("vhs", R.string.core_effect_vhs, 9, R.string.core_effect_amount_vhs),
        Effect("comic", R.string.core_effect_comic, 10, R.string.core_effect_amount_comic),
        Effect("colorpop", R.string.core_effect_colorpop, 11, R.string.core_effect_amount_colorpop),
        Effect("neon", R.string.core_effect_neon, 12, R.string.core_effect_amount_neon),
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
