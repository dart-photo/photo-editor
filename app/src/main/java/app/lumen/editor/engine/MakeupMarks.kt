package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupStroke

/** Moles / freckles and makeup-pen strokes (04 §4.1). Filled in by batch 12 task 3. */
object MakeupMarks {
    @Suppress("UNUSED_PARAMETER")
    fun paintMoles(canvas: MakeupCanvas, face: Face, frame: FaceFrame, m: Makeup) {
    }

    @Suppress("UNUSED_PARAMETER")
    fun paintStrokes(canvas: MakeupCanvas, strokes: List<MakeupStroke>, srcW: Int, srcH: Int) {
    }
}
