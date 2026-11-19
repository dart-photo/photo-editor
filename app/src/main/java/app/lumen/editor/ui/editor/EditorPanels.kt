package app.lumen.editor.ui.editor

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
import kotlin.math.roundToInt

/** Labelled slider; double-tap the label to reset to [reset]. */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    reset: Float = 0f,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { onChange(reset); onCommit() },
            )
            Spacer(Modifier.weight(1f))
            Text((value * 100).roundToInt().toString(), style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            onValueChangeFinished = onCommit,
            modifier = Modifier.height(32.dp),
        )
    }
}

@Composable
fun AdjustPanel(state: EditState, vm: EditorViewModel) {
    LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
        AdjustGroup.entries.forEach { group ->
            item(key = "group-${group.name}") {
                Text(
                    group.label,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
                )
            }
            items(AdjustKey.entries.filter { it.group == group }, key = { it.name }) { key ->
                LabeledSlider(
                    label = key.label,
                    value = state.adjust[key],
                    range = key.min..key.max,
                    onChange = { v -> vm.update { it.copy(adjust = it.adjust.with(key, v)) } },
                    onCommit = vm::commit,
                )
            }
        }
    }
}

private data class AspectOption(val label: String, val ratio: Float?)

@Composable
fun CropPanel(state: EditState, canvas: Geometry.Size?, vm: EditorViewModel) {
    val crop = state.crop
    val options = listOf(
        AspectOption("Tự do", null),
        AspectOption("Gốc", canvas?.aspect),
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
            }) { Text("Xoay 90°") }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(crop = s.crop.copy(flipH = !s.crop.flipH)) } }) { Text("Lật ngang") }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(crop = s.crop.copy(flipV = !s.crop.flipV)) } }) { Text("Lật dọc") }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(crop = s.crop.copy(left = 0f, top = 0f, right = 1f, bottom = 1f, aspect = null, straighten = 0f)) } }) { Text("Đặt lại") }
        }
        LabeledSlider(
            label = "Chỉnh thẳng",
            value = crop.straighten / 45f,
            range = -1f..1f,
            onChange = { v ->
                val c = canvas ?: return@LabeledSlider
                val deg = v * 45f
                val (w, h) = Geometry.straightenCrop(c, deg)
                vm.update { s -> s.copy(crop = s.crop.copy(straighten = deg, aspect = null, left = (1 - w) / 2, right = (1 + w) / 2, top = (1 - h) / 2, bottom = (1 + h) / 2)) }
            },
            onCommit = vm::commit,
        )
    }
}

@Composable
fun CurvesPanel(state: EditState, vm: EditorViewModel) {
    var channel by remember { mutableStateOf(CurveChannel.Master) }
    val color = when (channel) {
        CurveChannel.Master -> Color.White
        CurveChannel.Red -> Color(0xFFFF5252)
        CurveChannel.Green -> Color(0xFF69F0AE)
        CurveChannel.Blue -> Color(0xFF448AFF)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CurveChannel.entries.forEach { ch ->
                FilterChip(selected = ch == channel, onClick = { channel = ch }, label = { Text(ch.label) })
            }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(curves = s.curves.with(channel, app.lumen.editor.model.CurvesState.IDENTITY)) } }) { Text("Đặt lại") }
        }
        CurveEditor(
            points = state.curves[channel],
            color = color,
            onChange = { pts -> vm.update { s -> s.copy(curves = s.curves.with(channel, pts)) } },
            onCommit = vm::commit,
            modifier = Modifier.padding(8.dp).size(200.dp).border(1.dp, Color.White.copy(alpha = 0.2f)),
        )
    }
}

/** Colour tab: HSL per band, or split toning. */
@Composable
fun HslPanel(state: EditState, vm: EditorViewModel) {
    var split by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            FilterChip(selected = !split, onClick = { split = false }, label = { Text("HSL") })
            FilterChip(selected = split, onClick = { split = true }, label = { Text("Tách tông") })
        }
        if (split) SplitTonePanel(state, vm) else HslBandsPanel(state, vm)
    }
}

@Composable
private fun SplitTonePanel(state: EditState, vm: EditorViewModel) {
    val t = state.splitTone
    fun set(transform: (app.lumen.editor.model.SplitTone) -> app.lumen.editor.model.SplitTone) = vm.update { s -> s.copy(splitTone = transform(s.splitTone)) }
    LazyColumn(Modifier.fillMaxWidth().height(230.dp)) {
        item { HueSlider("Màu vùng tối", t.shadowHue, { v -> set { it.copy(shadowHue = v) } }, vm::commit) }
        item { LabeledSlider("Độ mạnh vùng tối", t.shadowAmount, 0f..1f, { v -> set { it.copy(shadowAmount = v) } }, vm::commit) }
        item { HueSlider("Màu vùng sáng", t.highlightHue, { v -> set { it.copy(highlightHue = v) } }, vm::commit) }
        item { LabeledSlider("Độ mạnh vùng sáng", t.highlightAmount, 0f..1f, { v -> set { it.copy(highlightAmount = v) } }, vm::commit) }
        item { LabeledSlider("Cân bằng", t.balance, -1f..1f, { v -> set { it.copy(balance = v) } }, vm::commit) }
    }
}

/** Hue picker: a slider with a swatch of the chosen colour. */
@Composable
private fun HueSlider(label: String, hue: Float, onChange: (Float) -> Unit, onCommit: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(16.dp).background(Color.hsv(hue * 360f, 1f, 1f), CircleShape))
        }
        Slider(value = hue, onValueChange = onChange, valueRange = 0f..0.999f, onValueChangeFinished = onCommit, modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun HslBandsPanel(state: EditState, vm: EditorViewModel) {
    var band by remember { mutableStateOf(HslBand.Red) }
    val i = band.ordinal
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            HslBand.entries.forEach { b ->
                Box(
                    Modifier
                        .size(if (b == band) 30.dp else 24.dp)
                        .background(Color(b.color), CircleShape)
                        .border(if (b == band) 2.dp else 0.dp, Color.White, CircleShape)
                        .clickable { band = b },
                )
            }
        }
        LabeledSlider("Sắc độ ${band.label}", state.hsl.hue[i], -1f..1f,
            onChange = { v -> vm.update { s -> s.copy(hsl = s.hsl.copy(hue = s.hsl.hue.replace(i, v))) } }, onCommit = vm::commit)
        LabeledSlider("Bão hoà ${band.label}", state.hsl.saturation[i], -1f..1f,
            onChange = { v -> vm.update { s -> s.copy(hsl = s.hsl.copy(saturation = s.hsl.saturation.replace(i, v))) } }, onCommit = vm::commit)
        LabeledSlider("Độ sáng ${band.label}", state.hsl.luminance[i], -1f..1f,
            onChange = { v -> vm.update { s -> s.copy(hsl = s.hsl.copy(luminance = s.hsl.luminance.replace(i, v))) } }, onCommit = vm::commit)
    }
}

@Composable
fun FilterPanel(state: EditState, vm: EditorViewModel) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            items(Looks.all) { look ->
                FilterChip(
                    selected = state.filter.id == look.id,
                    onClick = { vm.applyStep { s -> s.copy(filter = s.filter.copy(id = look.id)) } },
                    label = { Text(look.name) },
                )
            }
        }
        if (state.filter.id != "none") {
            Spacer(Modifier.height(8.dp))
            LabeledSlider("Cường độ", state.filter.intensity, 0f..1f,
                onChange = { v -> vm.update { s -> s.copy(filter = s.filter.copy(intensity = v)) } },
                onCommit = vm::commit, reset = 1f)
        }
    }
}

private fun List<Float>.replace(index: Int, value: Float) = mapIndexed { i, v -> if (i == index) value else v }

@Composable
fun ToolTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f),
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 14.dp),
    )
}
