package app.lumen.editor.camera

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader

/** Draws [FaceFx.Mark]s on an Android canvas: [map] turns photo pixels into canvas pixels, [k] is canvas px per photo px. */
object FaceFxDraw {
    fun draw(canvas: Canvas, marks: List<FaceFx.Mark>, k: Float, map: (Float, Float) -> Pair<Float, Float>) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (m in marks) {
            when (m) {
                is FaceFx.Mark.Line -> {
                    val path = Path()
                    for (i in m.xy.indices step 2) {
                        val (x, y) = map(m.xy[i], m.xy[i + 1])
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    paint.reset(); paint.isAntiAlias = true
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeWidth = (m.width * k).coerceAtLeast(1f)
                    paint.color = m.argb.toInt()
                    if (m.blur * k >= 0.5f) paint.maskFilter = BlurMaskFilter(m.blur * k, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawPath(path, paint)
                }
                is FaceFx.Mark.Spot -> {
                    val (x, y) = map(m.cx, m.cy)
                    paint.reset(); paint.isAntiAlias = true
                    paint.color = m.argb.toInt()
                    if (m.r * k >= 1f) paint.maskFilter = BlurMaskFilter(m.r * k * 0.5f, BlurMaskFilter.Blur.NORMAL)
                    canvas.drawCircle(x, y, (m.r * k).coerceAtLeast(1f), paint)
                }
                is FaceFx.Mark.Glow -> {
                    val (x, y) = map(m.cx, m.cy)
                    val rx = (m.rx * k).coerceAtLeast(1f)
                    val ry = (m.ry * k).coerceAtLeast(1f)
                    paint.reset(); paint.isAntiAlias = true
                    val c = m.argb.toInt()
                    paint.shader = RadialGradient(0f, 0f, 1f, intArrayOf(c, c and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
                    canvas.save()
                    canvas.translate(x, y)
                    canvas.scale(rx, ry)
                    canvas.drawCircle(0f, 0f, 1f, paint)
                    canvas.restore()
                }
            }
        }
    }
}
