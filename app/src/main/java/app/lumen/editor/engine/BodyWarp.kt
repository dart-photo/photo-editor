package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.model.BodyState

/**
 * Automatic body reshape as a displacement field in SOURCE uv, same layout as [WarpField] (SIZE × SIZE × 2 backward
 * offsets: the pixel at grid uv samples the source at uv + offset), added to the liquify field by the renderer.
 * Filled in by batch 14 task 2.
 */
object BodyWarp {
    const val SIZE = WarpField.SIZE

    /** True when any shape slider (not the stretch ones) is non-zero. */
    fun isActive(s: BodyState): Boolean =
        listOf(s.slim, s.waist, s.legs, s.arms, s.chest, s.hips, s.shoulders, s.neck, s.head).any { !it.isNaN() && it != 0f }

    /** Null when nothing is reshaped. [mask] = person mask (may be null: no background protection then); [srcAspect] = width / height. */
    @Suppress("UNUSED_PARAMETER")
    fun build(pose: Pose, mask: Mask?, s: BodyState, srcAspect: Float): FloatArray? = null
}
