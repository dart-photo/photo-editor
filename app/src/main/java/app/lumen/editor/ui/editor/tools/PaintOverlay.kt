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
import kotlin.random.Random

@Composable
fun PaintOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)
    val currentBrush by rememberUpdatedState(brush)
    // Stroke being dragged; only committed to the layer list on release.
    var live by remember { mutableStateOf<Stroke?>(null) }

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            fun nx(px: Float) = (px - b.left) / b.width
            fun ny(py: Float) = (py - b.top) / b.height
            // A fresh seed per stroke, stored in it, so the pattern brush redraws the same stamps later.
            val start = currentBrush.copy(points = emptyList(), seed = if (currentBrush.brush == "pattern") Random.nextInt() else 0)
            var s = StrokeMath.append(start, nx(down.position.x), ny(down.position.y))
            live = s
            var cancelled = false
            do {
                val event = awaitPointerEvent()
                // A second finger means pinch/pan intent, not drawing.
                if (event.changes.size >= 2) { cancelled = true; break }
                for (c in event.changes) {
                    s = StrokeMath.append(s, nx(c.position.x), ny(c.position.y))
                    c.consume()
                }
                live = s
            } while (event.changes.any { it.pressed })
            live = null
            if (!cancelled && s.points.isNotEmpty()) {
                val done = StrokeMath.simplify(s)
                vm.applyStep { it.copy(layers = StrokeMath.addStroke(it.layers, done) { UUID.randomUUID().toString() }) }
            }
        }
    }

    Canvas(modifier.then(gestures)) {
        val l = live ?: return@Canvas
        val b = box(size.width, size.height)
        // Eraser cannot be previewed on top of the photo, so show where it will wipe instead.
        val shown = if (l.brush == "eraser") l.copy(brush = "solid", color = 0xFFFFFFFF, opacity = 0.5f) else l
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
