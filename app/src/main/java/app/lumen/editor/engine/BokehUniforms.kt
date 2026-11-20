package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uniforms and the bokeh field texture (unit 7) for the bokeh block of the develop shader. GL thread only. */
object BokehUniforms {
    private const val UNIT = 7
    private const val FILL_UNIT = 8

    private var fillTex = 0
    private var uploadedFill: IntArray? = null

    private var tex = 0

    // Reference compare, like the other uploads: the field is rebuilt as a new object whenever it changes.
    private var uploaded: BokehField? = null

    /** A new GL context: forget the texture id and the cached upload. */
    fun onContextCreated() {
        tex = 0
        uploaded = null
        fillTex = 0
        uploadedFill = null
    }

    private fun argbToRgba(px: IntArray): ByteArray {
        val out = ByteArray(px.size * 4)
        for (i in px.indices) {
            val p = px[i]
            out[i * 4] = (p shr 16).toByte(); out[i * 4 + 1] = (p shr 8).toByte(); out[i * 4 + 2] = p.toByte(); out[i * 4 + 3] = 0xFF.toByte()
        }
        return out
    }

    // Subject-free photo (unit 8), uploaded only when the fill array changes, not on every field rebuild.
    private fun bindFill(loc: (String) -> Int, field: BokehField?) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + FILL_UNIT)
        if (fillTex == 0) {
            fillTex = GlUtil.newTexture(linear = true, mipmap = true)
            upload(1, 1, direct(ByteArray(4)))
            uploadedFill = null
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fillTex)
        val fill = field?.fill
        if (field != null && fill != null && fill !== uploadedFill) {
            upload(field.width, field.height, direct(argbToRgba(fill)))
            uploadedFill = fill
        }
        GLES30.glUniform1i(loc("uBokehFill"), FILL_UNIT)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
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

        bindFill(loc, field)
        // The fill only helps while the subject is sharp; a blurred foreground subject should still spill over the background.
        val sd = field?.subjectDepth ?: -1f
        val useFill = on && field.fill != null && sd >= 0f && BokehLook.coc(sd, field.focusDepth, b.range, 0f, 0f) < 0.2f
        GLES30.glUniform1i(loc("uBokehUseFill"), if (useFill) 1 else 0)

        val lights = if (on) field.lights else FloatArray(0)
        val count = minOf(lights.size / BokehExtras.STRIDE, BokehExtras.MAX_LIGHTS)
        val packed = FloatArray(BokehExtras.MAX_LIGHTS * 8)
        for (i in 0 until count) {
            val o = i * BokehExtras.STRIDE
            packed[i * 8] = lights[o]; packed[i * 8 + 1] = lights[o + 1]; packed[i * 8 + 2] = lights[o + 5]
            packed[i * 8 + 4] = lights[o + 2]; packed[i * 8 + 5] = lights[o + 3]; packed[i * 8 + 6] = lights[o + 4]
        }
        GLES30.glUniform1i(loc("uBokehLightCount"), count)
        // Two vec4 per light: (u, v, depth, -) and (r, g, b, -).
        GLES30.glUniform4fv(loc("uBokehLight"), BokehExtras.MAX_LIGHTS * 2, packed, 0)
    }
}
