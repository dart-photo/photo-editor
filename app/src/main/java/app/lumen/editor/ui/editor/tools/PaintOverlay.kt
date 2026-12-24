package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import app.lumen.editor.engine.LayerRenderer
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import java.util.UUID
import kotlin.math.min
import kotlin.random.Random

@Composable
fun PaintOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)
    val currentBrush by rememberUpdatedState(brush)
    // Stroke metadata + mutable point buffer + draw tick avoid O(n²) list copies during dragging.
    var liveMeta by remember { mutableStateOf<Stroke?>(null) }
    val livePoints = remember { ArrayList<Float>(256) }
    var liveTick by remember { mutableIntStateOf(0) }

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            val zoom = BrushInput.currentZoom()
            val minDist = BrushInput.minDist(zoom)
            fun nx(px: Float) = (px - b.left) / b.width
            fun ny(py: Float) = (py - b.top) / b.height
            // Keep screen-space brush width constant when zoomed in; fresh seed per pattern stroke.
            val start = BrushInput.zoomAdjusted(currentBrush, zoom).copy(
                seed = if (currentBrush.brush == "pattern") Random.nextInt() else 0,
            )
            livePoints.clear()
            StrokeMath.appendTo(livePoints, nx(down.position.x), ny(down.position.y), minDist)
            liveMeta = start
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
                val committed = StrokeMath.simplify(start.copy(points = livePoints.toList()), maxPoints = 2000)
                // Commit before clearing live preview so Compose updates both in the same frame without flicker.
                vm.applyStep { it.copy(layers = StrokeMath.addStroke(it.layers, committed) { UUID.randomUUID().toString() }) }
            }
            liveMeta = null
            livePoints.clear()
            liveTick++
        }
    }

    Canvas(modifier.then(gestures)) {
        // Read liveTick so Canvas redraws smoothly whenever points are appended.
        if (liveTick < 0) return@Canvas
        val meta = liveMeta ?: return@Canvas
        if (livePoints.size < 2) return@Canvas
        val b = box(size.width, size.height)
        val live = meta.copy(points = livePoints)
        // Eraser cannot be previewed on top of the photo, so show where it will wipe instead.
        val shown = if (live.brush == "eraser") live.copy(brush = "solid", color = 0xFFFFFFFF, opacity = 0.5f) else live
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            val saved = n.save()
            n.translate(b.left, b.top)
            n.clipRect(0f, 0f, b.width, b.height)
            LayerRenderer.drawLiveStroke(n, shown, b.width, b.height)
            n.restoreToCount(saved)
        }
        // Subtle tip ring matching the real brush diameter for precise drawing, especially when zoomed in.
        val tipX = b.left + livePoints[livePoints.size - 2] * b.width
        val tipY = b.top + livePoints[livePoints.size - 1] * b.height
        val radius = (meta.width * min(b.width, b.height)) / 2f
        if (radius >= 2f) {
            drawCircle(Color.Black.copy(alpha = 0.45f), radius + 1f, Offset(tipX, tipY), style = DrawStroke(1.5f))
            drawCircle(Color.White.copy(alpha = 0.85f), radius, Offset(tipX, tipY), style = DrawStroke(1f))
        }
    }
}
