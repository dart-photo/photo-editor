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
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

@Composable
fun LocalPanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit) {
    val points = state.localPoints
    val idx = selected?.takeIf { it in points.indices }
    if (points.isEmpty()) {
        Text(stringResource(R.string.tb_local_place_hint, LocalPoint.MAX), modifier = Modifier.padding(16.dp))
        return
    }
    fun edit(transform: (LocalPoint) -> LocalPoint) {
        val i = idx ?: return
        vm.update { s ->
            if (i !in s.localPoints.indices) s
            else s.copy(localPoints = s.localPoints.toMutableList().also { it[i] = LocalMath.clamp(transform(it[i])) })
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        if (idx == null) {
            Text(stringResource(R.string.tb_local_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        } else {
            val p = points[idx]
            LabeledSlider(stringResource(R.string.tb_exposure), p.exposure, -1f..1f, { v -> edit { it.copy(exposure = v) } }, vm::commit)
            LabeledSlider(stringResource(R.string.tb_contrast), p.contrast, -1f..1f, { v -> edit { it.copy(contrast = v) } }, vm::commit)
            LabeledSlider(stringResource(R.string.tb_saturation), p.saturation, -1f..1f, { v -> edit { it.copy(saturation = v) } }, vm::commit)
            LabeledSlider(stringResource(R.string.tb_temperature), p.temperature, -1f..1f, { v -> edit { it.copy(temperature = v) } }, vm::commit)
            LabeledSlider(stringResource(R.string.tb_radius), p.radius, 0.05f..1f, { v -> edit { it.copy(radius = v) } }, vm::commit, reset = 0.25f)
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (idx != null) {
                OutlinedButton(onClick = {
                    vm.applyStep { s -> s.copy(localPoints = s.localPoints.filterIndexed { i, _ -> i != idx }) }
                    onSelect(null)
                }) { Text(stringResource(R.string.tb_delete_point)) }
            }
            OutlinedButton(onClick = {
                vm.applyStep { it.copy(localPoints = emptyList()) }
                onSelect(null)
            }) { Text(stringResource(R.string.tb_delete_all)) }
        }
    }
}
