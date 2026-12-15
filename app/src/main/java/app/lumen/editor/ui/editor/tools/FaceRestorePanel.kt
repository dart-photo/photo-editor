package app.lumen.editor.ui.editor.tools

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

/** "Nét mặt AI" (09 siêu nét khuôn mặt): restore every face with GFPGAN, then blend it with the strength slider. */
@Composable
fun FaceRestorePanel(state: EditState, vm: EditorViewModel) {
    val busy = vm.restoreBusy
    val restored = state.restore.patches.isNotEmpty()
    Column(
        // Fixed height so the photo does not move under the finger.
        Modifier.height(170.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(if (busy) R.string.fr_working else R.string.fr_hint),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(colors = brandButtonColors(), enabled = !busy, onClick = vm::restoreFaces) { Text(stringResource(R.string.fr_apply)) }
            OutlinedButton(enabled = restored && !busy, onClick = { vm.applyStep { it.copy(restore = it.restore.copy(patches = emptyList())) } }) {
                Text(stringResource(R.string.fr_clear))
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
        }
        if (restored) {
            LabeledSlider(
                stringResource(R.string.fr_strength),
                state.restore.strength,
                0f..1f,
                { v -> vm.update { it.copy(restore = it.restore.copy(strength = v)) } },
                vm::commit,
                reset = 1f,
            )
        }
    }
}
