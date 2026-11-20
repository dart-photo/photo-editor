package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.BokehState

/** Kernel id to Vietnamese label; ids match [BokehState.shape]. */
internal val BOKEH_SHAPES: List<Pair<String, String>> = listOf(
    "disc" to "Tròn",
    "hexagon" to "Lục giác",
    "heart" to "Tim",
    "star" to "Sao",
    "cateye" to "Mắt mèo",
    "swirl" to "Xoáy",
    "bubble" to "Bong bóng",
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
