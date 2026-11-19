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
