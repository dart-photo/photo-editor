package app.lumen.editor.collage

import app.lumen.editor.model.CollageState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Pure helpers for collage backgrounds; no android.* so they run in unit tests. */
object CollageBackground {
    val KINDS = listOf("color", "gradient", "blur")

    /** Eight start/end colour pairs, ARGB. */
    val GRADIENTS: List<Pair<Long, Long>> = listOf(
        0xFFFFE5D0 to 0xFFF6A5A5,
        0xFFD4F1F4 to 0xFF75A5E8,
        0xFFE8F5C8 to 0xFF6FBF8E,
        0xFFEBD7FA to 0xFF8E7CC3,
        0xFFFFF4B8 to 0xFFF4A259,
        0xFF2B2D42 to 0xFF8D99AE,
        0xFFFBD3E9 to 0xFFBB377D,
        0xFF141E30 to 0xFF35577D,
    ).map { (a, b) -> (a or 0xFF000000) to (b or 0xFF000000) }

    /** Start and end points (x0, y0, x1, y1 in 0..1) of a linear gradient across the canvas for [angle]. */
    fun gradientLine(angle: Float): FloatArray {
        val a = if (angle.isFinite()) Math.toRadians(angle.toDouble()) else Math.PI / 2
        val dx = cos(a)
        val dy = sin(a)
        // Scale so the larger component reaches the canvas edge; keeps both ends inside 0..1.
        val k = 0.5 / max(max(abs(dx), abs(dy)), 1e-9)
        return floatArrayOf(
            (0.5 - dx * k).toFloat(), (0.5 - dy * k).toFloat(),
            (0.5 + dx * k).toFloat(), (0.5 + dy * k).toFloat(),
        )
    }

    fun clamp(state: CollageState): CollageState {
        val band = state.subtitleBand
        return state.copy(
            backgroundKind = if (state.backgroundKind in KINDS) state.backgroundKind else "color",
            blurSlot = state.blurSlot.coerceIn(0, (state.images.size - 1).coerceAtLeast(0)),
            gradientAngle = if (state.gradientAngle.isFinite()) state.gradientAngle else 90f,
            subtitleBand = if (!band.isFinite() || band <= 0f) 0f else band.coerceIn(0.08f, 0.5f),
        )
    }
}
