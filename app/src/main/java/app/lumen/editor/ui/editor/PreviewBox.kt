package app.lumen.editor.ui.editor

import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.CropState

/** Where the rendered image sits inside the preview area; mirrors EditRenderer.drawToScreen. */
fun previewBox(viewW: Float, viewH: Float, srcW: Int, srcH: Int, crop: CropState, fullCanvas: Boolean): Geometry.Box {
    val c = if (fullCanvas) crop.copy(left = 0f, top = 0f, right = 1f, bottom = 1f) else crop
    val (outW, outH) = Geometry.outputSize(srcW, srcH, c)
    return Geometry.fit(viewW, viewH, outW.toFloat() / outH)
}
