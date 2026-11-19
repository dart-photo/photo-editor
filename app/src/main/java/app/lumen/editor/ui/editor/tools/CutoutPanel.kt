package app.lumen.editor.ui.editor.tools

import androidx.compose.runtime.Composable
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

/** Background removal: run the model, refine with brushes and edge sliders, pick the new background. */
@Composable
fun CutoutPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit) {
}
