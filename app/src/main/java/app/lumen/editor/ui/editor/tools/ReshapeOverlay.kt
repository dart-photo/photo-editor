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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.WarpField
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Reshape
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox

private const val MAX_RESHAPES = 5
private const val OUTLINE_STEPS = 64
private val SELECTED_COLOR = app.lumen.editor.ui.theme.Brand.Overlay

@Composable
fun ReshapeOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, selected: Int?, onSelect: (Int?) -> Unit, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val aspect = preview.width.toFloat() / preview.height.coerceAtLeast(1)

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    fun edit(index: Int, f: (Reshape) -> Reshape) = vm.update { st ->
        st.copy(warp = st.warp.copy(reshapes = st.warp.reshapes.mapIndexed { i, r -> if (i == index) f(r) else r }))
    }

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            fun toSrc(o: Offset): Offset {
                val (x, y) = Geometry.outputToSource((o.x - b.left) / b.width, (o.y - b.top) / b.height, preview.width, preview.height, currentState.crop)
                return Offset(x, y)
            }
            val list = currentState.warp.reshapes
            val sel = currentSelected?.takeIf { it in list.indices }
            val start = toSrc(down.position)
            // Dragging only moves the selected region when the finger lands inside it.
            val dragging = sel != null && WarpField.ellipseValue(list[sel], start.x, start.y, aspect) <= 1f
            var prev = start
            var prevDist = 0f
            var moved = false
            var changed = false
            var multi = false
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                val cur = toSrc(event.changes[0].position)
                if (event.changes.size >= 2) {
                    multi = true
                    if (sel != null && pressed.size >= 2) {
                        val dist = (pressed[0].position - pressed[1].position).getDistance()
                        if (prevDist > 0f && dist > 0f) {
                            val k = dist / prevDist
                            edit(sel) { it.copy(rx = (it.rx * k).coerceIn(0.03f, 0.5f), ry = (it.ry * k).coerceIn(0.03f, 0.5f)) }
                            changed = true
                        }
                        prevDist = dist
                        event.changes.forEach { it.consume() }
                    }
                } else {
                    prevDist = 0f
                    if (!moved && (event.changes[0].position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved && dragging) {
                        val dx = cur.x - prev.x
                        val dy = cur.y - prev.y
                        if (dx.isFinite() && dy.isFinite()) {
                            edit(sel) { it.copy(cx = (it.cx + dx).coerceIn(0f, 1f), cy = (it.cy + dy).coerceIn(0f, 1f)) }
                            changed = true
                        }
                        event.changes.forEach { it.consume() }
                    }
                }
                prev = cur
            } while (event.changes.any { it.pressed })

            if (changed) {
                vm.commit()
                return@awaitEachGesture
            }
            if (moved || multi) return@awaitEachGesture
            // A plain tap: pick the region under the finger, otherwise add a new one.
            val hit = list.indices.filter { WarpField.ellipseValue(list[it], start.x, start.y, aspect) <= 1f }
                .minByOrNull { WarpField.ellipseValue(list[it], start.x, start.y, aspect) }
            when {
                hit != null -> currentOnSelect(hit)
                list.size < MAX_RESHAPES && start.x in 0f..1f && start.y in 0f..1f -> {
                    vm.applyStep { it.copy(warp = it.warp.copy(reshapes = it.warp.reshapes + Reshape(cx = start.x, cy = start.y))) }
                    currentOnSelect(list.size)
                }
                else -> currentOnSelect(null)
            }
        }
    }

    Canvas(modifier.then(gestures)) {
        val b = box(size.width, size.height)
        val st = currentState
        // Regions can reach past the photo; keep their outlines on it.
        clipRect(b.left, b.top, b.left + b.width, b.top + b.height) { st.warp.reshapes.forEachIndexed { i, r ->
            val isSel = i == currentSelected
            val path = Path()
            for (k in 0..OUTLINE_STEPS) {
                val (u, v) = WarpField.ellipsePoint(r, (k % OUTLINE_STEPS) * (2f * Math.PI.toFloat() / OUTLINE_STEPS), aspect)
                val (ox, oy) = Geometry.sourceToOutput(u, v, preview.width, preview.height, st.crop)
                if (!ox.isFinite() || !oy.isFinite()) continue
                val x = b.left + ox * b.width
                val y = b.top + oy * b.height
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, if (isSel) SELECTED_COLOR else Color.White.copy(alpha = 0.8f), style = DrawStroke(width = if (isSel) 4f else 2f))
            if (isSel) {
                val (cx, cy) = Geometry.sourceToOutput(r.cx, r.cy, preview.width, preview.height, st.crop)
                if (cx.isFinite() && cy.isFinite()) drawCircle(SELECTED_COLOR, radius = 6f, center = Offset(b.left + cx * b.width, b.top + cy * b.height))
            }
        } }
    }
}
