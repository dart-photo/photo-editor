package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Uniforms (and the brush-mask texture on unit 5) for the region block of the develop shader. GL thread only. */
object RegionUniforms {
    /** A new GL context: forget texture ids and cached uploads. */
    fun onContextCreated() {
    }

    fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) {
    }
}
