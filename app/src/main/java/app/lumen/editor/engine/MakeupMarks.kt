package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupMole
import app.lumen.editor.model.MakeupStroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Moles / freckles and makeup-pen strokes (04 §4.1). */
object MakeupMarks {
    private const val FRECKLE_COLOR = 0xFF8A5A40L
    private const val FRECKLE_DOTS = 30

    fun paintMoles(canvas: MakeupCanvas, face: Face, frame: FaceFrame, m: Makeup) {
        for ((idx, mole) in m.moles.withIndex()) {
            val amount = mole.amount
            if (!(amount > 0f) || !mole.x.isFinite() || !mole.y.isFinite() || !(mole.size > 0f)) continue
            val k = amount.coerceAtMost(1f)
            if (mole.kind == "freckles") freckles(canvas, frame, mole, idx, k) else mole(canvas, frame, mole, k)
        }
    }

    private fun mole(canvas: MakeupCanvas, frame: FaceFrame, mole: MakeupMole, k: Float) {
        val (u, v) = frame.toUv(mole.x, mole.y)
        val r = max(0.8f, mole.size / 2f * frame.unit * canvas.pxPerHeight)
        val mask = canvas.mask()
        canvas.fillEllipse(mask, u, v, r, r, 0f, 1f, 0.5f)
        canvas.paint(canvas.over, mask, MakeupCatalog.MOLE_COLOR, 0.85f * k)
    }

    private fun freckles(canvas: MakeupCanvas, frame: FaceFrame, mole: MakeupMole, idx: Int, k: Float) {
        val toPx = frame.unit * canvas.pxPerHeight
        val a = mole.size / 2f
        val b = mole.size / 1.5f / 2f
        val mask = canvas.mask()
        for (d in 0 until FRECKLE_DOTS) {
            val dia = 0.012f + 0.018f * MakeupCanvas.hash(d, idx, 3)
            val rr = dia / 2f
            // Dot centre kept far enough inside that the whole dot stays in the ellipse.
            val ea = max(0f, a - rr)
            val eb = max(0f, b - rr)
            val rad = sqrt(MakeupCanvas.hash(d, idx, 1))
            val th = 2f * PI.toFloat() * MakeupCanvas.hash(d, idx, 2)
            val (u, v) = frame.toUv(mole.x + cos(th) * rad * ea, mole.y + sin(th) * rad * eb)
            val alpha = 0.25f + 0.3f * MakeupCanvas.hash(d, idx, 4)
            val px = max(0.8f, rr * toPx)
            java.util.Arrays.fill(mask, 0f)
            canvas.fillEllipse(mask, u, v, px, px, 0f, 1f, 0.4f)
            canvas.paint(canvas.over, mask, FRECKLE_COLOR, alpha * k)
        }
    }

    fun paintStrokes(canvas: MakeupCanvas, strokes: List<MakeupStroke>, srcW: Int, srcH: Int) {
        if (strokes.isEmpty() || srcW <= 0 || srcH <= 0) return
        // One scratch canvas for the whole bake so an eraser only reaches earlier pen strokes.
        val scratch = MakeupCanvas(canvas.left, canvas.top, canvas.right, canvas.bottom, canvas.width, canvas.height, canvas.srcAspect)
        val mask = canvas.mask()
        val short = min(srcW, srcH).toFloat()
        val pxPerSrc = canvas.width / ((canvas.right - canvas.left) * srcW)
        val shortGrid = short * pxPerSrc
        for ((si, s) in strokes.withIndex()) {
            val width = (if (s.width.isFinite()) s.width else 0.03f).coerceIn(0.005f, 0.15f)
            val opacity = (if (s.opacity.isFinite()) s.opacity else 0.6f).coerceIn(0f, 1f)
            val softness = (if (s.softness.isFinite()) s.softness else 0.6f).coerceIn(0f, 1f)
            val grain = (if (s.grain.isFinite()) s.grain else 0f).coerceIn(0f, 1f)
            if (opacity <= 0f) continue
            val us = ArrayList<Float>()
            val vs = ArrayList<Float>()
            for (k in 0 until s.points.size / 2) {
                val u = s.points[k * 2]
                val v = s.points[k * 2 + 1]
                if (u.isFinite() && v.isFinite()) { us.add(u); vs.add(v) }
            }
            if (us.isEmpty()) continue
            val radius = width * shortGrid / 2f
            if (us.size == 1) canvas.fillSegment(mask, us[0], vs[0], us[0], vs[0], radius)
            else for (i in 1 until us.size) canvas.fillSegment(mask, us[i - 1], vs[i - 1], us[i], vs[i], radius)

            // Only the box the stroke touches (plus the blur reach) is softened and later cleared.
            val soft = softness * 0.6f * radius
            val pad = (soft * 2f).toInt() + 3
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (i in us.indices) {
                val gx = canvas.gx(us[i]); val gy = canvas.gy(vs[i])
                x0 = min(x0, gx); x1 = max(x1, gx); y0 = min(y0, gy); y1 = max(y1, gy)
            }
            val rx0 = max(0, floor(x0 - radius).toInt() - pad)
            val ry0 = max(0, floor(y0 - radius).toInt() - pad)
            val rx1 = min(canvas.width, floor(x1 + radius).toInt() + 1 + pad)
            val ry1 = min(canvas.height, floor(y1 + radius).toInt() + 1 + pad)
            if (rx1 > rx0 && ry1 > ry0) {
                if (soft >= 1f) softenRegion(mask, canvas.width, rx0, ry0, rx1, ry1, soft.toInt().coerceAtLeast(1))
                val color = s.color
                when (s.pen) {
                    "eraser" -> for (layer in listOf(scratch.tint, scratch.light, scratch.over)) scratch.erase(layer, mask, opacity)
                    "highlight", "contour" -> scratch.paint(scratch.light, mask, color, opacity)
                    else -> scratch.paint(scratch.tint, mask, color, opacity)
                }
                if (grain > 0f && s.pen != "eraser") {
                    scratch.sparkle(mask, (0.004f + 0.02f * grain) * shortGrid, opacity, si, color or 0xFF000000L)
                }
                for (y in ry0 until ry1) java.util.Arrays.fill(mask, y * canvas.width + rx0, y * canvas.width + rx1, 0f)
            }
        }
        canvas.overlay(scratch)
    }

    // Two box-blur passes on the sub-rectangle only; the margin around the stroke is zero so the clamped borders do not matter.
    private fun softenRegion(mask: FloatArray, w: Int, x0: Int, y0: Int, x1: Int, y1: Int, r: Int) {
        val rw = x1 - x0
        val rh = y1 - y0
        val sub = FloatArray(rw * rh)
        for (y in 0 until rh) System.arraycopy(mask, (y0 + y) * w + x0, sub, y * rw, rw)
        val out = SegmenterMath.boxMean(SegmenterMath.boxMean(sub, rw, rh, r), rw, rh, r)
        for (y in 0 until rh) System.arraycopy(out, y * rw, mask, (y0 + y) * w + x0, rw)
    }
}
