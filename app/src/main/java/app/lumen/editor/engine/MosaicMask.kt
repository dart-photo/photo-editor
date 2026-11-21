package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import app.lumen.editor.model.MosaicState
import app.lumen.editor.model.Stroke
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Pure-Kotlin coverage mask for the mosaic / blur brush, in SOURCE uv space. */
object MosaicMask {
    const val SIZE = 512
    /** Brush name of a cover rectangle: 4 corners in source uv. */
    const val RECT = "rect"
    private const val MIN_RECT = 0.01f
    private const val FACE_PAD = 0.2f

    private const val MIN_SIZE = 0.005f
    private const val MAX_SIZE = 0.1f
    private const val MIN_WIDTH = 0.002f
    private const val MAX_WIDTH = 0.3f

    fun clamp(m: MosaicState): MosaicState = m.copy(
        size = if (m.size.isNaN()) 0.03f else min(MAX_SIZE, max(MIN_SIZE, m.size)),
        // An unknown style from an old draft falls back instead of reaching the shader.
        style = if (m.style == "blur") "blur" else "pixel",
    )

    fun rasterize(strokes: List<Stroke>, srcAspect: Float): ByteArray {
        val mask = ByteArray(SIZE * SIZE)
        // Aspect <= 0 or NaN would skew the dots; treat it as square.
        val aspect = if (srcAspect.isNaN() || srcAspect <= 0f) 1f else srcAspect
        for (s in strokes) {
            // A cover rectangle (13 C7) is a quad in source uv: filled, not stamped along.
            if (s.brush == RECT) {
                if (s.points.size >= 8) fillPolygon(mask, s.points)
                continue
            }
            val value: Byte = if (s.brush == "eraser") 0 else 255.toByte()
            val w = if (s.width.isNaN()) 0.05f else min(MAX_WIDTH, max(MIN_WIDTH, s.width))
            // Width is a fraction of the SOURCE short side; convert to uv per axis so dots stay round in the image.
            val ruvX = if (aspect >= 1f) w / 2f / aspect else w / 2f
            val ruvY = if (aspect >= 1f) w / 2f else w / 2f * aspect
            val rx = max(ruvX * SIZE, 0.75f)
            val ry = max(ruvY * SIZE, 0.75f)
            val step = max(1f, min(rx, ry) * 0.5f)
            var px = Float.NaN
            var py = Float.NaN
            var i = 0
            while (i + 1 < s.points.size) {
                val x = s.points[i] * SIZE
                val y = s.points[i + 1] * SIZE
                i += 2
                if (!x.isFinite() || !y.isFinite()) continue
                if (px.isNaN()) {
                    stamp(mask, x, y, rx, ry, value)
                } else {
                    val dx = x - px
                    val dy = y - py
                    // Cap the stamp count so a wild out-of-range point cannot stall the GL thread.
                    val n = min(4096, max(1, ceil(sqrt(dx * dx + dy * dy) / step).toInt()))
                    for (k in 1..n) stamp(mask, px + dx * k / n, py + dy * k / n, rx, ry, value)
                }
                px = x
                py = y
            }
        }
        return mask
    }

    // Even-odd scanline fill at pixel centres of the polygon x0,y0,x1,y1… (source uv).
    private fun fillPolygon(mask: ByteArray, pts: List<Float>) {
        val k = pts.size / 2
        if (pts.any { !it.isFinite() }) return
        val xs = FloatArray(k) { pts[it * 2] * SIZE }
        val ys = FloatArray(k) { pts[it * 2 + 1] * SIZE }
        val y0 = max(0, floor(ys.min()).toInt())
        val y1 = min(SIZE - 1, ceil(ys.max()).toInt())
        val cross = FloatArray(k)
        for (y in y0..y1) {
            val py = y + 0.5f
            var c = 0
            for (i in 0 until k) {
                val j = (i + 1) % k
                val ya = ys[i]
                val yb = ys[j]
                if ((ya <= py && yb > py) || (yb <= py && ya > py)) cross[c++] = xs[i] + (py - ya) / (yb - ya) * (xs[j] - xs[i])
            }
            java.util.Arrays.sort(cross, 0, c)
            var p = 0
            while (p + 1 < c) {
                val xa = max(0, ceil(cross[p] - 0.5f).toInt())
                val xb = min(SIZE - 1, ceil(cross[p + 1] - 0.5f).toInt() - 1)
                for (x in xa..xb) mask[y * SIZE + x] = 255.toByte()
                p += 2
            }
        }
    }

    /**
     * Cover rectangle dragged from ([x0], [y0]) to ([x1], [y1]) in OUTPUT space as a quad stroke in SOURCE uv (so it follows
     * crop and rotation like brush strokes); null when it is too thin to mean anything.
     */
    fun rectStroke(x0: Float, y0: Float, x1: Float, y1: Float, srcW: Int, srcH: Int, crop: CropState): Stroke? {
        val l = min(x0, x1)
        val r = max(x0, x1)
        val t = min(y0, y1)
        val b = max(y0, y1)
        if (r - l < MIN_RECT || b - t < MIN_RECT) return null
        val pts = ArrayList<Float>(8)
        for ((ox, oy) in listOf(l to t, r to t, r to b, l to b)) {
            val (sx, sy) = Geometry.outputToSource(ox, oy, srcW, srcH, crop)
            if (!sx.isFinite() || !sy.isFinite()) return null
            pts.add(sx)
            pts.add(sy)
        }
        return Stroke(brush = RECT, points = pts)
    }

    /**
     * "Che mặt tự động": one cover rectangle per face box (left, top, right, bottom in source uv), grown by [pad] of its size
     * on every side to take in hair line and chin; [skipLargest] leaves the biggest face (the main person) uncovered.
     */
    fun faceStrokes(boxes: List<FloatArray>, skipLargest: Boolean, pad: Float = FACE_PAD): List<Stroke> {
        val largest = if (skipLargest) boxes.indices.maxByOrNull { (boxes[it][2] - boxes[it][0]) * (boxes[it][3] - boxes[it][1]) } else null
        return boxes.filterIndexed { i, _ -> i != largest }.map { bx ->
            val px = (bx[2] - bx[0]) * pad
            val py = (bx[3] - bx[1]) * pad
            val l = bx[0] - px
            val t = bx[1] - py
            val r = bx[2] + px
            val b = bx[3] + py
            Stroke(brush = RECT, points = listOf(l, t, r, t, r, b, l, b))
        }
    }

    private fun stamp(mask: ByteArray, cx: Float, cy: Float, rx: Float, ry: Float, value: Byte) {
        // Far outside the mask nothing can be covered; also keeps the Float->Int conversions sane.
        if (cx < -SIZE.toFloat() || cx > 2f * SIZE || cy < -SIZE.toFloat() || cy > 2f * SIZE) return
        val y0 = max(0, floor(cy - ry).toInt())
        val y1 = min(SIZE - 1, ceil(cy + ry).toInt())
        for (y in y0..y1) {
            val ny = (y + 0.5f - cy) / ry
            val rem = 1f - ny * ny
            if (rem < 0f) continue
            val half = sqrt(rem) * rx
            val x0 = max(0, floor(cx - half - 0.5f).toInt())
            val x1 = min(SIZE - 1, ceil(cx + half - 0.5f).toInt())
            for (x in x0..x1) {
                val nx = (x + 0.5f - cx) / rx
                if (nx * nx + ny * ny <= 1f) mask[y * SIZE + x] = value
            }
        }
    }

    fun toSource(stroke: Stroke, srcW: Int, srcH: Int, crop: CropState): Stroke {
        val (outW, outH) = Geometry.outputSize(srcW, srcH, crop)
        // Width is a fraction of the output short side; the mask wants a fraction of the source short side.
        val widthPx = stroke.width * min(outW, outH)
        val pts = ArrayList<Float>(stroke.points.size)
        var i = 0
        while (i + 1 < stroke.points.size) {
            val (sx, sy) = Geometry.outputToSource(stroke.points[i], stroke.points[i + 1], srcW, srcH, crop)
            if (sx.isFinite() && sy.isFinite()) {
                pts.add(sx)
                pts.add(sy)
            }
            i += 2
        }
        val shortSrc = max(1, min(srcW, srcH))
        return stroke.copy(width = widthPx / shortSrc, points = pts)
    }
}
