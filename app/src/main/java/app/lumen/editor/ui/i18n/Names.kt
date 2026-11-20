package app.lumen.editor.ui.i18n

import androidx.annotation.StringRes
import app.lumen.editor.R
import app.lumen.editor.engine.Effects
import app.lumen.editor.engine.FrameMath
import app.lumen.editor.engine.LightFx
import app.lumen.editor.engine.Looks
import app.lumen.editor.engine.StickerPack
import app.lumen.editor.engine.TextStyles

/**
 * Display-name resource ids for engine catalogue ids (the engine stays free of Android Context). Tool panels call
 * `stringResource(lookNameRes(id))`; an id the catalogue does not know (e.g. from a newer draft) gives [R.string.core_unknown].
 */
@StringRes fun lookNameRes(id: String): Int = Looks.all.firstOrNull { it.id == id }?.nameRes ?: R.string.core_unknown

@StringRes fun effectNameRes(id: String): Int = Effects.all.firstOrNull { it.id == id }?.nameRes ?: R.string.core_unknown

@StringRes fun stickerNameRes(id: String): Int = StickerPack.byId(id)?.nameRes ?: R.string.core_unknown

@StringRes fun textStyleNameRes(id: String): Int = TextStyles.byId(id)?.nameRes ?: R.string.core_unknown

/** [id] is a [FrameMath.SizePreset.id] (e.g. "original", "1_1", "story"). */
@StringRes fun frameNameRes(id: String): Int = FrameMath.SIZE_PRESETS.firstOrNull { it.id == id }?.labelRes ?: R.string.core_unknown

/** Ambient ("sunset" …) and leak ("warm" …) ids share one namespace. */
@StringRes fun lightFxNameRes(id: String): Int =
    LightFx.ambientById(id)?.labelRes ?: LightFx.leakById(id)?.labelRes ?: R.string.core_unknown
