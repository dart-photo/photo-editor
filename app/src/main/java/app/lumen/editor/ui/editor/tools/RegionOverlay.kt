package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

/** Handles for the selected region (ellipse / gradient line) or brush painting into it. */
@Composable
fun RegionOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, modifier: Modifier) {
}
