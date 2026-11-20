package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.BokehState

/**
 * Everything the bokeh shader samples, packed into one RGBA8 texture laid out like the SOURCE image (sampled in source uv):
 * R = depth (255 = nearest; the subject flattened to one depth), G = subject mask (feathered), B = brush "keep sharp",
 * A = brush "force blur". [focusDepth] 0..1 is the depth that stays sharp.
 */
class BokehField(val width: Int, val height: Int, val rgba: ByteArray, val focusDepth: Float) {
    init {
        require(width > 0 && height > 0 && rgba.size == width * height * 4) { "bad bokeh field size" }
    }
}

/** Builds a [BokehField] from the stored masks and the bokeh state (Task 1). */
object BokehFieldMath {
    /** Null when there is nothing to blur with: no depth map and no subject mask. [srcAspect] = source width / height. */
    fun compose(depth: Mask?, subject: Mask?, s: BokehState, srcAspect: Float): BokehField? = null
}
