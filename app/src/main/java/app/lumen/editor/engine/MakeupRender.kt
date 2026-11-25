package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.MakeupStroke
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the makeup block of the develop shader reads: three premultiplied RGBA8 layers covering the box
 * [left]..[right] × [top]..[bottom] of SOURCE uv (the grid has the box's proportions in source pixels, so its pixels are square).
 * tint = colour that replaces the hue and saturation and keeps the light and shade (lips, brows, eyeshadow, lens, foundation, colour pen);
 * light = colour applied with soft light (blush, contour, highlight, crease shading, highlight / contour pen);
 * over = colour laid on top, normal alpha (liner, lashes, moles, catchlights, gloss, glitter).
 */
class MakeupRender(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val width: Int,
    val height: Int,
    val tint: ByteArray,
    val light: ByteArray,
    val over: ByteArray,
)

/**
 * The bake target: three premultiplied RGBA8 layers on a [width] × [height] grid over a source-uv box, plus drawing helpers.
 * Masks are FloatArray(width * height) of 0..1 coverage; draw shapes into a mask, [soften] it, then [paint] it into a layer.
 */
class MakeupCanvas(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val width: Int,
    val height: Int,
    /** Source width / height. */
    val srcAspect: Float,
) {
    val n = width * height
    val tint = ByteArray(n * 4)
    val light = ByteArray(n * 4)
    val over = ByteArray(n * 4)

    init {
        require(width > 0 && height > 0 && right > left && bottom > top) { "bad makeup canvas" }
    }

    /** Grid pixels per unit of image height: turns a face-frame length (frame.unit × k, isotropic) into pixels. */
    val pxPerHeight: Float get() = height / (bottom - top)

    /** Grid x / y (pixels, continuous) of a source uv point. */
    fun gx(u: Float) = (u - left) / (right - left) * width
    fun gy(v: Float) = (v - top) / (bottom - top) * height

    fun mask() = FloatArray(n)

    /** Even-odd fill of a polygon given in SOURCE uv. */
    fun fillPolygon(mask: FloatArray, us: FloatArray, vs: FloatArray, value: Float = 1f) {
        val k = min(us.size, vs.size)
        FaceMath.fillPolygon(
            mask, width, height,
            FloatArray(k) { (us[it] - left) / (right - left) },
            FloatArray(k) { (vs[it] - top) / (bottom - top) },
            value,
        )
    }

    /** Fill of a ring of landmarks. */
    fun fillLandmarks(mask: FloatArray, face: Face, idx: IntArray, value: Float = 1f) =
        fillPolygon(mask, FloatArray(idx.size) { face.x(idx[it]) }, FloatArray(idx.size) { face.y(idx[it]) }, value)

    /** Fill of a polygon given in face-frame coordinates. */
    fun fillFramePolygon(mask: FloatArray, frame: FaceFrame, fxs: FloatArray, fys: FloatArray, value: Float = 1f) {
        val k = min(fxs.size, fys.size)
        val us = FloatArray(k)
        val vs = FloatArray(k)
        for (i in 0 until k) {
            val (u, v) = frame.toUv(fxs[i], fys[i])
            us[i] = u
            vs[i] = v
        }
        fillPolygon(mask, us, vs, value)
    }

    /**
     * Ellipse centred at source uv ([cu], [cv]) with radii in grid pixels, turned by [angle] radians (image coordinates, y down).
     * [soft] 0..1 = fraction of the radius over which the value falls off to 0 (smoothstep); keeps the larger value.
     */
    fun fillEllipse(mask: FloatArray, cu: Float, cv: Float, rxPx: Float, ryPx: Float, angle: Float = 0f, value: Float = 1f, soft: Float = 0f) {
        if (rxPx <= 0f || ryPx <= 0f) return
        val cx = gx(cu)
        val cy = gy(cv)
        val r = max(rxPx, ryPx)
        val x0 = max(0, floor(cx - r).toInt())
        val x1 = min(width - 1, (cx + r).toInt())
        val y0 = max(0, floor(cy - r).toInt())
        val y1 = min(height - 1, (cy + r).toInt())
        val c = cos(angle)
        val s = sin(angle)
        val inner = (1f - soft.coerceIn(0f, 1f))
        for (y in y0..y1) for (x in x0..x1) {
            val dx = x + 0.5f - cx
            val dy = y + 0.5f - cy
            val ex = (dx * c + dy * s) / rxPx
            val ey = (-dx * s + dy * c) / ryPx
            val d = sqrt(ex * ex + ey * ey)
            if (d >= 1f) continue
            val v = value * if (d <= inner) 1f else smooth(1f - (d - inner) / (1f - inner))
            val i = y * width + x
            if (mask[i] < v) mask[i] = v
        }
    }

    /** Thick segment (capsule) between two source uv points, radius in grid pixels, hard edge; keeps the larger value. */
    fun fillSegment(mask: FloatArray, u0: Float, v0: Float, u1: Float, v1: Float, radiusPx: Float, value: Float = 1f) {
        if (radiusPx <= 0f) return
        val ax = gx(u0); val ay = gy(v0); val bx = gx(u1); val by = gy(v1)
        val x0 = max(0, floor(min(ax, bx) - radiusPx).toInt())
        val x1 = min(width - 1, (max(ax, bx) + radiusPx).toInt())
        val y0 = max(0, floor(min(ay, by) - radiusPx).toInt())
        val y1 = min(height - 1, (max(ay, by) + radiusPx).toInt())
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val r2 = radiusPx * radiusPx
        for (y in y0..y1) for (x in x0..x1) {
            val px = x + 0.5f - ax
            val py = y + 0.5f - ay
            val t = if (len2 > 0f) ((px * dx + py * dy) / len2).coerceIn(0f, 1f) else 0f
            val ex = px - t * dx
            val ey = py - t * dy
            if (ex * ex + ey * ey <= r2) {
                val i = y * width + x
                if (mask[i] < value) mask[i] = value
            }
        }
    }

    /** Two box-blur passes (≈ gaussian) of [radiusPx]; returns a new mask. */
    fun soften(mask: FloatArray, radiusPx: Float): FloatArray {
        val r = radiusPx.roundToInt()
        if (r < 1) return mask.copyOf()
        // Only the part that holds anything, plus the reach of both passes: most items cover a small part of the grid.
        var x0 = width; var y0 = height; var x1 = -1; var y1 = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) if (mask[row + x] > 0f) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
                if (y < y0) y0 = y
                y1 = y
            }
        }
        val out = FloatArray(n)
        if (x1 < 0) return out
        x0 = max(0, x0 - 2 * r); y0 = max(0, y0 - 2 * r)
        x1 = min(width - 1, x1 + 2 * r); y1 = min(height - 1, y1 + 2 * r)
        val rw = x1 - x0 + 1
        val rh = y1 - y0 + 1
        val sub = FloatArray(rw * rh)
        for (y in 0 until rh) System.arraycopy(mask, (y0 + y) * width + x0, sub, y * rw, rw)
        val blurred = SegmenterMath.boxMean(SegmenterMath.boxMean(sub, rw, rh, r), rw, rh, r)
        for (y in 0 until rh) System.arraycopy(blurred, y * rw, out, (y0 + y) * width + x0, rw)
        return out
    }

    /** mask *= (1 − hole), in place. */
    fun cut(mask: FloatArray, hole: FloatArray) {
        for (i in 0 until n) if (hole[i] > 0f) mask[i] *= (1f - hole[i].coerceAtMost(1f))
    }

    /** Lays colour [argb] over [layer] with coverage mask × [amount] × the colour's alpha (premultiplied source-over). */
    fun paint(layer: ByteArray, mask: FloatArray, argb: Long, amount: Float) {
        val k = (if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)) * (((argb shr 24) and 255).toFloat() / 255f)
        if (k <= 0f) return
        val r = ((argb shr 16) and 255).toFloat()
        val g = ((argb shr 8) and 255).toFloat()
        val b = (argb and 255).toFloat()
        for (i in 0 until n) {
            val m = mask[i]
            if (m <= 0f) continue
            val a = (m.coerceAtMost(1f) * k)
            blend(layer, i * 4, r * a, g * a, b * a, a)
        }
    }

    /** Removes [layer] content under mask × [amount] (alpha and colour scale down together). */
    fun erase(layer: ByteArray, mask: FloatArray, amount: Float) {
        val k = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
        for (i in 0 until n) {
            val m = mask[i]
            if (m <= 0f) continue
            val keep = 1f - m.coerceAtMost(1f) * k
            for (c in 0..3) {
                val o = i * 4 + c
                layer[o] = ((layer[o].toInt() and 255) * keep).roundToInt().coerceIn(0, 255).toByte()
            }
        }
    }

    /**
     * Glitter: bright dots on a grid of [grainPx]-pixel cells, about one cell in five lit, each with its own brightness,
     * weighted by mask × [amount]; painted into [over]. Deterministic for a given [seed].
     */
    fun sparkle(mask: FloatArray, grainPx: Float, amount: Float, seed: Int, argb: Long = 0xFFFFFFFFL) {
        val g = max(1.5f, grainPx)
        val k = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
        if (k <= 0f) return
        val r = ((argb shr 16) and 255).toFloat()
        val gg = ((argb shr 8) and 255).toFloat()
        val b = (argb and 255).toFloat()
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val m = mask[i]
            if (m <= 0f) continue
            val cx = floor(x / g).toInt()
            val cy = floor(y / g).toInt()
            val h = hash(cx, cy, seed)
            if (h >= 0.2f) continue
            // Dot centre jittered inside its cell.
            val jx = (cx + 0.2f + 0.6f * hash(cx, cy, seed + 1)) * g
            val jy = (cy + 0.2f + 0.6f * hash(cx, cy, seed + 2)) * g
            val dx = x + 0.5f - jx
            val dy = y + 0.5f - jy
            val d = sqrt(dx * dx + dy * dy) / (0.35f * g)
            if (d >= 1f) continue
            val a = m.coerceAtMost(1f) * k * (0.45f + 0.55f * hash(cx, cy, seed + 3)) * smooth(1f - d)
            blend(over, i * 4, r * a, gg * a, b * a, a)
        }
    }

    /**
     * Kim tuyến: chunky flakes on a grid of [grainPx]-pixel cells, about half the cells lit, each a disc in its own
     * colour from [palette] (gold, rose, silver, lilac, aqua) and brightness, and one in ten with a four-point star glint.
     * Weighted by mask × [amount], painted into [over]; deterministic for a given [seed].
     */
    fun glitter(mask: FloatArray, grainPx: Float, amount: Float, seed: Int, palette: List<Long> = GLITTER_COLORS) {
        val g = max(2f, grainPx)
        val k = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
        if (k <= 0f || palette.isEmpty()) return
        val reach = 2
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val m = mask[i]
            if (m <= 0f) continue
            val cx0 = floor(x / g).toInt()
            val cy0 = floor(y / g).toInt()
            var best = 0f
            var col = 0L
            // A glint can reach a pixel from a neighbouring cell, so look a couple of cells around.
            for (cy in cy0 - reach..cy0 + reach) for (cx in cx0 - reach..cx0 + reach) {
                if (hash(cx, cy, seed) >= 0.45f) continue
                val jx = (cx + 0.25f + 0.5f * hash(cx, cy, seed + 1)) * g
                val jy = (cy + 0.25f + 0.5f * hash(cx, cy, seed + 2)) * g
                val dx = x + 0.5f - jx
                val dy = y + 0.5f - jy
                val bright = 0.55f + 0.45f * hash(cx, cy, seed + 3)
                val disc = smooth(1f - sqrt(dx * dx + dy * dy) / (0.42f * g))
                var v = disc
                if (hash(cx, cy, seed + 4) < 0.1f) {
                    // Star glint: thin cross, fading along its arms.
                    val arm = 1.7f * g
                    val w = max(0.6f, 0.07f * g)
                    val h = if (kotlin.math.abs(dy) < w) smooth(1f - kotlin.math.abs(dx) / arm) else 0f
                    val vv = if (kotlin.math.abs(dx) < w) smooth(1f - kotlin.math.abs(dy) / arm) else 0f
                    v = max(v, 0.9f * max(h, vv))
                }
                v *= bright
                if (v > best) {
                    best = v
                    col = palette[(hash(cx, cy, seed + 5) * palette.size).toInt().coerceIn(0, palette.size - 1)]
                }
            }
            if (best <= 0f) continue
            // Soft masks (lids, under-eye, highlight) peak well below 1: flakes are at full strength once a little inside.
            val cover = smooth((m - 0.04f) / 0.3f)
            val a = cover * k * best.coerceAtMost(1f)
            // Each flake's colour runs to white at its hot centre, so it reads on fair skin too.
            val hot = smooth((best - 0.55f) / 0.45f) * 0.6f
            fun ch(shift: Int) = (((col shr shift) and 255).toFloat() * (1f - hot) + 255f * hot) * a
            blend(over, i * 4, ch(16), ch(8), ch(0), a)
        }
    }

    /**
     * Nhũ ngọc trai: a pearly sheen of [argb] in [light] whose strength drifts softly across the area (value noise on
     * ~14-pixel cells), plus a fine pale shimmer in [over]; weighted by mask × [amount].
     */
    fun pearl(mask: FloatArray, argb: Long, amount: Float, seed: Int) {
        val k = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
        if (k <= 0f) return
        val cell = 14f
        val r = ((argb shr 16) and 255).toFloat()
        val gg = ((argb shr 8) and 255).toFloat()
        val b = (argb and 255).toFloat()
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            val m = mask[i]
            if (m <= 0f) continue
            val fx = x / cell
            val fy = y / cell
            val x0 = floor(fx).toInt()
            val y0 = floor(fy).toInt()
            val tx = smooth(fx - x0)
            val ty = smooth(fy - y0)
            val n0 = hash(x0, y0, seed) + (hash(x0 + 1, y0, seed) - hash(x0, y0, seed)) * tx
            val n1 = hash(x0, y0 + 1, seed) + (hash(x0 + 1, y0 + 1, seed) - hash(x0, y0 + 1, seed)) * tx
            val sheen = n0 + (n1 - n0) * ty
            val a = m.coerceAtMost(1f) * k * (0.2f + 0.8f * sheen * sheen)
            blend(light, i * 4, r * a, gg * a, b * a, a)
        }
        sparkle(mask, 2.5f, 0.35f * k, seed + 11, 0xFFFFF0F6L)
    }

    /** Source-over of every layer of [src] (same grid) onto this canvas. */
    fun overlay(src: MakeupCanvas) {
        require(src.width == width && src.height == height) { "grid mismatch" }
        for ((dst, s) in listOf(tint to src.tint, light to src.light, over to src.over)) {
            for (i in 0 until n) {
                val a = (s[i * 4 + 3].toInt() and 255) / 255f
                if (a <= 0f) continue
                blend(dst, i * 4, (s[i * 4].toInt() and 255).toFloat(), (s[i * 4 + 1].toInt() and 255).toFloat(), (s[i * 4 + 2].toInt() and 255).toFloat(), a)
            }
        }
    }

    fun toRender() = MakeupRender(left, top, right, bottom, width, height, tint, light, over)

    // Premultiplied source-over; (r, g, b) already multiplied by a, in 0..255.
    private fun blend(layer: ByteArray, o: Int, r: Float, g: Float, b: Float, a: Float) {
        val keep = 1f - a
        layer[o] = (r + (layer[o].toInt() and 255) * keep).roundToInt().coerceIn(0, 255).toByte()
        layer[o + 1] = (g + (layer[o + 1].toInt() and 255) * keep).roundToInt().coerceIn(0, 255).toByte()
        layer[o + 2] = (b + (layer[o + 2].toInt() and 255) * keep).roundToInt().coerceIn(0, 255).toByte()
        layer[o + 3] = (a * 255f + (layer[o + 3].toInt() and 255) * keep).roundToInt().coerceIn(0, 255).toByte()
    }

    companion object {
        /** Kim tuyến colours: gold, rose pink, silver, lilac, aqua. */
        val GLITTER_COLORS = listOf(0xFFFFD27AL, 0xFFFF8FB8L, 0xFFE8EEF5L, 0xFFC8A8FFL, 0xFF9FE3FFL)
        /** Nhũ hồng: a pink pearl. */
        const val PINK_PEARL = 0xFFFFC8DCL

        fun smooth(t: Float): Float {
            val x = t.coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        /** 0..1, deterministic. */
        fun hash(x: Int, y: Int, seed: Int): Float {
            var h = x * 374761393 + y * 668265263 + seed * 1274126177
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0xFFFFFF) / 16777216f
        }
    }
}

/** Builds [MakeupRender] from detected faces, per-face makeup and pen strokes. Pure Kotlin, runs in unit tests. */
object MakeupBake {
    /** Longest side of the makeup grid. */
    const val MAX_SIDE = 1280
    private const val MAX_UPSCALE = 4f
    private const val FACE_PX = 420f

    /** Each face box grows by this fraction of its size on every side (lashes, brow tails, forehead highlight). */
    private const val FACE_MARGIN = 0.25f

    /**
     * Null when there is nothing to draw. [srcW] × [srcH] = source size in pixels (only proportions and the grid size depend on it).
     * [detail] < 1 bakes a coarser grid (while a slider is dragged).
     */
    fun bake(faces: List<Face>, edits: List<FaceEdit>, strokes: List<MakeupStroke>, srcW: Int, srcH: Int, detail: Float = 1f): MakeupRender? {
        if (srcW <= 0 || srcH <= 0) return null
        val active = faces.withIndex().mapNotNull { (i, f) ->
            if (f.tooSmall) return@mapNotNull null
            // Male mode draws only foundation, contour and brows (13 B8).
            val m = edits.firstOrNull { it.index == i }?.let { BeautyLook.visibleMakeup(it) } ?: return@mapNotNull null
            if (m.isEmpty()) null else f to m
        }
        val pen = strokes.filter { it.points.size >= 2 }
        if (active.isEmpty() && pen.none { it.pen != "eraser" }) return null

        val box = box(active.map { it.first }, pen, srcW, srcH) ?: return null
        val bw = (box[2] - box[0]) * srcW
        val bh = (box[3] - box[1]) * srcH
        // Up to 4× the source: liner and lash strands are thinner than a source pixel on small photos. The widest face
        // gets at most FACE_PX grid pixels: finer grids only cost bake time (every item makes several passes over the grid).
        val widest = active.maxOfOrNull { (f, _) -> (f.right - f.left) * srcW } ?: 0f
        var scale = min(MAX_UPSCALE, MAX_SIDE / max(bw, bh))
        if (widest > 0f) scale = min(scale, FACE_PX / widest)
        scale *= detail.coerceIn(0.1f, 1f)
        val w = max(1, (bw * scale).roundToInt())
        val h = max(1, (bh * scale).roundToInt())
        val aspect = srcW.toFloat() / srcH
        val canvas = MakeupCanvas(box[0], box[1], box[2], box[3], w, h, aspect)
        for ((face, m) in active) {
            val frame = FaceFrame(face, aspect)
            MakeupFace.paint(canvas, face, frame, m)
            MakeupEyes.paint(canvas, face, frame, m)
            MakeupMarks.paintMoles(canvas, face, frame, m)
        }
        if (pen.isNotEmpty()) MakeupMarks.paintStrokes(canvas, pen, srcW, srcH)
        return canvas.toRender()
    }

    /** (left, top, right, bottom) in source uv covering the faces (with margin) and the pen strokes, clamped to the image; null if empty. */
    fun box(faces: List<Face>, strokes: List<MakeupStroke>, srcW: Int, srcH: Int): FloatArray? {
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (f in faces) {
            val mx = (f.right - f.left) * FACE_MARGIN
            val my = (f.bottom - f.top) * FACE_MARGIN
            l = min(l, f.left - mx); r = max(r, f.right + mx)
            t = min(t, f.top - my); b = max(b, f.bottom + my)
        }
        val short = min(srcW, srcH).toFloat()
        for (s in strokes) {
            if (s.pen == "eraser") continue
            val rx = s.width.coerceIn(0.005f, 0.15f) * short / srcW
            val ry = s.width.coerceIn(0.005f, 0.15f) * short / srcH
            for (k in 0 until s.points.size / 2) {
                val u = s.points[k * 2]
                val v = s.points[k * 2 + 1]
                if (!u.isFinite() || !v.isFinite()) continue
                l = min(l, u - rx); r = max(r, u + rx)
                t = min(t, v - ry); b = max(b, v + ry)
            }
        }
        l = l.coerceIn(0f, 1f); r = r.coerceIn(0f, 1f); t = t.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
        return if (r > l && b > t) floatArrayOf(l, t, r, b) else null
    }
}
