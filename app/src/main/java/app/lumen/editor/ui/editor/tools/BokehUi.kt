package app.lumen.editor.ui.editor.tools

import app.lumen.editor.R
import app.lumen.editor.model.BokehState

/** Kernel id to label string-resource id; ids match [BokehState.shape]. */
internal val BOKEH_SHAPES: List<Pair<String, Int>> = listOf(
    "disc" to R.string.ta_bokeh_shape_disc,
    "hexagon" to R.string.ta_bokeh_shape_hexagon,
    "heart" to R.string.ta_bokeh_shape_heart,
    "star" to R.string.ta_bokeh_shape_star,
    "cateye" to R.string.ta_bokeh_shape_cateye,
    "swirl" to R.string.ta_bokeh_shape_swirl,
    "bubble" to R.string.ta_bokeh_shape_bubble,
)

/** Source uv of a tap at normalised OUTPUT (nx, ny), or null when it is outside the photo or maps outside the source. */
internal fun focusFromTap(nx: Float, ny: Float, toSource: (Float, Float) -> Pair<Float, Float>): Pair<Float, Float>? {
    // A tap on the letterbox or a NaN from a broken gesture must not move the focus.
    if (!(nx in 0f..1f) || !(ny in 0f..1f)) return null
    val (sx, sy) = toSource(nx, ny)
    if (!(sx in 0f..1f) || !(sy in 0f..1f)) return null
    return Pair(sx, sy)
}

/** True once the model has run (depthId or maskId set). */
internal fun bokehReady(b: BokehState): Boolean = b.depthId != null || b.maskId != null
