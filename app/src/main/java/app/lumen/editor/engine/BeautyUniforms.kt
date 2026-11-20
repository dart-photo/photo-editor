package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Face mask textures (units 9, 10) and uniforms for the beauty block of the develop shader. GL thread only (Task 3). */
object BeautyUniforms {
    fun onContextCreated() {}

    @Suppress("UNUSED_PARAMETER")
    fun bind(loc: (String) -> Int, s: EditState, render: FaceRender?) {}
}
