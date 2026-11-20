package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.acos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import app.lumen.editor.R
import androidx.annotation.StringRes
import app.lumen.editor.ui.i18n.Strings

/** Built-in vector stickers: closed polygons in the unit box, drawn by the shape pipeline. All outlines are original designs. */
object StickerPack {
    class Sticker(val id: String, @StringRes val nameRes: Int, val outline: FloatArray) {
        val name: String get() = Strings.t(nameRes)
    }

    // Builds a flat x,y array and clamps into the unit box so a rounding slip never leaves the layer's frame.
    private fun poly(vararg pts: Float): FloatArray = FloatArray(pts.size) { pts[it].coerceIn(-0.5f, 0.5f) }

    private fun fromList(xs: List<Double>, ys: List<Double>): FloatArray {
        val out = FloatArray(xs.size * 2)
        for (i in xs.indices) {
            out[i * 2] = xs[i].toFloat().coerceIn(-0.5f, 0.5f)
            out[i * 2 + 1] = ys[i].toFloat().coerceIn(-0.5f, 0.5f)
        }
        return out
    }

    /** Star-shaped outline from a radius function of the angle, starting at the top. */
    private fun radial(n: Int, r: (Double) -> Double): FloatArray {
        val xs = ArrayList<Double>(n)
        val ys = ArrayList<Double>(n)
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            val rad = r(a)
            xs.add(rad * sin(a))
            ys.add(-rad * cos(a))
        }
        return fromList(xs, ys)
    }

    private val BUBBLE: FloatArray by lazy {
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val n = 32
        for (i in 0 until n) {
            // Skip a few bottom-left samples and put the tail tip there instead.
            if (i == 10 || i == 11) continue
            val a = 2 * PI * i / n
            xs.add(0.5 * cos(a))
            ys.add(-0.08 + 0.38 * sin(a))
            if (i == 9) { xs.add(-0.3); ys.add(0.5) }
        }
        fromList(xs, ys)
    }

    // Scalloped disc: a small ripple on the radius gives the rosette edge.
    private val BADGE: FloatArray by lazy { radial(72) { 0.45 + 0.05 * cos(12 * it) } }

    private val RIBBON = poly(-0.5f, -0.2f, 0.5f, -0.2f, 0.38f, 0f, 0.5f, 0.2f, -0.5f, 0.2f, -0.38f, 0f)

    // Five rounded petals: |cos| of 2.5x the angle has five humps per turn.
    private val FLOWER: FloatArray by lazy { radial(80) { 0.26 + 0.24 * abs(cos(2.5 * it)) } }

    private val CLOUD: FloatArray by lazy {
        // Three overlapping discs; the top edge is the lowest circle edge at each x, the base is flat.
        val discs = listOf(Triple(-0.27, 0.08, 0.22), Triple(-0.05, -0.08, 0.3), Triple(0.25, 0.08, 0.25))
        val base = 0.3
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val steps = 40
        for (i in 0..steps) {
            val x = -0.48 + 0.98 * i / steps
            var top = base
            for ((cx, cy, r) in discs) {
                val dx = x - cx
                if (abs(dx) < r) top = min(top, cy - sqrt(r * r - dx * dx))
            }
            xs.add(x); ys.add(top)
        }
        xs.add(0.5); ys.add(base)
        xs.add(-0.48); ys.add(base)
        fromList(xs, ys)
    }

    private val BOLT = poly(0.12f, -0.5f, -0.3f, 0.06f, -0.04f, 0.06f, -0.14f, 0.5f, 0.3f, -0.1f, 0.04f, -0.1f)

    private val CHECK = poly(-0.45f, 0.05f, -0.3f, -0.1f, -0.12f, 0.08f, 0.28f, -0.35f, 0.43f, -0.2f, -0.12f, 0.38f)

    private val CROSS: FloatArray by lazy {
        val l = 0.6; val w = 0.09
        val plus = listOf(w to -l, w to -w, l to -w, l to w, w to w, w to l, -w to l, -w to w, -l to w, -l to -w, -w to -w, -w to -l)
        val c = cos(PI / 4); val s = sin(PI / 4)
        fromList(plus.map { it.first * c - it.second * s }, plus.map { it.first * s + it.second * c })
    }

    private val CROWN = poly(-0.5f, 0.35f, -0.5f, -0.3f, -0.25f, 0f, 0f, -0.45f, 0.25f, 0f, 0.5f, -0.3f, 0.5f, 0.35f)

    private val MOON: FloatArray by lazy {
        // Big disc minus an offset disc; intersection points are solved analytically.
        val big = 0.5; val d = 0.2; val small = 0.42
        val x0 = (d * d + big * big - small * small) / (2 * d)
        val y0 = sqrt(big * big - x0 * x0)
        val t0 = atan2(y0, x0)
        val p0 = atan2(y0, x0 - d)
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        val n = 28
        for (i in 0..n) {
            val a = t0 + (2 * PI - 2 * t0) * i / n
            xs.add(big * cos(a)); ys.add(big * sin(a))
        }
        // Inner edge runs back through the small disc's far side.
        for (i in 0..n) {
            val a = (2 * PI - p0) - (2 * PI - 2 * p0) * i / n
            xs.add(d + small * cos(a)); ys.add(small * sin(a))
        }
        fromList(xs, ys)
    }

    // Sixteen triangular rays around a core.
    private val SUN: FloatArray by lazy {
        val n = 32
        radial(n) { a -> if (((a / (2 * PI) * n) + 0.5).toInt() % 2 == 0) 0.5 else 0.3 }
    }

    private val DROP: FloatArray by lazy {
        val cy = 0.2; val r = 0.3
        val alpha = acos(r / (cy + 0.5))
        val xs = arrayListOf(0.0)
        val ys = arrayListOf(-0.5)
        val n = 24
        for (i in 0..n) {
            val phi = alpha + (2 * PI - 2 * alpha) * i / n
            xs.add(r * sin(phi)); ys.add(cy - r * cos(phi))
        }
        fromList(xs, ys)
    }

    val all: List<Sticker> = listOf(
        Sticker("bubble", R.string.core_sticker_bubble, BUBBLE),
        Sticker("badge", R.string.core_sticker_badge, BADGE),
        Sticker("ribbon", R.string.core_sticker_ribbon, RIBBON),
        Sticker("flower", R.string.core_sticker_flower, FLOWER),
        Sticker("cloud", R.string.core_sticker_cloud, CLOUD),
        Sticker("bolt", R.string.core_sticker_bolt, BOLT),
        Sticker("check", R.string.core_sticker_check, CHECK),
        Sticker("cross", R.string.core_sticker_cross, CROSS),
        Sticker("crown", R.string.core_sticker_crown, CROWN),
        Sticker("moon", R.string.core_sticker_moon, MOON),
        Sticker("sun", R.string.core_sticker_sun, SUN),
        Sticker("drop", R.string.core_sticker_drop, DROP),
    )

    fun byId(id: String): Sticker? = all.firstOrNull { it.id == id }
}
