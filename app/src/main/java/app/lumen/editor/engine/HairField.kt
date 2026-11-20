package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.HairState

/**
 * What the hair block of the develop shader samples: RGBA8 laid out like the SOURCE (sampled in source uv),
 * R = hair coverage (model mask + brush), G = position along the hair from roots (0) to tips (1) for gradient / rainbow,
 * B, A = 0. [meanLuma] 0..1 = average luma of the photo under the hair (the recolour keeps strands relative to it).
 */
class HairField(val width: Int, val height: Int, val rgba: ByteArray, val meanLuma: Float) {
    init {
        require(width > 0 && height > 0 && rgba.size == width * height * 4) { "bad hair field size" }
    }
}

/** Builds a [HairField] from the stored mask, the brush strokes and the photo. Filled in by batch 13 task 1. */
object HairFieldMath {
    /**
     * [luma] = photo luma 0..1 on the mask grid (mask.width × mask.height), or null; [faces] = detected faces (orient the
     * root → tip axis), may be empty; [srcAspect] = source width / height. Null when no hair is left after the brush.
     */
    @Suppress("UNUSED_PARAMETER")
    fun compose(mask: Mask, s: HairState, faces: List<Face>, luma: FloatArray?, srcAspect: Float): HairField? = null
}
