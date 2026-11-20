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
import app.lumen.editor.ui.editor.CurveEditor
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

@Composable
fun CurvesPanel(state: EditState, vm: EditorViewModel) {
    var channel by remember { mutableStateOf(CurveChannel.Master) }
    val color = when (channel) {
        CurveChannel.Master -> MaterialTheme.colorScheme.onSurface
        CurveChannel.Red -> Color(0xFFFF5252)
        CurveChannel.Green -> Color(0xFF69F0AE)
        CurveChannel.Blue -> Color(0xFF448AFF)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CurveChannel.entries.forEach { ch ->
                FilterChip(selected = ch == channel, onClick = { channel = ch }, label = { Text(ch.label) })
            }
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(curves = s.curves.with(channel, app.lumen.editor.model.CurvesState.IDENTITY)) } }) { Text(stringResource(R.string.ta_reset)) }
        }
        CurveEditor(
            points = state.curves[channel],
            color = color,
            onChange = { pts -> vm.update { s -> s.copy(curves = s.curves.with(channel, pts)) } },
            onCommit = vm::commit,
            modifier = Modifier.padding(8.dp).size(200.dp).border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
        )
    }
}
