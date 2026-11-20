package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Uniforms and the bokeh field texture (unit 7) for the bokeh block of the develop shader. GL thread only (Task 2). */
object BokehUniforms {
    /** A new GL context: forget the texture id and the cached upload. */
    fun onContextCreated() {}

    /** [field] is null until the model has run; [showMask] tints the area kept sharp (bokeh brush in use, on screen). */
    @Suppress("UNUSED_PARAMETER")
    fun bind(loc: (String) -> Int, s: EditState, field: BokehField?, offscreen: Boolean, showMask: Boolean) {}
}
