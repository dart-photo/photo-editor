package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Face mask texture array (unit 9; layers 0..2 = maskA, maskB, maskC) and uniforms for the beauty block of the develop
 * shader. One array instead of three 2D textures because all 16 fragment texture units are in use; unit 10 is free since batch 24.
 * GL thread only.
 */
object BeautyUniforms {
    private const val UNIT = 9
    private const val LAYERS = 3

    private var tex = 0

    // Reference compare, like the other uploads: the view model builds a new FaceRender whenever the masks change.
    private var uploaded: FaceRender? = null

    /** A new GL context: forget the texture id and the cached upload. */
    fun onContextCreated() {
        tex = 0
        uploaded = null
    }

    private fun upload(w: Int, h: Int, layers: List<ByteArray>) {
        val layer = w * h * 4
        val buf = ByteBuffer.allocateDirect(layer * LAYERS).order(ByteOrder.nativeOrder())
        // A short array (never expected) is padded with zeros so GL never reads past the buffer.
        for (bytes in layers) {
            val start = buf.position()
            buf.put(bytes, 0, minOf(bytes.size, layer))
            buf.position(start + layer)
        }
        buf.position(0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(
            GLES30.GL_TEXTURE_2D_ARRAY, 0, GLES30.GL_RGBA8, w, h, LAYERS, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf,
        )
    }

    // Created lazily here, on the GL thread, because this object has no other GL entry point.
    private fun ensure() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex != 0) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, tex)
            return
        }
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, tex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        uploaded = null
        // 1 × 1 of zeros until the first bake, so the sampler is always complete.
        upload(1, 1, List(LAYERS) { ByteArray(4) })
    }

    fun bind(loc: (String) -> Int, s: EditState, render: FaceRender?) {
        ensure()
        if (render != null && render !== uploaded) {
            upload(render.maskWidth, render.maskHeight, listOf(render.maskA, render.maskB, render.maskC))
            uploaded = render
        }
        GLES30.glUniform1i(loc("uBeautyMasks"), UNIT)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val on = render != null && !BeautyLook.isIdentity(s.face.edits)
        GLES30.glUniform1i(loc("uBeautyOn"), if (on) 1 else 0)
    }
}
