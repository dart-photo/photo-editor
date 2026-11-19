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
import androidx.compose.ui.draw.clip
import app.lumen.editor.engine.LocalMath
import app.lumen.editor.model.LocalPoint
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

@Composable
fun SelectivePanel(state: EditState, vm: EditorViewModel, onPick: (Boolean) -> Unit) {
    val sel = state.selective
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onPick(true) }) { Text("Chọn màu trên ảnh") }
            if (sel.active) {
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color.hsv(sel.hue * 360f, 1f, 1f)))
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { vm.applyStep { it.copy(selective = it.selective.copy(active = false)) } }) { Text("Tắt") }
            }
        }
        if (!sel.active) {
            Text(
                "Chạm 'Chọn màu trên ảnh' rồi chạm vào màu cần chỉnh.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LabeledSlider("Dịch màu", sel.hueShift, -1f..1f, { v -> vm.update { it.copy(selective = it.selective.copy(hueShift = v)) } }, vm::commit)
            LabeledSlider("Bão hoà", sel.saturation, -1f..1f, { v -> vm.update { it.copy(selective = it.selective.copy(saturation = v)) } }, vm::commit)
            LabeledSlider("Độ sáng", sel.luminance, -1f..1f, { v -> vm.update { it.copy(selective = it.selective.copy(luminance = v)) } }, vm::commit)
            LabeledSlider("Độ rộng", sel.range, 0.05f..0.5f, { v -> vm.update { it.copy(selective = it.selective.copy(range = v)) } }, vm::commit, reset = 0.15f)
        }
    }
}
