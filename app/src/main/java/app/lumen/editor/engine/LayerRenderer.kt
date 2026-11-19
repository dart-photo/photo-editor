package app.lumen.editor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import app.lumen.editor.model.Layer

/** Draws overlay layers onto a finished image; shared by preview and export. */
object LayerRenderer {
    fun draw(canvas: Canvas, width: Float, height: Float, layers: List<Layer>, image: (String) -> Bitmap?) {
        // Filled in by the layers track.
    }
}
