package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Hair field texture (unit 15) and uniforms for the hair block of the develop shader. GL thread only.
 * uHairA = (colour rgb, amount), uHairB = (colour 2 rgb, gloss), uHairC = (mode code, mean luma, show mask 0/1, 0),
 * uHairD = (curl shading, curl waves, strand smoothing, 0).
 */
object HairUniforms {
    private const val UNIT = 15
    private var tex = 0
    private var uploaded: HairField? = null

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

    private fun rgb(argb: Long) = floatArrayOf(((argb shr 16) and 255) / 255f, ((argb shr 8) and 255) / 255f, (argb and 255) / 255f)

    private fun unit(v: Float) = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)

    /** [showMask]: on screen while the hair brush is in use, tint the hair green so the brush has something to follow. */
    fun bind(loc: (String) -> Int, s: EditState, field: HairField?, showMask: Boolean = false) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex == 0) {
            // Created here, on the GL thread, because this object has no other GL entry point.
            tex = GlUtil.newTexture(linear = true, mipmap = false)
            upload(1, 1, ByteArray(4))
            uploaded = null
        } else {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        }
        if (field != null && field !== uploaded) {
            upload(field.width, field.height, field.rgba)
            uploaded = field
        }
        GLES30.glUniform1i(loc("uHairField"), UNIT)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val h = s.hair
        val on = field != null && (HairLook.isActive(s) || showMask)
        GLES30.glUniform1i(loc("uHairOn"), if (on) 1 else 0)
        val a = rgb(h.color)
        val b = rgb(h.color2)
        GLES30.glUniform4f(loc("uHairA"), a[0], a[1], a[2], unit(h.amount))
        GLES30.glUniform4f(loc("uHairB"), b[0], b[1], b[2], unit(h.gloss))
        GLES30.glUniform4f(loc("uHairC"), HairLook.modeCode(h.mode).toFloat(), field?.meanLuma ?: 0.3f, if (showMask) 1f else 0f, 0f)
        GLES30.glUniform4f(loc("uHairD"), HairLook.curlStrength(h), HairStyleWarp.WAVES, unit(h.soften), 0f)
    }
}
