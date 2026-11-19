package app.lumen.editor.engine

import app.lumen.editor.model.WarpState

/** Displacement field for liquify and reshape. Filled in by the warp track. */
object WarpField {
    const val SIZE = 256

    /** SIZE*SIZE*2 backward offsets in source uv. */
    fun build(warp: WarpState, srcAspect: Float): FloatArray = FloatArray(SIZE * SIZE * 2)
}
