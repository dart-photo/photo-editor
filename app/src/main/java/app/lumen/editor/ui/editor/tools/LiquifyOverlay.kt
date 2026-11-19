package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.WarpField
import app.lumen.editor.model.EditState
import app.lumen.editor.model.WarpStroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.abs
import kotlin.math.min

private const val MAX_POINTS = 600
private const val HOLD_MS = 80L

@Composable
fun LiquifyOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: WarpStroke, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)
    val currentBrush by rememberUpdatedState(brush)
    // Finger path in OUTPUT space (0..1 of the framed image); converted to source uv only on release.
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    // Brush radius is a fraction of the source short side; this is how many view pixels that spans.
    fun radiusPx(b: Geometry.Box, r: Float): Float {
        val (outW, _) = Geometry.outputSize(preview.width, preview.height, currentState.crop)
        return r * min(preview.width, preview.height) * b.width / outW.coerceAtLeast(1)
    }

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            fun at(o: Offset) = Offset((o.x - b.left) / b.width, (o.y - b.top) / b.height)
            val path = ArrayList<Offset>()
            path.add(at(down.position))
            live = path.toList()
            var cancelled = false
            // Bloat and pinch keep growing while the finger rests: re-stamp the last point every HOLD_MS.
            val grows = currentBrush.mode == "bloat" || currentBrush.mode == "pinch"
            while (true) {
                val event = if (grows) withTimeoutOrNull(HOLD_MS) { awaitPointerEvent() } else awaitPointerEvent()
                if (event == null) {
                    if (path.size < MAX_POINTS) path.add(path.last())
                    continue
                }
                // A second finger means pinch/pan intent, not warping.
                if (event.changes.size >= 2) { cancelled = true; break }
                for (c in event.changes) {
                    val p = at(c.position)
                    val last = path.last()
                    // Skip sub-pixel jitter; the field builder interpolates between points anyway.
                    if (path.size < MAX_POINTS && (abs(p.x - last.x) > 0.004f || abs(p.y - last.y) > 0.004f)) path.add(p)
                    c.consume()
                }
                live = path.toList()
                if (event.changes.none { it.pressed }) break
            }
            live = emptyList()
            if (cancelled) return@awaitEachGesture
            val st = currentState
            val pts = ArrayList<Float>(path.size * 2)
            for (p in path) {
                val (sx, sy) = Geometry.outputToSource(p.x, p.y, preview.width, preview.height, st.crop)
                if (sx.isFinite() && sy.isFinite()) { pts.add(sx); pts.add(sy) }
            }
            if (pts.isEmpty()) return@awaitEachGesture
            val stroke = WarpField.clampStroke(currentBrush.copy(points = pts))
            vm.applyStep { it.copy(warp = it.warp.copy(strokes = it.warp.strokes + stroke)) }
        }
    }

    Canvas(modifier.then(gestures)) {
        val pts = live
        if (pts.isEmpty()) return@Canvas
        val b = box(size.width, size.height)
        val mapped = pts.map { Offset(b.left + it.x * b.width, b.top + it.y * b.height) }
        for (i in 1 until mapped.size) drawLine(Color.White.copy(alpha = 0.6f), mapped[i - 1], mapped[i], strokeWidth = 2f)
        drawCircle(Color.White, radius = radiusPx(b, currentBrush.radius), center = mapped.last(), style = DrawStroke(width = 2f))
    }
}
