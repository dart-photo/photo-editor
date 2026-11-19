package app.lumen.editor.ui.editor.tools

import androidx.compose.runtime.Composable
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

/** Local masks: add radial / linear / brush regions and their adjustment sliders. */
@Composable
fun RegionPanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, onBrush: (Stroke) -> Unit) {
}
