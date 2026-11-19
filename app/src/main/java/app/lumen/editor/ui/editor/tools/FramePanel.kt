package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.FrameMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FrameState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

private val RATIOS = listOf("Theo ảnh" to (0 to 0), "1:1" to (1 to 1), "4:5" to (4 to 5), "3:4" to (3 to 4), "9:16" to (9 to 16), "16:9" to (16 to 9))
private val BACKGROUNDS = listOf("color" to "Màu", "gradient" to "Chuyển màu", "blur" to "Ảnh mờ")
private val SWATCHES = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF5EFE6, 0xFF2B2B2B, 0xFFE8D5C4, 0xFFC9D6DF, 0xFFFFE0E6, 0xFFDFF5E1)

@Composable
fun FramePanel(state: EditState, vm: EditorViewModel) {
    val f = FrameMath.clamp(state.frame)
    fun step(t: (FrameState) -> FrameState) = vm.applyStep { it.copy(frame = t(it.frame)) }
    Column(
        Modifier.heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToggleRow("Bật khung", f.active) { on -> step { it.copy(active = on) } }
        // Controls stay editable while the frame is off so settings can be prepared; they apply once it is on.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, r) in RATIOS) {
                FilterChip(selected = f.aspectW == r.first && f.aspectH == r.second, onClick = { step { it.copy(aspectW = r.first, aspectH = r.second) } }, label = { Text(label) })
            }
        }
        LabeledSlider("Lề", f.padding, 0f..0.3f, { v -> vm.update { it.copy(frame = it.frame.copy(padding = v)) } }, vm::commit, reset = 0.05f)
        LabeledSlider("Bo góc", f.cornerRadius, 0f..0.2f, { v -> vm.update { it.copy(frame = it.frame.copy(cornerRadius = v)) } }, vm::commit, reset = 0f)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((key, label) in BACKGROUNDS) {
                FilterChip(selected = f.background == key, onClick = { step { it.copy(background = key) } }, label = { Text(label) })
            }
        }
        if (f.background != "blur") {
            Swatches(f.color) { c -> step { it.copy(color = c) } }
            if (f.background == "gradient") Swatches(f.color2) { c -> step { it.copy(color2 = c) } }
        }
        ToggleRow("Bóng đổ", f.shadow) { on -> step { it.copy(shadow = on) } }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Swatches(selected: Long, onPick: (Long) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in SWATCHES) {
            val on = c == selected
            Box(
                Modifier
                    .size(32.dp)
                    .background(Color(c.toInt()), CircleShape)
                    .border(BorderStroke(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline), CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}
