package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.R
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.min

private val REMOVE_TINT = Color(0xFFE53935).copy(alpha = 0.5f)

/** Drags add strokes (stored in source uv) to the screen's pending list; a long press without moving shows the original via [onCompare]. */
@Composable
fun RemoveOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, strokes: List<Stroke>, onStrokes: (List<Stroke>) -> Unit, onCompare: (Boolean) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val brushNow by rememberUpdatedState(brush)
    val strokesNow by rememberUpdatedState(strokes)
    val srcW = preview.width
    val srcH = preview.height
    // Stroke being dragged, in OUTPUT space; converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }
    val desc = stringResource(R.string.rm_overlay_desc)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = desc }
            .pointerInput(srcW, srcH) {
                awaitEachGesture {
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = previewBox(w, h, srcW, srcH, current.crop, false)
                    if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
                    fun nx(px: Float) = (px - box.left) / box.width
                    fun ny(py: Float) = (py - box.top) / box.height
                    // Hold still = compare; moving (or lifting) before the timeout falls through to painting.
                    val held = awaitLongPressOrCancellation(down.id)
                    if (held != null) {
                        held.consume()
                        onCompare(true)
                        try {
                            do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                        } finally {
                            onCompare(false)
                        }
                        return@awaitEachGesture
                    }
                    if (vm.removalBusy) return@awaitEachGesture
                    val base = brushNow.copy(brush = "solid", points = emptyList())
                    var s = StrokeMath.append(base, nx(down.position.x), ny(down.position.y))
                    val now = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (now != null) s = StrokeMath.append(s, nx(now.position.x), ny(now.position.y))
                    live = s
                    var cancelled = false
                    var pressed = now?.pressed == true
                    while (pressed) {
                        val event = awaitPointerEvent()
                        // A second finger means pinch/pan intent, not drawing.
                        if (event.changes.size >= 2) { cancelled = true; break }
                        for (c in event.changes) {
                            s = StrokeMath.append(s, nx(c.position.x), ny(c.position.y))
                            c.consume()
                        }
                        live = s
                        pressed = event.changes.any { it.pressed }
                    }
                    live = null
                    if (!cancelled && s.points.isNotEmpty()) {
                        val src = MosaicMask.toSource(StrokeMath.simplify(s), srcW, srcH, current.crop)
                        if (src.points.isNotEmpty()) onStrokes(strokesNow + src)
                    }
                }
            },
    ) {
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            fun drawOne(points: List<Float>, width: Float, toBox: (Float, Float) -> Offset, ring: Boolean) {
                if (points.size < 2) return
                val dia = width * min(box.width, box.height)
                val path = Path()
                var i = 0
                while (i + 1 < points.size) {
                    val p = toBox(points[i], points[i + 1])
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    i += 2
                }
                // A one-point stroke is a dot: nudge so the round cap shows.
                if (points.size == 2) path.relativeLineTo(0.01f, 0f)
                drawPath(path, REMOVE_TINT, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (ring) drawCircle(Color.White, dia / 2f, toBox(points[points.size - 2], points[points.size - 1]), style = DrawStroke(width = 2f))
            }
            for (st in strokes) {
                drawOne(st.points, st.width, { u, v ->
                    val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
                    Offset(box.left + ox * box.width, box.top + oy * box.height)
                }, false)
            }
            live?.let { l -> drawOne(l.points, l.width, { x, y -> Offset(box.left + x * box.width, box.top + y * box.height) }, true) }
        }
    }
}
