package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.lumen.editor.model.Adjustments
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.AutoEnhance
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.engine.LowLight
import app.lumen.editor.model.AdjustGroup
import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.CurveChannel
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HslBand
import kotlin.math.roundToInt
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** Resource ids for the model's Vietnamese-labelled enums (the model stays free of Android resources). */
@StringRes
internal fun adjustGroupRes(g: AdjustGroup): Int = when (g) {
    AdjustGroup.Light -> R.string.ta_adjust_group_light
    AdjustGroup.Color -> R.string.ta_adjust_group_color
    AdjustGroup.Detail -> R.string.ta_adjust_group_detail
    AdjustGroup.Effect -> R.string.ta_adjust_group_effect
}

@StringRes
internal fun adjustKeyRes(k: AdjustKey): Int = when (k) {
    AdjustKey.Exposure -> R.string.ta_adjust_exposure
    AdjustKey.Brightness -> R.string.ta_adjust_brightness
    AdjustKey.Light -> R.string.ta_adjust_light
    AdjustKey.Contrast -> R.string.ta_adjust_contrast
    AdjustKey.Highlights -> R.string.ta_adjust_highlights
    AdjustKey.Shadows -> R.string.ta_adjust_shadows
    AdjustKey.Whites -> R.string.ta_adjust_whites
    AdjustKey.Blacks -> R.string.ta_adjust_blacks
    AdjustKey.Temperature -> R.string.ta_adjust_temperature
    AdjustKey.Tint -> R.string.ta_adjust_tint
    AdjustKey.Vibrance -> R.string.ta_adjust_vibrance
    AdjustKey.Saturation -> R.string.ta_adjust_saturation
    AdjustKey.Texture -> R.string.ta_adjust_texture
    AdjustKey.Clarity -> R.string.ta_adjust_clarity
    AdjustKey.Structure -> R.string.ta_adjust_structure
    AdjustKey.Sharpen -> R.string.ta_adjust_sharpen
    AdjustKey.Dehaze -> R.string.ta_adjust_dehaze
    AdjustKey.Fade -> R.string.ta_adjust_fade
    AdjustKey.Grain -> R.string.ta_adjust_grain
    AdjustKey.Vignette -> R.string.ta_adjust_vignette
    AdjustKey.VignetteRoundness -> R.string.ta_adjust_vignette_roundness
    AdjustKey.VignetteFeather -> R.string.ta_adjust_vignette_feather
    AdjustKey.LocalTone -> R.string.ta_adjust_localtone
}

@StringRes
internal fun hslBandRes(b: HslBand): Int = when (b) {
    HslBand.Red -> R.string.ta_hsl_red
    HslBand.Orange -> R.string.ta_hsl_orange
    HslBand.Yellow -> R.string.ta_hsl_yellow
    HslBand.Green -> R.string.ta_hsl_green
    HslBand.Aqua -> R.string.ta_hsl_aqua
    HslBand.Blue -> R.string.ta_hsl_blue
    HslBand.Purple -> R.string.ta_hsl_purple
    HslBand.Magenta -> R.string.ta_hsl_magenta
}

private val DENOISE_CHIPS = listOf(R.string.ta_denoise_off, R.string.ta_denoise_low, R.string.ta_denoise_mid, R.string.ta_denoise_high)

@Composable
fun AdjustPanel(state: EditState, vm: EditorViewModel) {
    val scope = rememberCoroutineScope()
    var analysing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
        item(key = "auto-actions") {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !analysing && vm.preview != null,
                    onClick = {
                        val bmp = vm.preview ?: return@OutlinedButton
                        analysing = true
                        scope.launch {
                            val auto = withContext(Dispatchers.Default) {
                                val w = bmp.width; val h = bmp.height
                                val px = IntArray(w * h)
                                bmp.getPixels(px, 0, w, 0, 0, w, h)
                                AutoEnhance.analyze(px, w, h)
                            }
                            vm.applyStep { it.copy(adjust = AutoEnhance.merge(it.adjust, auto)) }
                            analysing = false
                        }
                    },
                ) { Text(stringResource(R.string.ta_auto)) }
                // 13 A2: one tap for under-exposed, night or backlit photos; writes local tone, shadows, highlights, denoise.
                OutlinedButton(
                    enabled = !analysing && vm.preview != null,
                    onClick = {
                        val bmp = vm.preview ?: return@OutlinedButton
                        analysing = true
                        scope.launch {
                            val fix = withContext(Dispatchers.Default) {
                                val w = bmp.width; val h = bmp.height
                                val px = IntArray(w * h)
                                bmp.getPixels(px, 0, w, 0, 0, w, h)
                                LowLight.suggest(px, w, h)
                            }
                            vm.applyStep { it.copy(adjust = LowLight.merge(it.adjust, fix)) }
                            analysing = false
                        }
                    },
                ) { Text(stringResource(R.string.ta_lowlight)) }
                OutlinedButton(onClick = { vm.applyStep { it.copy(adjust = Adjustments()) } }) { Text(stringResource(R.string.ta_reset)) }
            }
        }
        item(key = "denoise") {
            // 13 A1: a CPU pre-filter of the photo (DenoiseMath), so it is a chip choice, not a live slider.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.ta_denoise), style = MaterialTheme.typography.labelLarge)
                DENOISE_CHIPS.forEachIndexed { level, res ->
                    FilterChip(
                        selected = state.adjust.denoise == level,
                        onClick = { vm.applyStep { it.copy(adjust = it.adjust.copy(denoise = level)) } },
                        label = { Text(stringResource(res)) },
                    )
                }
            }
        }
        AdjustGroup.entries.forEach { group ->
            item(key = "group-${group.name}") {
                Text(
                    stringResource(adjustGroupRes(group)),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
                )
            }
            items(AdjustKey.entries.filter { it.group == group }, key = { it.name }) { key ->
                LabeledSlider(
                    label = stringResource(adjustKeyRes(key)),
                    value = state.adjust[key],
                    range = key.min..key.max,
                    onChange = { v -> vm.update { it.copy(adjust = it.adjust.with(key, v)) } },
                    onCommit = vm::commit,
                )
            }
        }
    }
}
