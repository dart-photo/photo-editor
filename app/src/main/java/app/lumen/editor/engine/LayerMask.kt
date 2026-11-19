package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Mask shapes a layer can be clipped to; pure Kotlin so it is unit-testable. */
object LayerMask {
    val NAMES = listOf("none", "circle", "rect", "heart", "star")

    private const val CIRCLE_POINTS = 48

    /** Old drafts may carry a name this build does not know; fall back so they still render. */
    fun nameOrNone(name: String): String = if (name in NAMES) name else "none"

    private val CIRCLE: FloatArray by lazy {
        val out = FloatArray(CIRCLE_POINTS * 2)
        for (i in 0 until CIRCLE_POINTS) {
            val a = 2 * PI * i / CIRCLE_POINTS
            out[i * 2] = (0.5 * cos(a)).toFloat()
            out[i * 2 + 1] = (0.5 * sin(a)).toFloat()
        }
        out
    }

    /** Closed outline (unit box -0.5..0.5) for a mask; null for "none" and unknown names. */
    fun outline(name: String): FloatArray? = when (name) {
        "circle" -> CIRCLE.copyOf()
        "rect" -> ShapeMath.outline("rect")
        "heart" -> ShapeMath.outline("heart")
        "star" -> ShapeMath.outline("star")
        else -> null
    }
}
