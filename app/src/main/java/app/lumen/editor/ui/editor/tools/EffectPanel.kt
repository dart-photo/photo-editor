package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel

@Composable
fun EffectPanel(state: EditState, vm: EditorViewModel) {
    Text("Sắp có", modifier = Modifier.padding(16.dp))
}
