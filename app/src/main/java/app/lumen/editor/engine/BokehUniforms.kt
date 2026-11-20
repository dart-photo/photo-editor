package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uniforms and the bokeh field texture (unit 7) for the bokeh block of the develop shader. GL thread only. */
object BokehUniforms {
    private const val UNIT = 7

    private var tex = 0

    // Reference compare, like the other uploads: the field is rebuilt as a new object whenever it changes.
    private var uploaded: BokehField? = null

    /** A new GL context: forget the texture id and the cached upload. */
    fun onContextCreated() {
        tex = 0
        uploaded = null
    }

    private fun direct(bytes: ByteArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.position(0)
        return buf
    }

    // Mipmapped so a coarse kernel sample reads the same footprint of the field as of the colour (see the bokeh block).
    private fun upload(w: Int, h: Int, data: ByteBuffer) {
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, data,
        )
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    }

    /** [field] is null until the model has run; [showMask] tints the area kept sharp (bokeh brush in use, on screen). */
    fun bind(loc: (String) -> Int, s: EditState, field: BokehField?, offscreen: Boolean, showMask: Boolean) {
        // Created here, on the GL thread, because this object has no other GL entry point.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex == 0) {
            tex = GlUtil.newTexture(linear = true, mipmap = true)
            upload(1, 1, direct(ByteArray(4)))
            uploaded = null
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        if (field != null && field !== uploaded) {
            upload(field.width, field.height, direct(field.rgba))
            uploaded = field
        }
        GLES30.glUniform1i(loc("uBokehField"), UNIT)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val b = BokehLook.clamp(s.bokeh)
        val on = field != null && !BokehLook.isIdentity(b, true)
        GLES30.glUniform1i(loc("uBokehOn"), if (on) 1 else 0)
        GLES30.glUniform1f(loc("uBokehFocus"), field?.focusDepth?.takeUnless { it.isNaN() }?.coerceIn(0f, 1f) ?: 0f)
        GLES30.glUniform1f(loc("uBokehAmount"), b.amount)
        GLES30.glUniform1f(loc("uBokehRange"), b.range)
        GLES30.glUniform1i(loc("uBokehShape"), BokehLook.shapeCode(b.shape))
        GLES30.glUniform1f(loc("uBokehHighlight"), b.highlight)
        GLES30.glUniform1i(loc("uBokehShow"), if (showMask && !offscreen && field != null) 1 else 0)
    }
}
