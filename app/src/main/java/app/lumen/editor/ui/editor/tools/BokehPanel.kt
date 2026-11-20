package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

/** Bokeh panel (Task 3). [brush] null = tap the photo to move the focus; non-null = paint keep-sharp / force-blur strokes. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun BokehPanel(state: EditState, vm: EditorViewModel, brush: Stroke?, onBrush: (Stroke?) -> Unit) {
    Column(Modifier.height(270.dp)) {}
}
