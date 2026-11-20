package app.lumen.editor.engine

import app.lumen.editor.model.BokehState

/** Pure rules for the bokeh look; every formula here is mirrored 1:1 in the bokeh block of the develop shader. */
object BokehLook {
    val SHAPES: List<String> = listOf("disc", "hexagon", "heart", "star", "cateye", "swirl", "bubble")
    private val MODES = listOf("dslr", "classic")

    /** Largest blur radius at amount 1, as a fraction of the OUTPUT short side. */
    const val MAX_RADIUS = 0.05f

    // A draft from disk may hold anything; NaN would poison every uniform it reaches.
    private fun unit(v: Float, default: Float): Float = if (v.isNaN()) default else v.coerceIn(0f, 1f)

    private fun validUv(v: Float?): Boolean = v != null && !v.isNaN() && v in 0f..1f

    /** Repairs a draft: unknown mode -> dslr, unknown shape -> disc, amount/range/feather/highlight 0..1, NaN -> default, focus NaN/outside 0..1 -> null. */
    fun clamp(b: BokehState): BokehState {
        val d = BokehState()
        // A half-valid focus point would aim at a stray edge, so both coordinates must be good.
        val focusOk = validUv(b.focusX) && validUv(b.focusY)
        return b.copy(
            mode = if (b.mode in MODES) b.mode else "dslr",
            focusX = if (focusOk) b.focusX else null,
            focusY = if (focusOk) b.focusY else null,
            amount = unit(b.amount, d.amount),
            range = unit(b.range, d.range),
            feather = unit(b.feather, d.feather),
            shape = if (b.shape in SHAPES) b.shape else "disc",
            highlight = unit(b.highlight, d.highlight),
        )
    }

    /** True when bokeh changes nothing: no field, or amount 0. */
    fun isIdentity(b: BokehState, hasField: Boolean): Boolean = !hasField || clamp(b).amount <= 0f

    fun shapeCode(shape: String): Int = SHAPES.indexOf(shape).coerceAtLeast(0)

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Blur 0..1 of a field texel: smoothstep(range/2, range/2 + 0.2, |depth - focus|), times (1 - keep), then max with force. Inputs 0..1. */
    fun coc(depth: Float, focus: Float, range: Float, keep: Float, force: Float): Float {
        val base = smoothstep(range * 0.5f, range * 0.5f + 0.2f, Math.abs(depth - focus)) * (1f - keep)
        return maxOf(base, force)
    }

    /** Scatter-as-gather weight of a sample at distance [dist] whose own blur radius is [radius] (same units): ~1 if radius >= dist, fading to 0 over 15 % of dist. */
    fun gatherWeight(radius: Float, dist: Float): Float {
        // The centre sample has no distance and always counts in full.
        if (dist <= 1e-6f) return 1f
        return ((radius - dist * 0.85f) / (dist * 0.15f)).coerceIn(0f, 1f)
    }

    // 5-point star: outer radius 1, inner radius 0.45; the edge runs from the outer tip (angle 0) to the inner vertex (36 deg).
    private const val STAR_C = 0.2645f
    private const val STAR_NX = 0.2645f
    private const val STAR_NY = 0.636f

    /** Is the unit-disc point (x, y) inside the kernel of [code]? disc/swirl/bubble/cateye: x²+y² <= 1; hexagon, heart, star: their outlines scaled to fit the unit disc. */
    fun inside(code: Int, x: Float, y: Float): Boolean {
        val r2 = x * x + y * y
        return when (code) {
            1 -> {
                // Hexagon with vertices on the x axis, circumradius 1.
                val ax = Math.abs(x)
                val ay = Math.abs(y)
                ay <= 0.866f && 0.866f * ax + 0.5f * ay <= 0.866f
            }
            2 -> {
                // Classic implicit heart, y flipped so the tip points down, scaled into the unit disc.
                val hx = 1.4f * x
                val hy = -1.4f * y + 0.125f
                val a = hx * hx + hy * hy - 1f
                a * a * a - hx * hx * hy * hy * hy <= 0f
            }
            3 -> {
                if (r2 <= 1e-12f) return true
                // Tip points up (y down): measure the angle from -y and fold it into one half of a tip.
                val two = (2.0 * Math.PI / 5.0).toFloat()
                var a = Math.atan2(y.toDouble(), x.toDouble()).toFloat() + (Math.PI / 2.0).toFloat()
                a -= two * Math.floor((a / two).toDouble()).toFloat()
                val f = if (a > two * 0.5f) two - a else a
                val limit = STAR_C / (STAR_NX * Math.cos(f.toDouble()).toFloat() + STAR_NY * Math.sin(f.toDouble()).toFloat())
                Math.sqrt(r2.toDouble()).toFloat() <= limit
            }
            else -> r2 <= 1f
        }
    }

    /** True when depths [lo]..[hi] around a texel lie on both sides of the sharp band: the texel is an interpolated step, not in focus. */
    fun crossesFocus(lo: Float, hi: Float, focus: Float, range: Float): Boolean = lo < focus - range / 2 && hi > focus + range / 2
}
