package app.lumen.editor.engine

import app.lumen.editor.model.EditState

/** Uniforms for the lens/stretch block of the develop shader (lens correction, lens vignetting, band stretch). */
object LensUniforms {
    /** [loc] returns a uniform location (-1 when the shader does not declare it, which GL ignores). */
    fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) {
    }
}
