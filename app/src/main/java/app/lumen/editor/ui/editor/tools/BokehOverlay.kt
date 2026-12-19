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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import kotlin.math.hypot
import kotlin.math.min

/** Tap to set the focus point ([brush] null) or paint keep-sharp / force-blur strokes; all points are stored in source uv. */
@Composable
fun BokehOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke?, modifier: Modifier) {
    // Nothing to focus or paint until the model has run.
    if (vm.bokehField == null) return
    val current by rememberUpdatedState(state)
    val brushNow by rememberUpdatedState(brush)
    val srcW = preview.width
    val srcH = preview.height
    val density = LocalDensity.current
    val focusDesc = stringResource(R.string.ta_bokeh_desc_focus)
    val paintDesc = stringResource(R.string.ta_bokeh_desc_paint)
    val ringRadius = with(density) { 22.dp.toPx() }
    val tapSlop = with(density) { 24.dp.toPx() }
    // Stroke being dragged, in OUTPUT space; converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }

    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = if (brush == null) focusDesc else paintDesc
            }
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
                        // Tap to focus: ignore drags so a pinch or pan is not read as a tap.
                        var travelled = 0f
                        var multi = false
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) multi = true
                            for (c in event.changes) {
                                travelled = maxOf(travelled, hypot(c.position.x - down.position.x, c.position.y - down.position.y))
                            }
                        } while (event.changes.any { it.pressed })
                        if (multi || travelled > tapSlop) return@awaitEachGesture
                        val uv = focusFromTap(nx(down.position.x), ny(down.position.y)) { x, y ->
                            Geometry.outputToSource(x, y, srcW, srcH, current.crop)
                        } ?: return@awaitEachGesture
                        vm.applyStep { st -> st.copy(bokeh = st.bokeh.copy(focusX = uv.first, focusY = uv.second)) }
                        return@awaitEachGesture
                    }

                    val zoom = BrushInput.currentZoom()
                    val minDist = BrushInput.minDist(zoom)
                    val base = BrushInput.zoomAdjusted(b, zoom).copy(brush = if (b.brush == "eraser") "eraser" else "solid")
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
                            // A new strokes list is what tells the field to be recomposed.
                            vm.applyStep { st -> st.copy(bokeh = st.bokeh.copy(strokes = st.bokeh.strokes + src)) }
                        }
                    }
                    live = null
                }
            },
    ) {
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            if (brush == null) {
                val fx = state.bokeh.focusX
                val fy = state.bokeh.focusY
                if (fx != null && fy != null) {
                    val (ox, oy) = Geometry.sourceToOutput(fx, fy, srcW, srcH, state.crop)
                    val at = Offset(box.left + ox * box.width, box.top + oy * box.height)
                    // Black under white so the ring reads on both light and dark photos.
                    drawCircle(Color.Black, ringRadius + 2f, at, style = DrawStroke(width = 2f))
                    drawCircle(Color.White, ringRadius, at, style = DrawStroke(width = 3f))
                }
                return@clipRect
            }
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
            // Green = stays sharp, red = forced blur, matching the shader's keep-region tint.
            val tint = if (l.brush == "eraser") Color.Red.copy(alpha = 0.4f) else Color(0xFF4CAF50).copy(alpha = 0.5f)
            drawPath(path, tint, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val tip = Offset(box.left + l.points[l.points.size - 2] * box.width, box.top + l.points[l.points.size - 1] * box.height)
            drawCircle(Color.White, dia / 2f, tip, style = DrawStroke(width = 2f))
        }
    }
}
