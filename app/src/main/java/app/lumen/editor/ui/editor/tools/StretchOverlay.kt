package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox

private val LINE_COLOR = app.lumen.editor.ui.theme.Brand.Overlay
private const val MIN_GAP = 0.02f
private const val GRAB_RADIUS_PX = 56f

/** Two draggable horizontal lines marking the band to stretch. */
@Composable
fun StretchOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            val crop0 = currentState.crop
            val (top0, bottom0, _) = Geometry.stretchBand(crop0)
            val topY = b.top + Geometry.stretchY(top0, crop0) * b.height
            val bottomY = b.top + Geometry.stretchY(bottom0, crop0) * b.height
            val dTop = kotlin.math.abs(down.position.y - topY)
            val dBottom = kotlin.math.abs(down.position.y - bottomY)
            if (minOf(dTop, dBottom) > GRAB_RADIUS_PX) return@awaitEachGesture
            val dragTop = dTop <= dBottom
            down.consume()
            var changed = false
            do {
                val event = awaitPointerEvent()
                // A second finger is a pinch-zoom of the view: drop the half-done drag.
                if (event.changes.count { it.pressed } >= 2) { if (changed) vm.revert(); changed = false; break }
                val change = event.changes[0]
                if (change.pressed) {
                    // Back to unstretched output coordinates: the band is defined on the cropped, unstretched image.
                    val crop = currentState.crop
                    val oy = Geometry.unstretchY(((change.position.y - b.top) / b.height).coerceIn(0f, 1f), crop)
                    val (t, bt, _) = Geometry.stretchBand(crop)
                    if (oy.isFinite()) {
                        if (dragTop) {
                            val v = oy.coerceIn(0f, bt - MIN_GAP)
                            vm.update { it.copy(crop = it.crop.copy(stretchTop = v, stretchBottom = bt)) }
                        } else {
                            val v = oy.coerceIn(t + MIN_GAP, 1f)
                            vm.update { it.copy(crop = it.crop.copy(stretchTop = t, stretchBottom = v)) }
                        }
                        changed = true
                    }
                    change.consume()
                }
            } while (event.changes.any { it.pressed })
            if (changed) vm.commit()
        }
    }

    Canvas(modifier.then(gestures)) {
        val b = box(size.width, size.height)
        val crop = currentState.crop
        val (top, bottom, _) = Geometry.stretchBand(crop)
        val y1 = b.top + Geometry.stretchY(top, crop) * b.height
        val y2 = b.top + Geometry.stretchY(bottom, crop) * b.height
        if (!y1.isFinite() || !y2.isFinite()) return@Canvas
        drawRect(LINE_COLOR.copy(alpha = 0.15f), Offset(b.left, y1), Size(b.width, y2 - y1))
        for (y in listOf(y1, y2)) {
            drawLine(LINE_COLOR, Offset(b.left, y), Offset(b.left + b.width, y), strokeWidth = 4f)
            drawCircle(LINE_COLOR, radius = 10f, center = Offset(b.left + b.width / 2f, y))
        }
    }
}
