package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel

/** Face boxes (tap to pick a face) and press-and-hold to compare via [onCompare] (Task 4). */
@Suppress("UNUSED_PARAMETER")
@Composable
fun FaceOverlay(
    state: EditState,
    vm: EditorViewModel,
    preview: Bitmap,
    selected: Int,
    onSelect: (Int) -> Unit,
    onCompare: (Boolean) -> Unit,
    modifier: Modifier,
) {}
