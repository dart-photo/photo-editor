package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Face mask textures (units 9, 10) and uniforms for the beauty block of the develop shader. GL thread only. */
object BeautyUniforms {
    private const val UNIT_A = 9
    private const val UNIT_B = 10

    private var texA = 0
    private var texB = 0

    // Reference compare, like the other uploads: the view model builds new arrays whenever the masks change.
    private var uploadedA: ByteArray? = null
    private var uploadedB: ByteArray? = null

    /** A new GL context: forget the texture ids and the cached uploads. */
    fun onContextCreated() {
        texA = 0
        texB = 0
        uploadedA = null
        uploadedB = null
    }

    private fun direct(bytes: ByteArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.position(0)
        return buf
    }

    private fun upload(w: Int, h: Int, data: ByteBuffer) {
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, data,
        )
    }

    // Created lazily here, on the GL thread, because this object has no other GL entry point.
    private fun ensure(unit: Int, current: Int): Int {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        if (current != 0) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, current)
            return current
        }
        val t = GlUtil.newTexture(linear = true, mipmap = false)
        upload(1, 1, direct(ByteArray(4)))
        return t
    }

    fun bind(loc: (String) -> Int, s: EditState, render: FaceRender?) {
        val fresh = texA == 0 || texB == 0
        texA = ensure(UNIT_A, texA)
        if (fresh) uploadedA = null
        if (render != null && render.maskA !== uploadedA) {
            upload(render.maskWidth, render.maskHeight, direct(render.maskA))
            uploadedA = render.maskA
        }
        GLES30.glUniform1i(loc("uBeautyMaskA"), UNIT_A)

        texB = ensure(UNIT_B, texB)
        if (fresh) uploadedB = null
        if (render != null && render.maskB !== uploadedB) {
            upload(render.maskWidth, render.maskHeight, direct(render.maskB))
            uploadedB = render.maskB
        }
        GLES30.glUniform1i(loc("uBeautyMaskB"), UNIT_B)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val on = render != null && !BeautyLook.isIdentity(s.face.edits)
        GLES30.glUniform1i(loc("uBeautyOn"), if (on) 1 else 0)
    }
}
