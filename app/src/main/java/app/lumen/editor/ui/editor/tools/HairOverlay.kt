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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.min
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/**
 * With a [brush] a drag paints one add / remove-hair stroke (stored in source uv, one undo step) or a grow-hair stroke
 * ([EditorViewModel.growHair]); without one,
 * holding shows the original via [onCompare].
 */
@Composable
fun HairOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke?, onCompare: (Boolean) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val brushNow by rememberUpdatedState(brush)
    val srcW = preview.width
    val srcH = preview.height
    // Stroke being dragged, in OUTPUT space; converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }

    val desc = stringResource(if (brush == null) R.string.tb_hair_hold_compare else R.string.tb_hair_brush_desc)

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
                    val b = brushNow

                    if (b == null) {
                        val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        held.consume()
                        onCompare(true)
                        try {
                            do {
                                val event = awaitPointerEvent()
                            } while (event.changes.any { it.pressed })
                        } finally {
                            onCompare(false)
                        }
                        return@awaitEachGesture
                    }

                    val zoom = BrushInput.currentZoom()
                    val minDist = BrushInput.minDist(zoom)
                    val base = BrushInput.zoomAdjusted(b, zoom).copy(brush = if (b.brush == "eraser" || b.brush == "grow") b.brush else "solid")
                    val pts = ArrayList<Float>(256)
                    StrokeMath.appendTo(pts, nx(down.position.x), ny(down.position.y), minDist)
                    live = base.copy(points = pts.toList())
                    var cancelled = false
                    var lastX = nx(down.position.x)
                    var lastY = ny(down.position.y)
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
                            if (src.brush == "grow") {
                                // Grow hair (13 B12) becomes strands drawn into the photo, not a mask edit.
                                vm.growHair(src.points, src.width)
                            } else {
                                // A new strokes list is what tells the field to be recomposed.
                                vm.applyStep { st -> st.copy(hair = addHairStroke(st.hair, src)) }
                            }
                        }
                    }
                    live = null
                }
            },
    ) {
        val l = live ?: return@Canvas
        if (l.points.size < 2) return@Canvas
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            val path = Path()
            var i = 0
            while (i + 1 < l.points.size) {
                val px = box.left + l.points[i] * box.width
                val py = box.top + l.points[i + 1] * box.height
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                i += 2
            }
            val dia = l.width * min(box.width, box.height)
            // Green = hair added, red = hair removed, matching the show-mask tint.
            val tint = when (l.brush) {
                "eraser" -> Color.Red.copy(alpha = 0.4f)
                "grow" -> Color(0xFF8A5A3C).copy(alpha = 0.5f)
                else -> Color(0xFF4CAF50).copy(alpha = 0.5f)
            }
            drawPath(path, tint, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val tip = Offset(box.left + l.points[l.points.size - 2] * box.width, box.top + l.points[l.points.size - 1] * box.height)
            drawCircle(Color.White, dia / 2f, tip, style = DrawStroke(width = 2f))
        }
    }
}
