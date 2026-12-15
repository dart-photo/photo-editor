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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import app.lumen.editor.ui.theme.brandButtonColors

/** "Ảnh cũ": colourise a black-and-white photo (13 A5) with a strength slider, and one-tap dust / scratch removal (13 A6). */
@Composable
fun OldPhotoPanel(state: EditState, vm: EditorViewModel) {
    val busy = vm.repairBusy
    val colored = state.colorize.mapId != null
    Column(
        // Fixed height so the photo does not move under the finger.
        Modifier.height(230.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(colors = brandButtonColors(), onClick = vm::colorizePhoto, enabled = !busy) { Text(stringResource(if (colored) R.string.op_recolorize else R.string.op_colorize)) }
            if (colored) OutlinedButton(onClick = vm::clearColorize, enabled = !busy) { Text(stringResource(R.string.op_uncolor)) }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (colored) {
            LabeledSlider(
                stringResource(R.string.op_strength), state.colorize.strength, 0f..1f,
                { v -> vm.update { it.copy(colorize = it.colorize.copy(strength = v)) } }, vm::commit, reset = 1f,
            )
        }
        Text(stringResource(R.string.op_colorize_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            OutlinedButton(onClick = vm::removeDust, enabled = !busy) { Text(stringResource(R.string.op_dust)) }
        }
        Text(stringResource(R.string.op_dust_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    }
}
