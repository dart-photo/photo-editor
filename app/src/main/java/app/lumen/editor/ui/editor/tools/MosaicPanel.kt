package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.ui.Alignment
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

@Composable
fun MosaicPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit) {
    val m = MosaicMask.clamp(state.mosaic)
    val hasStrokes = state.mosaic.strokes.isNotEmpty()
    val eraser = brush.brush == "eraser"
    val rect = brush.brush == MosaicMask.RECT
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = m.style == "pixel", onClick = { vm.applyStep { it.copy(mosaic = it.mosaic.copy(style = "pixel")) } }, label = { Text(stringResource(R.string.tb_mosaic_pixel)) })
            FilterChip(selected = m.style == "blur", onClick = { vm.applyStep { it.copy(mosaic = it.mosaic.copy(style = "blur")) } }, label = { Text(stringResource(R.string.tb_mosaic_blur)) })
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = !eraser && !rect, onClick = { onBrush(brush.copy(brush = "solid")) }, label = { Text(stringResource(R.string.tb_mosaic_cover)) })
            FilterChip(selected = rect, onClick = { onBrush(brush.copy(brush = MosaicMask.RECT)) }, label = { Text(stringResource(R.string.tb_mosaic_rect)) })
            FilterChip(selected = eraser, onClick = { onBrush(brush.copy(brush = "eraser")) }, label = { Text(stringResource(R.string.tb_eraser)) })
        }
        // "Che mặt tự động" (13 C7): every face, or every face but the main person's.
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(enabled = !vm.mosaicBusy, onClick = { vm.autoMosaicFaces(skipLargest = false) }) { Text(stringResource(R.string.tb_mosaic_auto_faces)) }
            OutlinedButton(enabled = !vm.mosaicBusy, onClick = { vm.autoMosaicFaces(skipLargest = true) }) { Text(stringResource(R.string.tb_mosaic_auto_except)) }
            if (vm.mosaicBusy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        LabeledSlider(stringResource(R.string.tb_brush_size), brush.width, 0.01f..0.15f, { onBrush(brush.copy(width = it)) }, {}, reset = 0.05f)
        LabeledSlider(stringResource(R.string.tb_mosaic_size), m.size, 0.005f..0.1f, { v -> vm.update { it.copy(mosaic = it.mosaic.copy(size = v)) } }, vm::commit, reset = 0.03f)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = hasStrokes,
                onClick = { vm.applyStep { it.copy(mosaic = it.mosaic.copy(strokes = it.mosaic.strokes.dropLast(1))) } },
            ) { Text(stringResource(R.string.tb_undo_stroke)) }
            OutlinedButton(
                enabled = hasStrokes,
                onClick = { vm.applyStep { it.copy(mosaic = it.mosaic.copy(strokes = emptyList())) } },
            ) { Text(stringResource(R.string.tb_clear_all)) }
        }
    }
}
