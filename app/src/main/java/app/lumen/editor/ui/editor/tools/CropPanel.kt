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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.AdjustGroup
import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.CurveChannel
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HslBand
import kotlin.math.abs
import kotlin.math.roundToInt
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

private data class AspectOption(val label: String, val ratio: Float?)

@Composable
fun CropPanel(state: EditState, canvas: Geometry.Size?, vm: EditorViewModel) {
    val crop = state.crop
    val options = listOf(
        AspectOption(stringResource(R.string.ta_crop_free), null),
        AspectOption(stringResource(R.string.ta_crop_original), canvas?.aspect),
        AspectOption("1:1", 1f),
        AspectOption("4:5", 4f / 5f),
        AspectOption("3:4", 3f / 4f),
        AspectOption("9:16", 9f / 16f),
        AspectOption("16:9", 16f / 9f),
    )
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            items(options) { opt ->
                FilterChip(
                    selected = crop.aspect == opt.ratio,
                    onClick = {
                        val c = canvas ?: return@FilterChip
                        vm.applyStep { s ->
                            if (opt.ratio == null) {
                                s.copy(crop = s.crop.copy(aspect = null))
                            } else {
                                val (w, h) = Geometry.aspectCrop(c, opt.ratio)
                                s.copy(crop = s.crop.copy(aspect = opt.ratio, left = (1 - w) / 2, right = (1 + w) / 2, top = (1 - h) / 2, bottom = (1 + h) / 2))
                            }
                        }
                    },
                    label = { Text(opt.label) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp)) {
            OutlinedButton(onClick = {
                val c = canvas ?: return@OutlinedButton
                // Keep the chosen aspect: re-fit it to the rotated canvas (width and height swap).
                val ratio = crop.aspect
                val (w, h) = if (ratio != null) Geometry.aspectCrop(Geometry.Size(c.height, c.width), ratio) else (1f to 1f)
                vm.applyStep { s ->
                    s.copy(crop = s.crop.copy(quarterTurns = (s.crop.quarterTurns + 1) % 4, straighten = 0f, left = (1 - w) / 2, right = (1 + w) / 2, top = (1 - h) / 2, bottom = (1 + h) / 2))
                }
            }) { Text(stringResource(R.string.ta_crop_rotate)) }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(crop = s.crop.copy(flipH = !s.crop.flipH)) } }) { Text(stringResource(R.string.ta_crop_flip_h)) }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(crop = s.crop.copy(flipV = !s.crop.flipV)) } }) { Text(stringResource(R.string.ta_crop_flip_v)) }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(crop = s.crop.copy(left = 0f, top = 0f, right = 1f, bottom = 1f, aspect = null, straighten = 0f, perspectiveH = 0f, perspectiveV = 0f)) } }) { Text(stringResource(R.string.ta_reset)) }
        }
        LabeledSlider(
            label = stringResource(R.string.ta_crop_straighten),
            value = crop.straighten / 45f,
            range = -1f..1f,
            onChange = { v ->
                val c = canvas ?: return@LabeledSlider
                val deg = v * 45f
                val (w, h) = safeCrop(c, deg, crop.perspectiveH, crop.perspectiveV)
                vm.update { s -> s.copy(crop = s.crop.copy(straighten = deg, aspect = null, left = (1 - w) / 2, right = (1 + w) / 2, top = (1 - h) / 2, bottom = (1 + h) / 2)) }
            },
            onCommit = vm::commit,
        )
        LabeledSlider(
            label = stringResource(R.string.ta_crop_perspective_h),
            value = crop.perspectiveH,
            range = -1f..1f,
            onChange = { v -> setPerspective(vm, canvas, crop.straighten, v, crop.perspectiveV) },
            onCommit = vm::commit,
        )
        LabeledSlider(
            label = stringResource(R.string.ta_crop_perspective_v),
            value = crop.perspectiveV,
            range = -1f..1f,
            onChange = { v -> setPerspective(vm, canvas, crop.straighten, crop.perspectiveH, v) },
            onCommit = vm::commit,
        )
    }
}

/** Largest centred crop without black corners: straighten fit, shrunk by the perspective factor. */
private fun safeCrop(canvas: Geometry.Size, straighten: Float, h: Float, v: Float): Pair<Float, Float> {
    val (w, hh) = Geometry.straightenCrop(canvas, straighten)
    val f = 1f / (1f + 0.35f * (abs(h) + abs(v)))
    return w * f to hh * f
}

private fun setPerspective(vm: EditorViewModel, canvas: Geometry.Size?, straighten: Float, h: Float, v: Float) {
    val c = canvas ?: return
    val (w, hh) = safeCrop(c, straighten, h, v)
    vm.update { s -> s.copy(crop = s.crop.copy(perspectiveH = h, perspectiveV = v, aspect = null, left = (1 - w) / 2, right = (1 + w) / 2, top = (1 - hh) / 2, bottom = (1 + hh) / 2)) }
}
