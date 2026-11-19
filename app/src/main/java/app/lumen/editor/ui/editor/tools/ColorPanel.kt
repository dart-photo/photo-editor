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
import kotlin.math.roundToInt
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

/** Colour tab: HSL per band, or split toning. */
@Composable
fun ColorPanel(state: EditState, vm: EditorViewModel) {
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

private fun List<Float>.replace(index: Int, value: Float) = mapIndexed { i, v -> if (i == index) value else v }
