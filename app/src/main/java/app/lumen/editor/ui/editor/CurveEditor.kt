package app.lumen.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Curves
import app.lumen.editor.model.CurvePoint
import kotlin.math.abs

/**
 * Tone-curve editor. Drag a point to move it, tap empty space to add a point,
 * long-press or double-tap a middle point to remove it. The end points only move vertically.
 */
@Composable
fun CurveEditor(
    points: List<CurvePoint>,
    color: Color,
    onChange: (List<CurvePoint>) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current by rememberUpdatedState(points)
    val slop = with(LocalDensity.current) { 28.dp.toPx() }

    fun toNorm(p: Offset, w: Float, h: Float) = CurvePoint((p.x / w).coerceIn(0f, 1f), (1f - p.y / h).coerceIn(0f, 1f))
    fun nearest(p: Offset, w: Float, h: Float): Int? = current.indices.minByOrNull {
        val q = current[it]
        abs(q.x * w - p.x) + abs((1f - q.y) * h - p.y)
    }?.takeIf {
        val q = current[it]
        abs(q.x * w - p.x) < slop && abs((1f - q.y) * h - p.y) < slop
    }

    fun removeAt(pos: Offset, w: Float, h: Float) {
        val i = nearest(pos, w, h)
        if (i != null && i != 0 && i != current.lastIndex) {
            onChange(current.filterIndexed { idx, _ -> idx != i })
            onCommit()
        }
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        if (nearest(pos, w, h) == null) {
                            onChange((current + toNorm(pos, w, h)).sortedBy { it.x })
                            onCommit()
                        }
                    },
                    onLongPress = { pos -> removeAt(pos, size.width.toFloat(), size.height.toFloat()) },
                    onDoubleTap = { pos -> removeAt(pos, size.width.toFloat(), size.height.toFloat()) },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val index = nearest(down.position, w, h) ?: return@awaitEachGesture
                    var moved = false
                    drag(down.id) { change ->
                        change.consume()
                        moved = true
                        val pts = current.toMutableList()
                        val n = toNorm(change.position, w, h)
                        val lo = if (index == 0) 0f else pts[index - 1].x + 0.01f
                        val hi = if (index == pts.lastIndex) 1f else pts[index + 1].x - 0.01f
                        val x = when (index) {
                            0 -> 0f
                            pts.lastIndex -> 1f
                            else -> n.x.coerceIn(lo, hi)
                        }
                        pts[index] = CurvePoint(x, n.y)
                        onChange(pts)
                    }
                    if (moved) onCommit()
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val grid = Color.White.copy(alpha = 0.15f)
        for (i in 1..3) {
            drawLine(grid, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h))
            drawLine(grid, Offset(0f, h * i / 4f), Offset(w, h * i / 4f))
        }
        drawLine(grid, Offset(0f, h), Offset(w, 0f))

        val f = Curves.evaluator(points)
        val path = Path()
        val steps = 64
        for (s in 0..steps) {
            val x = s / steps.toFloat()
            val p = Offset(x * w, (1f - f(x)) * h)
            if (s == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx()))
        points.forEach { drawCircle(color, 6.dp.toPx(), Offset(it.x * w, (1f - it.y) * h)) }
    }
}
