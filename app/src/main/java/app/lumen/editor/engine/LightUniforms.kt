package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Uniforms for the light-effects block of the develop shader (rays, ambient wash, spots, leaks). */
object LightUniforms {
    /** [loc] returns a uniform location (-1 when the shader does not declare it, which GL ignores). */
    fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) {
    }
}
