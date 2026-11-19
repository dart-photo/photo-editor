package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel

/** Handles for the light effects: drag the ray origin / leak anchor, tap to add or pick a spot. */
@Composable
fun LightOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, target: String?, onTarget: (String?) -> Unit, modifier: Modifier) {
}
