package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uniforms and the final cutout mask texture (unit 6) for the cutout block of the develop shader. GL thread only. */
object CutoutUniforms {
    private const val UNIT = 6

    private var tex = 0

    // Reference compare, like the other uploads: the refined mask is rebuilt as a new object whenever it changes.
    private var uploaded: Mask? = null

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

    private fun upload(w: Int, h: Int, data: ByteBuffer) {
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, w, h, 0,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, data,
        )
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    }

    private fun setColor(loc: (String) -> Int, name: String, argb: Long) {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        GLES30.glUniform3f(loc(name), r, g, b)
    }

    /** [mask] is the refined mask (MaskRefine.compose) or null when there is none yet; [showMask] tints the outside (cutout tool open, on screen). */
    fun bind(loc: (String) -> Int, s: EditState, mask: Mask?, offscreen: Boolean, showMask: Boolean) {
        // Created here, on the GL thread, because this object has no other GL entry point.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex == 0) {
            tex = GlUtil.newTexture(linear = true, mipmap = true)
            upload(1, 1, direct(ByteArray(1)))
            uploaded = null
        }
        if (mask != null && mask !== uploaded) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            upload(mask.width, mask.height, direct(mask.alpha))
            uploaded = mask
        } else {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        }
        GLES30.glUniform1i(loc("uCutoutMask"), UNIT)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val c = CutoutLook.clamp(s.cutout)
        // The red tint is the point of the tool, so it still needs the pass when the look itself is identity.
        val on = mask != null && (!CutoutLook.isIdentity(c, true) || (showMask && !offscreen))
        GLES30.glUniform1i(loc("uCutoutOn"), if (on) 1 else 0)
        GLES30.glUniform1i(loc("uCutoutShow"), if (showMask && !offscreen) 1 else 0)
        GLES30.glUniform1i(
            loc("uCutoutBg"),
            when (c.background) { "transparent" -> 1; "color" -> 2; "gradient" -> 3; "blur" -> 4; else -> 0 },
        )
        setColor(loc, "uCutoutColor", c.color)
        setColor(loc, "uCutoutColor2", c.color2)
        GLES30.glUniform1f(loc("uCutoutAngle"), Math.toRadians(c.angle.toDouble()).toFloat())
        GLES30.glUniform1f(loc("uCutoutBlur"), c.blur)
        GLES30.glUniform1f(loc("uCutoutShort"), if (mask != null) minOf(mask.width, mask.height).toFloat() else 1f)
        GLES30.glUniform1f(loc("uOutlineW"), c.outlineWidth)
        setColor(loc, "uOutlineColor", c.outlineColor)
        GLES30.glUniform1f(loc("uShadow"), c.shadow)
    }
}
