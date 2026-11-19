package app.lumen.editor.engine

import android.graphics.Bitmap
import app.lumen.editor.model.CloneState

/** Applies clone/heal strokes to a copy of the source. Filled in by the clone track. */
object ClonePatch {
    fun apply(source: Bitmap, clone: CloneState): Bitmap = source
}
