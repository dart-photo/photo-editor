package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.CloneStroke
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** The chosen source point is kept in [brush].points (source uv); empty means the next tap picks it. */
@Composable
fun ClonePanel(state: EditState, vm: EditorViewModel, brush: CloneStroke, onBrush: (CloneStroke) -> Unit) {
    val hasStrokes = state.clone.strokes.isNotEmpty()
    val hasSource = brush.points.size >= 2
    val heal = brush.mode == "heal"
    val conceal = brush.mode == "conceal"
    val needsSource = cloneNeedsSource(brush.mode)
    Column(
        // Fixed height: the hint line comes and goes, and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = !heal && !conceal, onClick = { onBrush(brush.copy(mode = "clone")) }, label = { Text(stringResource(R.string.ta_clone_clone)) })
            FilterChip(selected = heal, onClick = { onBrush(brush.copy(mode = "heal")) }, label = { Text(stringResource(R.string.ta_clone_heal)) })
            FilterChip(selected = conceal, onClick = { onBrush(brush.copy(mode = "conceal")) }, label = { Text(stringResource(R.string.ta_clone_conceal)) })
            if (needsSource) OutlinedButton(onClick = { onBrush(brush.copy(points = emptyList())) }) { Text(stringResource(R.string.ta_clone_pick_source)) }
        }
        if (needsSource && !hasSource) {
            Text(
                stringResource(R.string.ta_clone_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        LabeledSlider(stringResource(R.string.ta_brush_size), brush.width, 0.01f..0.2f, { onBrush(brush.copy(width = it)) }, {}, reset = 0.05f)
        LabeledSlider(stringResource(R.string.ta_hardness), brush.hardness, 0f..1f, { onBrush(brush.copy(hardness = it)) }, {}, reset = 0.5f)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                enabled = hasStrokes,
                onClick = { vm.applyStep { it.copy(clone = it.clone.copy(strokes = it.clone.strokes.dropLast(1))) } },
            ) { Text(stringResource(R.string.ta_undo_stroke)) }
            OutlinedButton(
                enabled = hasStrokes,
                onClick = { vm.applyStep { it.copy(clone = it.clone.copy(strokes = emptyList())) } },
            ) { Text(stringResource(R.string.ta_clear_all)) }
        }
    }
}
