package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Face warp primitives texture (unit 11) for the face warp block of the develop shader. GL thread only. */
object FaceWarpUniforms {
    private const val UNIT = 11
    private const val TEXELS = 2 * FaceWarp.MAX_PRIMS

    private var tex = 0

    // Reference compare, like the other uploads: the view model builds a new array whenever the primitives change.
    private var uploaded: FloatArray? = null

    /** A new GL context: forget the texture id and the cached upload. */
    fun onContextCreated() {
        tex = 0
        uploaded = null
    }

    @Suppress("UNUSED_PARAMETER")
    fun bind(loc: (String) -> Int, s: EditState, render: FaceRender?) {
        // Created here, on the GL thread, because this object has no other GL entry point.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex == 0) {
            // Float textures are not filterable in ES 3.0 without an extension, so NEAREST + texelFetch.
            tex = GlUtil.newTexture(linear = false)
            uploaded = null
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        val prims = render?.prims ?: EMPTY
        if (prims !== uploaded) {
            upload(prims)
            uploaded = prims
        }
        GLES30.glUniform1i(loc("uFaceWarp"), UNIT)
        GLES30.glUniform1i(loc("uFaceWarpCount"), minOf(prims.size / FaceWarp.STRIDE, FaceWarp.MAX_PRIMS))
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun upload(prims: FloatArray) {
        val buf = ByteBuffer.allocateDirect(TEXELS * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(prims, 0, minOf(prims.size, TEXELS * 4))
        buf.position(0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA32F, TEXELS, 1, 0,
            GLES30.GL_RGBA, GLES30.GL_FLOAT, buf,
        )
    }

    private val EMPTY = FloatArray(0)
}
