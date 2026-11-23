package app.lumen.editor.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ViewZoom
import app.lumen.editor.model.CropState

/**
 * Zoom of the editor preview, shared by the GL view and every overlay (one editor screen at a time). Reset to fit when
 * the tool changes or the editor closes; colour tools never zoom.
 */
object EditorZoom {
    var state by mutableStateOf(ViewZoom.State())
}

/** Where the whole image would sit fitted inside the preview area, before any zoom. */
fun previewFit(viewW: Float, viewH: Float, srcW: Int, srcH: Int, crop: CropState, fullCanvas: Boolean): Geometry.Box {
    val c = if (fullCanvas) crop.fullCanvas() else crop
    val (outW, outH) = Geometry.outputSize(srcW, srcH, c)
    return Geometry.fit(viewW, viewH, outW.toFloat() / outH)
}

/** Where the rendered image sits inside the preview area, zoom included; mirrors EditRenderer.drawToScreen. */
fun previewBox(viewW: Float, viewH: Float, srcW: Int, srcH: Int, crop: CropState, fullCanvas: Boolean): Geometry.Box {
    val fit = previewFit(viewW, viewH, srcW, srcH, crop, fullCanvas)
    return if (fullCanvas) fit else ViewZoom.box(fit, viewW, viewH, EditorZoom.state)
}
