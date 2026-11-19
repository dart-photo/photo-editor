package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState

/** Uniforms for the wheel block (midtone tint) of the develop shader. */
object WheelUniforms {
    fun bind(loc: (String) -> Int, s: EditState) {
        val t = s.splitTone
        // NaN drafts would poison the whole image; treat them as "off".
        val amount = if (t.midAmount.isNaN()) 0f else t.midAmount.coerceIn(0f, 1f)
        val hue = if (t.midHue.isNaN()) 0f else t.midHue.coerceIn(0f, 1f)
        GLES30.glUniform1f(loc("uMidHue"), hue)
        GLES30.glUniform1f(loc("uMidAmount"), amount)
    }
}
