package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

/** Tints what is outside the mask and paints refine strokes with [brush] ("solid" adds, "eraser" removes). */
@Composable
fun CutoutOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier) {
}
