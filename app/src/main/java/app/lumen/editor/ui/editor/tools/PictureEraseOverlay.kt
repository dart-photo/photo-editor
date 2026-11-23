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
import app.lumen.editor.engine.LayerMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox

/**
 * Cut-out "Tẩy": finger strokes erase parts of the pasted picture [layerId] (ImageLayer.erase, in the picture's own
 * frame, so they follow it when it is moved or resized later). [width] is the brush as a fraction of the preview's
 * short side; each stroke is one undo step. The ring shows the brush under the finger.
 */
@Composable
fun PictureEraseOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, layerId: String?, width: Float, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val target by rememberUpdatedState(layerId)
    val brush by rememberUpdatedState(width)
    var finger by remember { mutableStateOf<Offset?>(null) }

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, current.crop, fullCanvas = false)

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val layer = current.layers.firstOrNull { it.id == target } as? ImageLayer ?: return@awaitEachGesture
            val bmp = vm.layerBitmap(layer.source) ?: return@awaitEachGesture
            val b = box(size.width.toFloat(), size.height.toFloat())
            val aspect = bmp.width.toFloat() / bmp.height
            // Brush width in the picture's frame: screen px → fraction of the picture's drawn width.
            val strokeWidth = brush * minOf(b.width, b.height) / (layer.scale * b.width)
            val points = ArrayList<Float>()
            fun add(p: Offset) {
                val (u, v) = LayerMath.toImage(layer, aspect, b.width, b.height, (p.x - b.left) / b.width, (p.y - b.top) / b.height)
                points += u; points += v
                finger = p
                val st = Stroke(brush = "eraser", width = strokeWidth, points = points.toList())
                vm.update { s -> s.copy(layers = LayerMath.replace(s.layers, layer.copy(erase = layer.erase + st))) }
            }
            add(down.position)
            down.consume()
            var cancelled = false
            do {
                val event = awaitPointerEvent()
                // A second finger is a pinch-zoom of the view: drop the stroke.
                if (event.changes.count { it.pressed } >= 2) { cancelled = true; break }
                event.changes.forEach { ch ->
                    if (ch.pressed) { add(ch.position); ch.consume() }
                }
            } while (event.changes.any { it.pressed })
            finger = null
            if (cancelled) vm.revert() else vm.commit()
        }
    }

    Canvas(modifier.then(gestures)) {
        val p = finger ?: return@Canvas
        // Same scale as the stroke (the photo's box), so the ring matches what is erased at any zoom.
        val b = box(size.width, size.height)
        val r = brush * minOf(b.width, b.height) / 2f
        drawCircle(Color.Black, r, p, style = DrawStroke(3f))
        drawCircle(Color.White, r, p, style = DrawStroke(1.5f))
    }
}
