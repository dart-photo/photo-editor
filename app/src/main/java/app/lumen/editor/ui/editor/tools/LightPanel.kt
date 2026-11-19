package app.lumen.editor.ui.editor.tools

import androidx.compose.runtime.Composable
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel

/** Light effects panel: rays, ambient wash, spots, leaks. [target] is "rays", "leak" or "spot:<index>". */
@Composable
fun LightPanel(state: EditState, vm: EditorViewModel, target: String?, onTarget: (String?) -> Unit) {
}
