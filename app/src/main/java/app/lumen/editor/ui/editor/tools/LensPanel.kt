package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

/** Lens correction sliders (k1, k2, vignetting). */
@Composable
fun LensPanel(state: EditState, vm: EditorViewModel) {
    val crop = state.crop
    Column(
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LabeledSlider("Méo thùng / gối", crop.lensK1, -1f..1f, { v -> vm.update { it.copy(crop = it.crop.copy(lensK1 = v)) } }, vm::commit, reset = 0f)
        LabeledSlider("Méo bậc cao", crop.lensK2, -1f..1f, { v -> vm.update { it.copy(crop = it.crop.copy(lensK2 = v)) } }, vm::commit, reset = 0f)
        LabeledSlider("Tối góc ống kính", crop.lensVignette, -1f..1f, { v -> vm.update { it.copy(crop = it.crop.copy(lensVignette = v)) } }, vm::commit, reset = 0f)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = {
                vm.applyStep { it.copy(crop = it.crop.copy(lensK1 = 0f, lensK2 = 0f, lensVignette = 0f)) }
            }) { Text("Đặt lại ống kính") }
        }
    }
}
