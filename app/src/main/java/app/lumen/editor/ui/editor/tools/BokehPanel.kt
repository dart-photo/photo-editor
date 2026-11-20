package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.BokehState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** Bokeh panel. [brush] null = tap the photo to move the focus; non-null = paint keep-sharp / force-blur strokes. */
@Composable
fun BokehPanel(state: EditState, vm: EditorViewModel, brush: Stroke?, onBrush: (Stroke?) -> Unit) {
    val b = state.bokeh
    val busy = vm.bokehBusy

    fun edit(transform: (BokehState) -> BokehState) = vm.update { s -> s.copy(bokeh = transform(s.bokeh)) }
    fun step(transform: (BokehState) -> BokehState) = vm.applyStep { s -> s.copy(bokeh = transform(s.bokeh)) }

    Column(
        // Fixed height: the content changes with the model state and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!bokehReady(b)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { vm.runBokeh("dslr") }, enabled = !busy) { Text(stringResource(R.string.ta_bokeh_dslr)) }
                OutlinedButton(onClick = { vm.runBokeh("classic") }, enabled = !busy) { Text(stringResource(R.string.ta_bokeh_classic)) }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            Text(
                stringResource(R.string.ta_on_device_note),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }

        // Tool: tap to focus, or one of the two brushes.
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = brush == null, onClick = { onBrush(null) }, label = { Text(stringResource(R.string.ta_bokeh_tap_focus)) })
            FilterChip(
                selected = brush?.brush == "solid",
                onClick = { onBrush(Stroke(brush = "solid", width = brush?.width ?: 0.05f)) },
                label = { Text(stringResource(R.string.ta_bokeh_keep_sharp)) },
            )
            FilterChip(
                selected = brush?.brush == "eraser",
                onClick = { onBrush(Stroke(brush = "eraser", width = brush?.width ?: 0.05f)) },
                label = { Text(stringResource(R.string.ta_blur)) },
            )
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (brush != null) {
            LabeledSlider(stringResource(R.string.ta_brush_size), brush.width, 0.01f..0.15f, { v -> onBrush(brush.copy(width = v)) }, {}, reset = 0.05f)
        }

        LabeledSlider(stringResource(R.string.ta_blur_amount), b.amount, 0f..1f, { v -> edit { it.copy(amount = v) } }, vm::commit, reset = 0.5f)
        LabeledSlider(stringResource(R.string.ta_bokeh_range), b.range, 0f..1f, { v -> edit { it.copy(range = v) } }, vm::commit, reset = 0.15f)
        if (b.maskId != null) {
            LabeledSlider(stringResource(R.string.ta_edge_softness), b.feather, 0f..1f, { v -> edit { it.copy(feather = v) } }, vm::commit, reset = 0.3f)
        }
        LabeledSlider(stringResource(R.string.ta_bokeh_highlights), b.highlight, 0f..1f, { v -> edit { it.copy(highlight = v) } }, vm::commit, reset = 0.4f)

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BOKEH_SHAPES.forEach { (id, labelRes) ->
                FilterChip(selected = b.shape == id, onClick = { step { it.copy(shape = id) } }, label = { Text(stringResource(labelRes)) })
            }
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { step { it.copy(focusX = null, focusY = null) } }) { Text(stringResource(R.string.ta_bokeh_focus_subject)) }
            if (b.strokes.isNotEmpty()) {
                OutlinedButton(onClick = { step { it.copy(strokes = emptyList()) } }) { Text(stringResource(R.string.ta_bokeh_clear_strokes)) }
            }
            OutlinedButton(onClick = { vm.runBokeh(b.mode) }, enabled = !busy) { Text(stringResource(R.string.ta_bokeh_rerun)) }
            // Switching mode needs the models again (classic drops the depth map), so it re-runs instead of flipping a flag.
            FilterChip(selected = b.mode == "dslr", enabled = !busy, onClick = { if (b.mode != "dslr") vm.runBokeh("dslr") }, label = { Text("DSLR") })
            FilterChip(selected = b.mode == "classic", enabled = !busy, onClick = { if (b.mode != "classic") vm.runBokeh("classic") }, label = { Text(stringResource(R.string.ta_bokeh_mode_classic)) })
            if (busy) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterVertically), strokeWidth = 2.dp)
        }
    }
}
