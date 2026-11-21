package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import app.lumen.editor.engine.LayerMath
import app.lumen.editor.engine.LayerRenderer
import app.lumen.editor.engine.MagnifierMath
import app.lumen.editor.model.MagnifierLayer
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Layer
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.abs

@Composable
fun LayerOverlay(
    state: EditState,
    vm: EditorViewModel,
    preview: Bitmap,
    interactive: Boolean,
    /** True when the host already shows these layers composited onto the image. */
    hideLayers: Boolean = false,
    /** Rendered output under the layers, for magnifiers (null = they show an empty lens). */
    photo: Bitmap? = null,
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier,
) {
    if (state.layers.isEmpty()) return
    val currentState by rememberUpdatedState(state)
    val currentSelected by rememberUpdatedState(selected)
    val currentSelect by rememberUpdatedState(onSelect)
    val slop = LocalViewConfiguration.current.touchSlop

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    val gestures = if (!interactive) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            val layers = currentState.layers
            val hit = LayerMath.hitTest(
                layers, (down.position.x - b.left) / b.width, (down.position.y - b.top) / b.height, b.width / b.height,
            ) { LayerRenderer.measure(it, b.width, b.height) { p -> vm.layerBitmap(p) } }
            // A magnifier's small source ring moves its source, unless the touch is on a lens itself (13 D4).
            val nx = (down.position.x - b.left) / b.width
            val ny = (down.position.y - b.top) / b.height
            val hitLayer = layers.firstOrNull { it.id == hit }
            val source = if (hitLayer is MagnifierLayer) null else layers.lastOrNull { it is MagnifierLayer && MagnifierMath.hitSource(it, nx, ny, b.width / b.height) } as MagnifierLayer?
            if (source != null) currentSelect(source.id) else if (hit != null) currentSelect(hit)
            var target = source?.id ?: hit
            var start: Layer? = source ?: hitLayer
            // Accumulated from gesture start so snapping never traps small rotations.
            var accZoom = 1f
            var accRot = 0f
            var accPan = Offset.Zero
            var moved = false
            do {
                val event = awaitPointerEvent()
                if (event.changes.any { it.isConsumed }) break
                if (event.changes.size >= 2 && target == null) {
                    // A pinch anywhere acts on the already selected layer.
                    target = currentSelected
                    start = layers.firstOrNull { it.id == target }
                }
                accZoom *= event.calculateZoom()
                accRot += event.calculateRotation()
                accPan += event.calculatePan()
                if (!moved && (accPan.getDistance() > slop || abs(accRot) > 2f || abs(accZoom - 1f) > 0.05f)) moved = true
                val s = start
                if (moved && s != null) {
                    val l = if (source != null && s is MagnifierLayer) {
                        MagnifierMath.moveSource(s, accPan.x / b.width, accPan.y / b.height)
                    } else {
                        LayerMath.transform(LayerMath.move(s, accPan.x / b.width, accPan.y / b.height), accZoom, accRot)
                    }
                    vm.update { it.copy(layers = LayerMath.replace(it.layers, l)) }
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
            if (moved) vm.commit() else if (hit == null && source == null) currentSelect(null)
        }
    }

    Canvas(modifier.then(gestures)) {
        val b = box(size.width, size.height)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            val saved = n.save()
            n.translate(b.left, b.top)
            n.clipRect(0f, 0f, b.width, b.height)
            if (!hideLayers) LayerRenderer.draw(n, b.width, b.height, state.layers, vm.subjectMatte, photo) { vm.layerBitmap(it) }
            n.restoreToCount(saved)
        }
        val sel = if (interactive) state.layers.firstOrNull { it.id == selected } else null
        if (sel != null) {
            val e = LayerRenderer.measure(sel, b.width, b.height) { vm.layerBitmap(it) }
            val center = Offset(b.left + sel.cx * b.width, b.top + sel.cy * b.height)
            val half = Size(e.hw * b.width, e.hh * b.height)
            rotate(sel.rotation, center) {
                val topLeft = Offset(center.x - half.width, center.y - half.height)
                val frame = Size(half.width * 2, half.height * 2)
                drawRect(Color.Black, topLeft, frame, style = Stroke(2.5f))
                drawRect(Color.White, topLeft, frame, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
            }
        }
    }
}
