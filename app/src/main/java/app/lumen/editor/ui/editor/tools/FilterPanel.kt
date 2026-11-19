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
