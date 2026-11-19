package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

@Composable
fun MosaicPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit) {
    Text("Sắp có", modifier = Modifier.padding(16.dp))
}
