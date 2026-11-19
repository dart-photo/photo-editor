package app.lumen.editor.engine

import android.graphics.Bitmap
import app.lumen.editor.model.FrameState

/** Puts the finished image on its canvas. Drawing is filled in by the frame track. */
object FrameRenderer {
    fun apply(image: Bitmap, frame: FrameState): Bitmap = image
}
