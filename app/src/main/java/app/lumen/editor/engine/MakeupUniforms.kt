package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Makeup layer textures (units 12, 13, 14) and uniforms for the makeup block of the develop shader. GL thread only. */
object MakeupUniforms {
    private val UNITS = intArrayOf(12, 13, 14)
    private val NAMES = arrayOf("uMakeupTint", "uMakeupLight", "uMakeupOver")
    private val tex = IntArray(3)

    // Reference compare, like the other uploads: the view model builds a new render whenever the makeup changes.
    private var uploaded: MakeupRender? = null

    /** A new GL context: forget the texture ids and the cached upload. */
    fun onContextCreated() {
        tex.fill(0)
        uploaded = null
    }

    private fun upload(w: Int, h: Int, bytes: ByteArray) {
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.position(0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
    }

    fun bind(loc: (String) -> Int, s: EditState, render: MakeupRender?) {
        var fresh = false
        for (k in 0..2) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNITS[k])
            if (tex[k] == 0) {
                // Created here, on the GL thread, because this object has no other GL entry point.
                tex[k] = GlUtil.newTexture(linear = true, mipmap = false)
                upload(1, 1, ByteArray(4))
                fresh = true
            } else {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[k])
            }
        }
        if (fresh) uploaded = null
        if (render != null && render !== uploaded) {
            val layers = arrayOf(render.tint, render.light, render.over)
            for (k in 0..2) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNITS[k])
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[k])
                upload(render.width, render.height, layers[k])
            }
            uploaded = render
        }
        for (k in 0..2) GLES30.glUniform1i(loc(NAMES[k]), UNITS[k])
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val on = render != null && MakeupLook.isActive(s)
        GLES30.glUniform1i(loc("uMakeupOn"), if (on) 1 else 0)
        if (render != null) GLES30.glUniform4f(loc("uMakeupBox"), render.left, render.top, render.right, render.bottom)
    }
}
