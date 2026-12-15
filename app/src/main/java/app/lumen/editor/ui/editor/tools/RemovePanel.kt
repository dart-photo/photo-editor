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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import app.lumen.editor.ui.theme.brandButtonColors

/**
 * [strokes] are the pending (not yet removed) brush strokes in source uv, held by the editor screen. [tapMode]: taps select
 * an object with MobileSAM instead of painting; [subtract]: those taps remove from the selection.
 */
@Composable
fun RemovePanel(
    vm: EditorViewModel,
    brush: Stroke,
    onBrush: (Stroke) -> Unit,
    strokes: List<Stroke>,
    onStrokes: (List<Stroke>) -> Unit,
    tapMode: Boolean,
    onTapMode: (Boolean) -> Unit,
    subtract: Boolean,
    onSubtract: (Boolean) -> Unit,
) {
    val busy = vm.removalBusy
    val hasWork = strokes.isNotEmpty() || vm.removalSelection != null
    Column(
        // Fixed height so the photo does not move under the finger.
        Modifier.height(190.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = !tapMode, onClick = { onTapMode(false) }, label = { Text(stringResource(R.string.rm_mode_brush)) })
            FilterChip(selected = tapMode, onClick = { onTapMode(true) }, label = { Text(stringResource(R.string.rm_mode_tap)) })
            if (tapMode) FilterChip(selected = subtract, onClick = { onSubtract(!subtract) }, label = { Text(stringResource(R.string.rm_tap_subtract)) })
            OutlinedButton(enabled = !busy, onClick = vm::findBystanders) { Text(stringResource(R.string.rm_bystanders)) }
        }
        Text(
            stringResource(if (tapMode) R.string.rm_tap_hint else R.string.rm_hint),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (!tapMode) LabeledSlider(stringResource(R.string.ta_brush_size), brush.width, 0.01f..0.2f, { onBrush(brush.copy(width = it)) }, {}, reset = 0.05f)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(colors = brandButtonColors(), enabled = hasWork && !busy, onClick = { if (vm.removeObject(strokes)) onStrokes(emptyList()) }) { Text(stringResource(R.string.rm_apply)) }
            OutlinedButton(enabled = hasWork && !busy, onClick = {
                onStrokes(emptyList())
                vm.clearRemovalSelection()
            }) { Text(stringResource(if (tapMode) R.string.rm_clear_selection else R.string.rm_redo)) }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
        }
    }
}
