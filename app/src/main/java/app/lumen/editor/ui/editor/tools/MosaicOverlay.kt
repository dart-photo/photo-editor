package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import kotlin.math.abs
import kotlin.math.min
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import app.lumen.editor.engine.LayerRenderer
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox

@Composable
fun MosaicOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)
    val currentBrush by rememberUpdatedState(brush)
    // Stroke being dragged, in OUTPUT space; converted to source uv only on release.
    var liveMeta by remember { androidx.compose.runtime.mutableStateOf<Stroke?>(null) }
    val livePoints = remember { ArrayList<Float>(256) }
    var liveTick by remember { mutableIntStateOf(0) }
    // Cover rectangle being dragged: x0, y0, x1, y1 in OUTPUT space.
    var liveRect by remember { androidx.compose.runtime.mutableStateOf<FloatArray?>(null) }

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            fun nx(px: Float) = (px - b.left) / b.width
            fun ny(py: Float) = (py - b.top) / b.height
            if (currentBrush.brush == MosaicMask.RECT) {
                // Cover rectangle (13 C7): drag corner to corner; stored as a quad in source uv on release.
                val x0 = nx(down.position.x)
                val y0 = ny(down.position.y)
                var r = floatArrayOf(x0, y0, x0, y0)
                liveRect = r
                var cancelled = false
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size >= 2) { cancelled = true; break }
                    event.changes.lastOrNull()?.let { c ->
                        r = floatArrayOf(x0, y0, nx(c.position.x).coerceIn(0f, 1f), ny(c.position.y).coerceIn(0f, 1f))
                        c.consume()
                    }
                    liveRect = r
                } while (event.changes.any { it.pressed })
                liveRect = null
                if (!cancelled) {
                    MosaicMask.rectStroke(r[0], r[1], r[2], r[3], preview.width, preview.height, currentState.crop)?.let { st ->
                        vm.applyStep { it.copy(mosaic = it.mosaic.copy(strokes = it.mosaic.strokes + st)) }
                    }
                }
                return@awaitEachGesture
            }
            val zoom = BrushInput.currentZoom()
            val minDist = BrushInput.minDist(zoom)
            val base = BrushInput.zoomAdjusted(currentBrush, zoom).copy(brush = if (currentBrush.brush == "eraser") "eraser" else "solid")
            livePoints.clear()
            StrokeMath.appendTo(livePoints, nx(down.position.x), ny(down.position.y), minDist)
            liveMeta = base
            liveTick++
            var cancelled = false
            var lastX = nx(down.position.x)
            var lastY = ny(down.position.y)
            do {
                val event = awaitPointerEvent()
                if (BrushInput.isCancelled(event)) { cancelled = true; break }
                var changed = false
                for (c in event.changes) {
                    if (c.id == down.id) {
                        if (BrushInput.appendChange(livePoints, c, ::nx, ::ny, minDist)) changed = true
                        lastX = nx(c.position.x)
                        lastY = ny(c.position.y)
                    }
                    c.consume()
                }
                if (changed) liveTick++
            } while (event.changes.any { it.pressed })
            if (!cancelled && livePoints.isNotEmpty()) {
                BrushInput.appendEnd(livePoints, lastX, lastY)
                val done = StrokeMath.simplify(base.copy(points = livePoints.toList()), maxPoints = 2000)
                val st = currentState
                val src = MosaicMask.toSource(done, preview.width, preview.height, st.crop)
                if (src.points.isNotEmpty()) {
                    vm.applyStep { it.copy(mosaic = it.mosaic.copy(strokes = it.mosaic.strokes + src)) }
                }
            }
            liveMeta = null
            livePoints.clear()
            liveTick++
        }
    }

    Canvas(modifier.then(gestures)) {
        val b = box(size.width, size.height)
        liveRect?.let { r ->
            val tl = Offset(b.left + min(r[0], r[2]) * b.width, b.top + min(r[1], r[3]) * b.height)
            val sz = Size(abs(r[2] - r[0]) * b.width, abs(r[3] - r[1]) * b.height)
            drawRect(Color.White.copy(alpha = 0.45f), tl, sz)
            drawRect(Color.White, tl, sz, style = DrawStroke(2f))
        }
        if (liveTick < 0) return@Canvas
        val meta = liveMeta ?: return@Canvas
        if (livePoints.size < 2) return@Canvas
        val l = meta.copy(points = livePoints)
        // The real effect only appears after release, so show a translucent footprint while dragging.
        val shown = if (l.brush == "eraser") l.copy(brush = "solid", color = 0xFFFFFFFF, opacity = 0.35f) else l.copy(brush = "solid", color = 0xFFFFFFFF, opacity = 0.6f)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            val saved = n.save()
            n.translate(b.left, b.top)
            n.clipRect(0f, 0f, b.width, b.height)
            LayerRenderer.drawStroke(n, shown, b.width, b.height)
            n.restoreToCount(saved)
        }
    }
}
