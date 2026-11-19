package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.WarpStroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

private val MODES = listOf("push" to "Đẩy", "bloat" to "Phình", "pinch" to "Co", "restore" to "Khôi phục")

@Composable
fun LiquifyPanel(state: EditState, vm: EditorViewModel, brush: WarpStroke, onBrush: (WarpStroke) -> Unit) {
    val hasStrokes = state.warp.strokes.isNotEmpty()
    // Capped and scrollable so the preview keeps its room on small screens.
    Column(
        Modifier.heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MODES.forEach { (id, label) ->
                FilterChip(selected = brush.mode == id, onClick = { onBrush(brush.copy(mode = id)) }, label = { Text(label) })
            }
        }
        LabeledSlider("Cỡ cọ", brush.radius, 0.02f..0.3f, { onBrush(brush.copy(radius = it)) }, {}, reset = 0.08f)
        LabeledSlider("Độ mạnh", brush.strength, 0.05f..1f, { onBrush(brush.copy(strength = it)) }, {}, reset = 0.5f)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                enabled = hasStrokes,
                onClick = { vm.applyStep { it.copy(warp = it.warp.copy(strokes = it.warp.strokes.dropLast(1))) } },
            ) { Text("Hoàn tác nét") }
            OutlinedButton(
                enabled = hasStrokes,
                onClick = { vm.applyStep { it.copy(warp = it.warp.copy(strokes = emptyList())) } },
            ) { Text("Đặt lại hoá lỏng") }
        }
    }
}
