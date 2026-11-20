package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel

/** Face panel (Task 4): detection, face picker, auto beauty, skin, eyes & teeth, reshape, cover faces. [selected] = face index. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun FacePanel(state: EditState, vm: EditorViewModel, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.height(270.dp)) {}
}
