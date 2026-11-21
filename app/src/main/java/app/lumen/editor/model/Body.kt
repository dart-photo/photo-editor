package app.lumen.editor.model

import kotlinx.serialization.Serializable

/**
 * Automatic body reshape (04 §4.3). [pose] = 33 MediaPipe pose landmarks as (u, v, visibility) triples in SOURCE uv
 * (empty until detection has run); [maskId] = MaskStore id of the person mask. Shape sliders −1..1 (0 = untouched,
 * positive = slimmer / bigger as the label says). [legsLong] and [height] 0..1 drive the crop stretch band (they make the
 * picture taller, like 04 §4.5). [protect] limits the warp to the person and a soft margin around them (背景保护).
 */
@Serializable
data class BodyState(
    val pose: List<Float> = emptyList(),
    val maskId: String? = null,
    val slim: Float = 0f,
    val waist: Float = 0f,
    val legs: Float = 0f,
    val arms: Float = 0f,
    val chest: Float = 0f,
    val hips: Float = 0f,
    val shoulders: Float = 0f,
    val neck: Float = 0f,
    val head: Float = 0f,
    val legsLong: Float = 0f,
    val height: Float = 0f,
    val protect: Boolean = true,
    /** Chân thẳng (13 B13), 0..1: knees pulled toward the hip–ankle line. */
    val legsStraight: Float = 0f,
)
