package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.Stroke
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uniforms (and the brush-mask texture on unit 5) for the region block of the develop shader. GL thread only. */
object RegionUniforms {
    private const val UNIT = 5

    private var tex = 0

    // Stroke lists (by reference) the texture was built from; null entries are non-brush regions.
    private var uploadedKeys: List<Any?>? = null
    private var uploadedAspect = 0f

    /** A new GL context: forget texture ids and cached uploads. */
    fun onContextCreated() {
        tex = 0
        uploadedKeys = null
        uploadedAspect = 0f
    }

    private fun direct(bytes: ByteArray): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.position(0)
        return buf
    }

    /** [hasCutoutMask]: a refined cutout mask exists, so "subject" regions have something to read (else they get weight 0). */
    fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int, hasCutoutMask: Boolean = false, skyMasks: Map<String, app.lumen.editor.engine.ai.Mask> = emptyMap()) {
        val regions = RegionMask.clampAll(s.regions)

        // The texture is created here, on the GL thread, because this object has no other GL entry point.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT)
        if (tex == 0) {
            tex = GlUtil.newTexture()
            GlUtil.uploadRgba(tex, 1, 1, direct(ByteArray(4)))
        }
        val keys = regions.map { if (it.kind == "brush") it.strokes else if (it.kind == "sky") it.maskId?.let(skyMasks::get) else null }
        val aspect = srcW.toFloat() / srcH.coerceAtLeast(1)
        val needBrush = regions.any { it.kind == "brush" || it.kind == "sky" }
        val prev = uploadedKeys
        val same = prev != null && prev.size == keys.size && keys.indices.all { prev[it] === keys[it] }
        // Reference compare like the other uploads; the aspect matters because dabs are stamped round in image space.
        if (needBrush && (!same || aspect != uploadedAspect)) {
            GlUtil.uploadRgba(tex, RegionMask.TEX, RegionMask.TEX, direct(RegionMask.rasterize(regions, aspect) { id -> skyMasks[id] }))
            uploadedKeys = keys
            uploadedAspect = aspect
        } else {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        }
        GLES30.glUniform1i(loc("uRegionMask"), UNIT)
        // Other code in the renderer assumes unit 0 is active.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        val n = MaskedRegion.MAX
        val kind = IntArray(n)
        val geo = FloatArray(n * 4)
        val p = FloatArray(n * 4)
        val a = FloatArray(n * 4)
        val b = FloatArray(n * 4)
        regions.forEachIndexed { i, r ->
            kind[i] = when (r.kind) {
                "linear" -> 1
                "brush", "sky" -> 2
                // 4 = subject without a mask: the shader returns weight 0 (the cutout texture may still hold an old mask).
                "subject" -> if (hasCutoutMask) 3 else 4
                else -> 0
            }
            if (r.kind == "linear") {
                geo[i * 4] = r.x; geo[i * 4 + 1] = r.y; geo[i * 4 + 2] = r.x2; geo[i * 4 + 3] = r.y2
            } else {
                geo[i * 4] = r.x; geo[i * 4 + 1] = r.y; geo[i * 4 + 2] = r.rx; geo[i * 4 + 3] = r.ry
            }
            p[i * 4] = Math.toRadians(r.rotation.toDouble()).toFloat()
            p[i * 4 + 1] = r.feather
            p[i * 4 + 2] = if (r.invert) 1f else 0f
            p[i * 4 + 3] = r.filter
            a[i * 4] = r.exposure; a[i * 4 + 1] = r.contrast; a[i * 4 + 2] = r.highlights; a[i * 4 + 3] = r.shadows
            b[i * 4] = r.saturation; b[i * 4 + 1] = r.temperature; b[i * 4 + 2] = r.tint; b[i * 4 + 3] = r.clarity
        }
        GLES30.glUniform1i(loc("uRegionN"), regions.size)
        GLES30.glUniform1iv(loc("uRegionKind"), n, kind, 0)
        GLES30.glUniform4fv(loc("uRegionGeo"), n, geo, 0)
        GLES30.glUniform4fv(loc("uRegionP"), n, p, 0)
        GLES30.glUniform4fv(loc("uRegionA"), n, a, 0)
        GLES30.glUniform4fv(loc("uRegionB"), n, b, 0)
    }
}
