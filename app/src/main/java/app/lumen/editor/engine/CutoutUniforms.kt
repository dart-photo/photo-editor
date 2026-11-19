package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.EditState

/** Uniforms and the final cutout mask texture (unit 6) for the cutout block of the develop shader. GL thread only. Stub: Task 2. */
object CutoutUniforms {
    fun onContextCreated() {
    }

    /** [mask] is the refined mask (MaskRefine.compose) or null when there is none yet; [showMask] tints the outside (cutout tool open, on screen). */
    fun bind(loc: (String) -> Int, s: EditState, mask: Mask?, offscreen: Boolean, showMask: Boolean) {
    }
}
