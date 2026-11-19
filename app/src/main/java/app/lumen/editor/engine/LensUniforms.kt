package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState

/** Uniforms for the lens/stretch block of the develop shader (lens correction, lens vignetting, band stretch). */
object LensUniforms {
    /** [loc] returns a uniform location (-1 when the shader does not declare it, which GL ignores). */
    fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) {
        val c = s.crop
        // Repair here as the Geometry functions do, so the shader and the overlays see the same numbers.
        fun k(v: Float) = if (v.isNaN()) 0f else v.coerceIn(-1f, 1f)
        val (top, bottom, amount) = Geometry.stretchBand(c)
        GLES30.glUniform2f(loc("uLensK"), k(c.lensK1), k(c.lensK2))
        GLES30.glUniform1f(loc("uLensAspect"), srcW.toFloat() / srcH.coerceAtLeast(1))
        GLES30.glUniform1f(loc("uLensVig"), k(c.lensVignette))
        GLES30.glUniform3f(loc("uStretchBand"), top, bottom, amount)
        GLES30.glUniform1f(loc("uStretchH"), Geometry.stretchFactor(c))
    }
}
