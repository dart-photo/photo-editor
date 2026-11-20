package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel

/** Tap to set the focus point ([brush] null) or paint bokeh strokes (Task 3). */
@Suppress("UNUSED_PARAMETER")
@Composable
fun BokehOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke?, modifier: Modifier) {}
