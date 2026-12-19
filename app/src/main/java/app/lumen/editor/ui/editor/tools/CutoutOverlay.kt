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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.min

/** Brush id stored on a stroke: unknown ids fall back to "solid" so a stray value never silently erases. */
internal fun cutoutStrokeBrush(id: String) = if (id == "eraser" || id == "quick") id else "solid"

/** Tap-to-select rides on the brush id held by the screen ("tap" = Thêm, "tap_remove" = Bớt), so no extra screen state is needed. */
internal const val TAP_BRUSH = "tap"
internal const val TAP_REMOVE_BRUSH = "tap_remove"

internal fun isTapBrush(id: String) = id == TAP_BRUSH || id == TAP_REMOVE_BRUSH

/** (u, v, keep) triples stored in CutoutState.tapPoints; a trailing partial triple is ignored. */
internal fun tapDots(points: List<Float>): List<Triple<Float, Float, Boolean>> =
    (0 until points.size / 3).map { i -> Triple(points[i * 3], points[i * 3 + 1], points[i * 3 + 2] > 0.5f) }

/** A tap needs a source position inside the photo; the crop can map the view outside it. */
internal fun tapInsidePhoto(u: Float, v: Float) = u in 0f..1f && v in 0f..1f

/** Tints what is outside the mask and paints refine strokes with [brush] ("solid" adds, "quick" grows along colour and edges, "eraser" removes). */
@Composable
fun CutoutOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier, onLongPress: () -> Unit = {}) {
    // Nothing to refine until the model has run (unless tap mode is picking the first object); the shader tints the outside, so no mask is drawn here.
    if (vm.cutoutMask == null && !isTapBrush(brush.brush)) return
    val current by rememberUpdatedState(state)
    val brushNow by rememberUpdatedState(brush)
    val srcW = preview.width
    val srcH = preview.height
    // Stroke being dragged, in OUTPUT space; converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }
    val longPress by rememberUpdatedState(onLongPress)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    Canvas(
        modifier = modifier.pointerInput(srcW, srcH) {
            awaitEachGesture {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val down = awaitFirstDown(requireUnconsumed = false)
                val box = previewBox(w, h, srcW, srcH, current.crop, false)
                if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
                fun nx(px: Float) = (px - box.left) / box.width
                fun ny(py: Float) = (py - box.top) / box.height
                if (isTapBrush(brushNow.brush)) {
                    // Tap (not drag, not pinch) -> prompt in source uv; a drag in tap mode does nothing.
                    val slop = viewConfiguration.touchSlop
                    var moved = false
                    var multi = false
                    var last = down.position
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2) multi = true
                        event.changes.firstOrNull()?.let {
                            last = it.position
                            if ((it.position - down.position).getDistance() > slop) moved = true
                        }
                    } while (event.changes.any { it.pressed })
                    if (!moved && !multi) {
                        val (u, v) = Geometry.outputToSource(nx(last.x), ny(last.y), srcW, srcH, current.crop)
                        if (tapInsidePhoto(u, v) && !vm.cutoutBusy) vm.samTap(u, v, brushNow.brush == TAP_BRUSH)
                    }
                    return@awaitEachGesture
                }
                // Holding still copies the cut-out subject to the clipboard; moving (or lifting) first paints as before.
                if (vm.cutoutMask != null) {
                    val held = awaitLongPressOrCancellation(down.id)
                    if (held != null) {
                        held.consume()
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        longPress()
                        do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                }
                val zoom = BrushInput.currentZoom()
                val minDist = BrushInput.minDist(zoom)
                val base = BrushInput.zoomAdjusted(brushNow, zoom).copy(brush = cutoutStrokeBrush(brushNow.brush))
                val pts = ArrayList<Float>(256)
                StrokeMath.appendTo(pts, nx(down.position.x), ny(down.position.y), minDist)
                var lastX = nx(down.position.x)
                var lastY = ny(down.position.y)
                currentEvent.changes.firstOrNull { it.id == down.id }?.let {
                    BrushInput.appendChange(pts, it, ::nx, ::ny, minDist)
                    lastX = nx(it.position.x)
                    lastY = ny(it.position.y)
                }
                live = base.copy(points = pts.toList())
                var cancelled = false
                // The long-press wait may already have seen the finger lift (a tap = a dot).
                if (currentEvent.changes.none { it.pressed }) {
                    BrushInput.appendEnd(pts, lastX, lastY)
                    val src = MosaicMask.toSource(StrokeMath.simplify(base.copy(points = pts.toList()), maxPoints = 2000), srcW, srcH, current.crop)
                    if (src.points.isNotEmpty()) vm.applyStep { st -> st.copy(cutout = st.cutout.copy(strokes = st.cutout.strokes + src)) }
                    live = null
                    return@awaitEachGesture
                }
                do {
                    val event = awaitPointerEvent()
                    if (BrushInput.isCancelled(event)) { cancelled = true; break }
                    var changed = false
                    for (c in event.changes) {
                        if (c.id == down.id) {
                            if (BrushInput.appendChange(pts, c, ::nx, ::ny, minDist)) changed = true
                            lastX = nx(c.position.x)
                            lastY = ny(c.position.y)
                        }
                        c.consume()
                    }
                    if (changed) live = base.copy(points = pts.toList())
                } while (event.changes.any { it.pressed })
                if (!cancelled && pts.isNotEmpty()) {
                    BrushInput.appendEnd(pts, lastX, lastY)
                    val src = MosaicMask.toSource(StrokeMath.simplify(base.copy(points = pts.toList()), maxPoints = 2000), srcW, srcH, current.crop)
                    if (src.points.isNotEmpty()) {
                        // A new strokes list is what tells the mask to be recomposed.
                        vm.applyStep { st -> st.copy(cutout = st.cutout.copy(strokes = st.cutout.strokes + src)) }
                    }
                }
                live = null
            }
        },
    ) {
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        // Prompts of the tap mask: green keep / red remove, white ring for contrast on any photo.
        if (state.cutout.mode == "tap") {
            tapDots(state.cutout.tapPoints).forEach { (u, v, keep) ->
                val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
                val c = Offset(box.left + ox * box.width, box.top + oy * box.height)
                drawCircle(Color.White, 9.dp.toPx(), c)
                drawCircle(if (keep) Color(0xFF43A047) else Color(0xFFE53935), 6.dp.toPx(), c)
            }
        }
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            val l = live ?: return@clipRect
            if (l.points.size < 2) return@clipRect
            val path = Path()
            var i = 0
            while (i + 1 < l.points.size) {
                val px = box.left + l.points[i] * box.width
                val py = box.top + l.points[i + 1] * box.height
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                i += 2
            }
            val dia = l.width * min(box.width, box.height)
            val tint = when (l.brush) {
                "eraser" -> Color.Red.copy(alpha = 0.4f)
                "quick" -> Color(0xFF29B6F6).copy(alpha = 0.5f)
                else -> Color(0xFF4CAF50).copy(alpha = 0.5f)
            }
            drawPath(path, tint, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
            // Ring at the fingertip showing the brush size.
            val tip = Offset(box.left + l.points[l.points.size - 2] * box.width, box.top + l.points[l.points.size - 1] * box.height)
            drawCircle(Color.White, dia / 2f, tip, style = DrawStroke(width = 2f))
        }
    }
}
