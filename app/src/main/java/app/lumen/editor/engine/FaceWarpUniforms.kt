package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Face warp primitives texture (unit 11) for the face warp block of the develop shader. GL thread only (Task 2). */
object FaceWarpUniforms {
    fun onContextCreated() {}

    @Suppress("UNUSED_PARAMETER")
    fun bind(loc: (String) -> Int, s: EditState, render: FaceRender?) {}
}
