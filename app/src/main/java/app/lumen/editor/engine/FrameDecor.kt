package app.lumen.editor.engine

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Decorative frames (13 D7): twelve original designs drawn with Path around the photo. Pure: returns marks in canvas pixels
 * for a FrameMath layout, so placement is unit-tested and FrameRenderer only draws them.
 */
object FrameDecor {
    val STYLES = listOf("polaroid", "film", "stamp", "floral", "scallop", "double", "stitch", "tape", "corners", "hearts", "dots", "torn")

    /** POLY: closed filled polygon; CIRCLE: x, y, r filled; LINE: open polyline stroked with [Mark.stroke]. */
    enum class Kind { POLY, CIRCLE, LINE }

    /**
     * One drawn element. [under] marks go between the background and the photo, the others on top. [backdrop] marks are fills
     * that lie behind the photo on purpose (a table, a paper sheet).
     */
    class Mark(val kind: Kind, val pts: FloatArray, val color: Long, val stroke: Float = 0f, val under: Boolean = false, val backdrop: Boolean = false)

    /** Settings a style starts from when picked: margin and frame colour. */
    class Defaults(val padding: Float, val color: Long)

    fun defaults(style: String): Defaults? = when (style) {
        "polaroid" -> Defaults(0.05f, 0xFFFFFFFF)
        "film" -> Defaults(0.09f, 0xFF161616)
        "stamp" -> Defaults(0.06f, 0xFFFFFFFF)
        "floral" -> Defaults(0.09f, 0xFFFFF8F0)
        "scallop" -> Defaults(0.06f, 0xFFF8BBD0)
        "double" -> Defaults(0.07f, 0xFFF5EFE6)
        "stitch" -> Defaults(0.06f, 0xFFE8D5C4)
        "tape" -> Defaults(0.08f, 0xFFFFFFFF)
        "corners" -> Defaults(0.07f, 0xFF2B2B2B)
        "hearts" -> Defaults(0.07f, 0xFFFFE0E6)
        "dots" -> Defaults(0.06f, 0xFFFFFFFF)
        "torn" -> Defaults(0.07f, 0xFFFFFFFF)
        else -> null
    }

    /** A line colour that stands out on [color]: dark brown on light frames, cream on dark ones. */
    fun accent(color: Long): Long {
        val r = (color shr 16) and 255
        val g = (color shr 8) and 255
        val b = color and 255
        return if (0.299 * r + 0.587 * g + 0.114 * b > 140) 0xFF6D4C41 else 0xFFF5EFE6
    }

    private fun rect(l: Float, t: Float, r: Float, b: Float) = floatArrayOf(l, t, r, t, r, b, l, b)

    /** Evenly spaced points on the rectangle inset by [inset] from the canvas edge, about [pitch] apart, corners included. */
    private fun ring(w: Float, h: Float, inset: Float, pitch: Float): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        val sw = w - 2 * inset
        val sh = h - 2 * inset
        if (sw <= 0f || sh <= 0f || pitch <= 0f) return out
        val nx = max(1, (sw / pitch).toInt())
        val ny = max(1, (sh / pitch).toInt())
        for (i in 0 until nx) out.add(inset + sw * i / nx to inset)
        for (i in 0 until ny) out.add(w - inset to inset + sh * i / ny)
        for (i in 0 until nx) out.add(w - inset - sw * i / nx to h - inset)
        for (i in 0 until ny) out.add(inset to h - inset - sh * i / ny)
        return out
    }

    private fun scaled(outline: FloatArray, cx: Float, cy: Float, size: Float) =
        FloatArray(outline.size) { i -> if (i % 2 == 0) cx + outline[i] * size else cy + outline[i] * size }

    /** Marks for [style] on [lay], in the frame colour [color]; empty for "none" or an unknown style. */
    fun marks(style: String, lay: FrameMath.Layout, color: Long): List<Mark> {
        val w = lay.canvasW.toFloat()
        val h = lay.canvasH.toFloat()
        val l = lay.left.toFloat()
        val t = lay.top.toFloat()
        val r = (lay.left + lay.imageW).toFloat()
        val b = (lay.top + lay.imageH).toFloat()
        // Thinnest margin: every border motif is sized to it so it never reaches the photo.
        val m = min(min(l, t), min(w - r, h - b))
        val out = ArrayList<Mark>()
        val acc = accent(color)
        when (style) {
            "polaroid" -> {
                val sw = max(1f, 0.002f * min(w, h))
                if (m >= sw + 1f) {
                    val o = sw / 2f + 1f
                    out.add(Mark(Kind.LINE, floatArrayOf(l - o, t - o, r + o, t - o, r + o, b + o, l - o, b + o, l - o, t - o), 0x33000000, sw))
                }
            }
            "film" -> {
                out.add(Mark(Kind.POLY, rect(0f, 0f, w, h), color, under = true, backdrop = true))
                val band = min(t, h - b)
                val hh = 0.42f * band
                if (hh >= 2f) {
                    val hw = 0.7f * hh
                    val pitch = 2.2f * hw
                    val n = floor((w - pitch) / pitch).toInt().coerceAtLeast(1)
                    val x0 = (w - (n - 1) * pitch) / 2f
                    for (row in listOf(t / 2f, b + (h - b) / 2f)) for (i in 0 until n) {
                        val cx = x0 + i * pitch
                        out.add(Mark(Kind.POLY, rect(cx - hw / 2f, row - hh / 2f, cx + hw / 2f, row + hh / 2f), 0xFFF2F2F2, under = true))
                    }
                }
            }
            "stamp", "scallop" -> {
                // Stamp: grey table, white paper, grey bites along its edge. Scallop: paper bumps out over a white canvas.
                val stamp = style == "stamp"
                val rad = 0.3f * m
                out.add(Mark(Kind.POLY, rect(0f, 0f, w, h), if (stamp) 0xFFD9D9D9 else 0xFFFFFFFF, under = true, backdrop = true))
                out.add(Mark(Kind.POLY, rect(rad, rad, w - rad, h - rad), color, under = true, backdrop = true))
                if (rad >= 1.5f) {
                    for ((x, y) in ring(w, h, rad, 2.8f * rad)) {
                        out.add(Mark(Kind.CIRCLE, floatArrayOf(x, y, rad), if (stamp) 0xFFD9D9D9 else color, under = true))
                    }
                }
            }
            "floral" -> {
                val rad = 0.45f * m
                if (rad >= 2f) {
                    val flower = ShapeMath.outline("sticker:flower")
                    ring(w, h, m / 2f, 2.6f * rad).forEachIndexed { i, (x, y) ->
                        out.add(Mark(Kind.POLY, scaled(flower, x, y, 2f * rad), if (i % 2 == 0) 0xFFF48FB1 else 0xFFCE93D8))
                        out.add(Mark(Kind.CIRCLE, floatArrayOf(x, y, 0.3f * rad), 0xFFFFD54F))
                    }
                }
            }
            "double" -> {
                if (m >= 4f) {
                    for ((inset, k) in listOf(0.25f to 0.06f, 0.6f to 0.025f)) {
                        val d = inset * m
                        val sw = max(1f, k * m)
                        out.add(Mark(Kind.LINE, floatArrayOf(d, d, w - d, d, w - d, h - d, d, h - d, d, d), acc, sw))
                    }
                }
            }
            "stitch" -> {
                if (m >= 4f) {
                    val d = m / 2f
                    val dash = max(2f, 0.3f * m)
                    val sw = max(1f, 0.06f * m)
                    // Dashes per side so every corner starts with a stitch.
                    for ((x0, y0, x1, y1) in listOf(listOf(d, d, w - d, d), listOf(w - d, d, w - d, h - d), listOf(w - d, h - d, d, h - d), listOf(d, h - d, d, d))) {
                        val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
                        val n = max(1, (len / (2f * dash)).toInt())
                        for (i in 0 until n) {
                            val a = i.toFloat() / n
                            val e = (i + 0.5f) / n
                            out.add(Mark(Kind.LINE, floatArrayOf(x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, x0 + (x1 - x0) * e, y0 + (y1 - y0) * e), acc, sw))
                        }
                    }
                }
            }
            "tape" -> {
                val short = min(r - l, b - t)
                val len = 0.22f * short
                val th = 0.07f * short
                val k = 0.7071f
                listOf(Triple(l, t, 1f to 1f), Triple(r, t, -1f to 1f), Triple(r, b, -1f to -1f), Triple(l, b, 1f to -1f)).forEachIndexed { i, (x, y, dir) ->
                    // Outer end of the strip on the photo corner, pulled in by half its thickness so it stays on the canvas.
                    val ux = dir.first * k
                    val uy = dir.second * k
                    val cx = x + ux * (len / 2f + th / 2f)
                    val cy = y + uy * (len / 2f + th / 2f)
                    val nx = -uy
                    val ny = ux
                    val hl = len / 2f
                    val ht = th / 2f
                    out.add(Mark(Kind.POLY, floatArrayOf(
                        cx - ux * hl - nx * ht, cy - uy * hl - ny * ht, cx + ux * hl - nx * ht, cy + uy * hl - ny * ht,
                        cx + ux * hl + nx * ht, cy + uy * hl + ny * ht, cx - ux * hl + nx * ht, cy - uy * hl + ny * ht,
                    ), if (i % 2 == 0) 0xB3F48FB1 else 0xB381D4FA))
                }
            }
            "corners" -> {
                if (m >= 4f) {
                    val gold = 0xFFC9A227
                    val off = 0.4f * m
                    val sw = max(1.5f, 0.12f * m)
                    val arm = 0.12f * min(r - l, b - t) + off
                    for ((x, y, sx, sy) in listOf(listOf(l, t, -1f, -1f), listOf(r, t, 1f, -1f), listOf(r, b, 1f, 1f), listOf(l, b, -1f, 1f))) {
                        val cx = x + sx * off
                        val cy = y + sy * off
                        out.add(Mark(Kind.LINE, floatArrayOf(cx, cy - sy * arm, cx, cy, cx - sx * arm, cy), gold, sw))
                        // Small diamond out in the canvas corner.
                        val dx = x + sx * (off + 0.35f * m)
                        val dy = y + sy * (off + 0.35f * m)
                        val ds = 0.18f * m
                        out.add(Mark(Kind.POLY, floatArrayOf(dx, dy - ds, dx + ds, dy, dx, dy + ds, dx - ds, dy), gold))
                    }
                }
            }
            "hearts" -> {
                val size = 0.6f * m
                if (size >= 3f) {
                    val heart = ShapeMath.outline("heart")
                    for ((x, y) in ring(w, h, m / 2f, 1.5f * size)) out.add(Mark(Kind.POLY, scaled(heart, x, y, size), 0xFFE57373))
                }
            }
            "dots" -> {
                val rad = 0.22f * m
                if (rad >= 1.5f) {
                    ring(w, h, m / 2f, 3f * rad).forEachIndexed { i, (x, y) ->
                        out.add(Mark(Kind.CIRCLE, floatArrayOf(x, y, rad), if (i % 2 == 0) 0xFFFFB74D else 0xFF4FC3F7))
                    }
                }
            }
            "torn" -> {
                out.add(Mark(Kind.POLY, rect(0f, 0f, w, h), 0xFF3A3A3A, under = true, backdrop = true))
                // Jagged paper edge: insets 0.15..0.75 of the margin from a fixed-seed generator, so it redraws the same.
                val rng = PatternBrush.Rng(27)
                val step = max(2f, 0.25f * m)
                val pts = ArrayList<Float>()
                fun edge(x0: Float, y0: Float, x1: Float, y1: Float, nx: Float, ny: Float) {
                    val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
                    val n = min(500, max(2, (len / step).toInt()))
                    for (i in 0 until n) {
                        val a = i.toFloat() / n
                        val d = (0.15f + 0.6f * rng.next()) * m
                        pts.add(x0 + (x1 - x0) * a + nx * d); pts.add(y0 + (y1 - y0) * a + ny * d)
                    }
                }
                edge(0f, 0f, w, 0f, 0f, 1f)
                edge(w, 0f, w, h, -1f, 0f)
                edge(w, h, 0f, h, 0f, -1f)
                edge(0f, h, 0f, 0f, 1f, 0f)
                out.add(Mark(Kind.POLY, pts.toFloatArray(), color, under = true, backdrop = true))
            }
        }
        return out
    }
}
