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
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.hypot
import kotlin.math.min
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

private val MOLE_RING = app.lumen.editor.ui.theme.Brand.Overlay

/**
 * Touch layer of the makeup tool. Pen group: a drag draws one stroke (stored in source uv). Mole group with a mole
 * selected: a drag moves it. Eyedropper armed: a tap samples the photo. Otherwise it is the face overlay (pick / compare).
 */
@Composable
fun MakeupOverlay(
    state: EditState,
    vm: EditorViewModel,
    preview: Bitmap,
    ui: MakeupUi,
    onUi: (MakeupUi) -> Unit,
    selected: Int,
    onSelect: (Int) -> Unit,
    onCompare: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val faces = vm.faces
    val sel = selected.coerceIn(0, (faces?.size ?: 1) - 1).coerceAtLeast(0)
    val face = faces?.getOrNull(sel)
    val moles = faceMakeup(state.face.edits, sel).moles
    val moleIdx = ui.mole?.takeIf { it in moles.indices }
    val mode = overlayMode(ui.activeGroup(faces != null), ui.picking, face != null && !face.tooSmall, moleIdx != null)
    if (mode == OverlayMode.Faces) {
        FaceOverlay(state, vm, preview, selected, onSelect, onCompare, modifier)
        return
    }

    val current by rememberUpdatedState(state)
    val uiNow by rememberUpdatedState(ui)
    val onUiNow by rememberUpdatedState(onUi)
    val modeNow by rememberUpdatedState(mode)
    val faceNow by rememberUpdatedState(face)
    val selNow by rememberUpdatedState(sel)
    val moleNow by rememberUpdatedState(moleIdx)
    val srcW = preview.width
    val srcH = preview.height
    val density = LocalDensity.current
    val tapSlop = with(density) { 24.dp.toPx() }
    val markerRadius = with(density) { 10.dp.toPx() }
    // Stroke being dragged, as a Stroke in OUTPUT space (only the points are used); converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }

    val desc = stringResource(
        when (mode) {
            OverlayMode.Pick -> R.string.tb_makeup_overlay_pick
            OverlayMode.Pen -> R.string.tb_makeup_overlay_pen
            else -> R.string.tb_makeup_overlay_mole
        },
    )

    Canvas(
        modifier = modifier
            .semantics { contentDescription = desc }
            .pointerInput(srcW, srcH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = previewBox(size.width.toFloat(), size.height.toFloat(), srcW, srcH, current.crop, false)
                    if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
                    fun nx(px: Float) = (px - box.left) / box.width
                    fun ny(py: Float) = (py - box.top) / box.height
                    val crop = current.crop

                    when (modeNow) {
                        OverlayMode.Pick -> {
                            // Tap only: a drag or a pinch is not a pick.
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
                            val ox = nx(down.position.x)
                            val oy = ny(down.position.y)
                            if (ox !in 0f..1f || oy !in 0f..1f) return@awaitEachGesture
                            val (u, v) = Geometry.outputToSource(ox, oy, srcW, srcH, crop)
                            val argb = sample(preview, u, v) ?: return@awaitEachGesture
                            val picked = argb.toLong() and 0xFFFFFFFFL
                            val u0 = uiNow
                            if (u0.group == MakeupGroup.Pen) {
                                onUiNow(u0.copy(pen = u0.pen.copy(color = picked), picking = false))
                            } else {
                                val idx = selNow
                                vm.applyStep { s ->
                                    s.copy(face = s.face.copy(edits = withEdit(s.face.edits, idx) { e ->
                                        e.copy(makeup = pickColor(e.makeup, u0.group, u0.slot, picked))
                                    }))
                                }
                                onUiNow(u0.copy(picking = false))
                            }
                        }

                        OverlayMode.Pen -> {
                            val pen = uiNow.pen
                            var s = StrokeMath.append(Stroke(), nx(down.position.x), ny(down.position.y))
                            live = s
                            var cancelled = false
                            do {
                                val event = awaitPointerEvent()
                                // A second finger means pinch intent, not drawing.
                                if (event.changes.size >= 2) { cancelled = true; break }
                                for (c in event.changes) {
                                    s = StrokeMath.append(s, nx(c.position.x), ny(c.position.y))
                                    c.consume()
                                }
                                live = s
                            } while (event.changes.any { it.pressed })
                            live = null
                            if (!cancelled && s.points.isNotEmpty()) {
                                val pts = ArrayList<Float>(s.points.size)
                                val simple = StrokeMath.simplify(s)
                                var i = 0
                                while (i + 1 < simple.points.size) {
                                    val (u, v) = Geometry.outputToSource(simple.points[i], simple.points[i + 1], srcW, srcH, crop)
                                    if (u.isFinite() && v.isFinite()) { pts.add(u); pts.add(v) }
                                    i += 2
                                }
                                if (pts.isNotEmpty()) {
                                    val stroke = pen.copy(points = pts)
                                    vm.applyStep { st -> st.copy(makeup = st.makeup.copy(strokes = st.makeup.strokes + stroke)) }
                                }
                            }
                        }

                        OverlayMode.Mole -> {
                            val f = faceNow ?: return@awaitEachGesture
                            val idx = moleNow ?: return@awaitEachGesture
                            val frame = FaceFrame(f, srcW.toFloat() / srcH)
                            var moved = false
                            fun moveTo(px: Float, py: Float) {
                                val (u, v) = Geometry.outputToSource(nx(px), ny(py), srcW, srcH, crop)
                                val (fx, fy) = frame.fromUv(u, v)
                                val face = selNow
                                vm.update { st ->
                                    st.copy(face = st.face.copy(edits = withEdit(st.face.edits, face) { e ->
                                        e.copy(makeup = moveMole(e.makeup, idx, fx, fy))
                                    }))
                                }
                                moved = true
                            }
                            moveTo(down.position.x, down.position.y)
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.size >= 2) break
                                for (c in event.changes) {
                                    moveTo(c.position.x, c.position.y)
                                    c.consume()
                                }
                            } while (event.changes.any { it.pressed })
                            // One undo step per drag.
                            if (moved) vm.commit()
                        }

                        OverlayMode.Faces -> Unit
                    }
                }
            },
    ) {
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            if (mode == OverlayMode.Mole) {
                val f = face ?: return@clipRect
                val frame = FaceFrame(f, srcW.toFloat() / srcH)
                moles.forEachIndexed { i, m ->
                    val (u, v) = frame.toUv(m.x, m.y)
                    val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
                    val at = Offset(box.left + ox * box.width, box.top + oy * box.height)
                    val r = if (i == moleIdx) markerRadius * 1.4f else markerRadius
                    drawCircle(Color.Black, r + 2f, at, style = DrawStroke(width = 2f))
                    drawCircle(if (i == moleIdx) MOLE_RING else Color.White, r, at, style = DrawStroke(width = 3f))
                }
                return@clipRect
            }
            val l = live ?: return@clipRect
            if (mode != OverlayMode.Pen || l.points.isEmpty()) return@clipRect
            val pen = ui.pen
            val outW = Geometry.outputSize(srcW, srcH, state.crop).first
            // Stroke width is a fraction of the source short side; scale it to screen pixels.
            val dia = (pen.width * min(srcW, srcH) * box.width / outW).coerceAtLeast(2f)
            val tint = if (pen.pen == "eraser") Color.White.copy(alpha = 0.35f) else Color(pen.color.toInt()).copy(alpha = (pen.opacity * 0.8f).coerceIn(0.15f, 0.9f))
            val tip = Offset(box.left + l.points[l.points.size - 2] * box.width, box.top + l.points[l.points.size - 1] * box.height)
            if (l.points.size >= 4) {
                val path = Path()
                var i = 0
                while (i + 1 < l.points.size) {
                    val px = box.left + l.points[i] * box.width
                    val py = box.top + l.points[i + 1] * box.height
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    i += 2
                }
                drawPath(path, tint, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                drawCircle(tint, dia / 2f, tip)
            }
            drawCircle(Color.White, dia / 2f, tip, style = DrawStroke(width = 2f))
        }
    }
}

/** Average colour of the 5x5 pixels around source uv (u, v); null when the bitmap is gone. */
private fun sample(bitmap: Bitmap, u: Float, v: Float): Int? {
    if (bitmap.isRecycled || !u.isFinite() || !v.isFinite()) return null
    val x = (u * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
    val y = (v * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
    val r = 2
    val left = (x - r).coerceAtLeast(0)
    val top = (y - r).coerceAtLeast(0)
    val w = (x + r).coerceAtMost(bitmap.width - 1) - left + 1
    val h = (y + r).coerceAtMost(bitmap.height - 1) - top + 1
    val px = IntArray(w * h)
    bitmap.getPixels(px, 0, w, left, top, w, h)
    return averageColor(px, w, h, x - left, y - top, r)
}
