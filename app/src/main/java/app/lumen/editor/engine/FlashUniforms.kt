package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Flash field texture (unit 10, free since batch 24) and uniforms for the flash block of the develop shader. GL thread only. */
object FlashUniforms {
    private const val UNIT = 10

    private var tex = 0

    // Reference compare, like the other uploads: the field is rebuilt as a new object whenever it changes.
    private var uploaded: FlashField? = null

    fun onContextCreated() {
        tex = 0
        uploaded = null
    }

    private fun upload(w: Int, h: Int, bytes: ByteArray) {
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.position(0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
    }

    fun bind(loc: (String) -> Int, s: EditState, field: FlashField?) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex == 0) {
            tex = GlUtil.newTexture(linear = true)
            upload(1, 1, ByteArray(4))
            uploaded = null
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        if (field != null && field !== uploaded) {
            upload(field.width, field.height, field.rgba)
            uploaded = field
        }
        GLES30.glUniform1i(loc("uFlashField"), UNIT)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val f = FlashMath.clamp(s.flash)
        GLES30.glUniform1i(loc("uFlashOn"), if (field != null && FlashMath.isActive(s.flash)) 1 else 0)
        GLES30.glUniform1f(loc("uFlash"), f.flash)
        GLES30.glUniform1f(loc("uFlashAmbient"), f.ambient)
    }
}
