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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.R
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.min

private val REMOVE_TINT = Color(0xFFE53935).copy(alpha = 0.5f)

/**
 * Drags add strokes (stored in source uv) to the screen's pending list; a long press without moving shows the original via
 * [onCompare]. In [tapMode] a tap selects the object under it with MobileSAM ([subtract]: removes from the selection).
 */
@Composable
fun RemoveOverlay(
    state: EditState,
    vm: EditorViewModel,
    preview: Bitmap,
    brush: Stroke,
    strokes: List<Stroke>,
    onStrokes: (List<Stroke>) -> Unit,
    onCompare: (Boolean) -> Unit,
    tapMode: Boolean,
    subtract: Boolean,
    modifier: Modifier,
) {
    val current by rememberUpdatedState(state)
    val brushNow by rememberUpdatedState(brush)
    val strokesNow by rememberUpdatedState(strokes)
    val tapNow by rememberUpdatedState(tapMode)
    val subtractNow by rememberUpdatedState(subtract)
    val selection = vm.removalSelection
    // Tinted copy of the selection at mask resolution, rebuilt only when the mask changes.
    val tint = remember(selection) { selection?.let { selectionBitmap(it) } }
    val srcW = preview.width
    val srcH = preview.height
    // Stroke being dragged, in OUTPUT space; converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }
    val desc = stringResource(R.string.rm_overlay_desc)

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
                    // Hold still = compare; moving (or lifting) before the timeout falls through to painting.
                    val held = awaitLongPressOrCancellation(down.id)
                    if (held != null) {
                        held.consume()
                        onCompare(true)
                        try {
                            do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                        } finally {
                            onCompare(false)
                        }
                        return@awaitEachGesture
                    }
                    if (tapNow) {
                        // A lift within touch slop is a tap; anything else in tap mode does nothing.
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop && !vm.removalBusy) {
                            val (u, v) = Geometry.outputToSource(nx(up.position.x), ny(up.position.y), srcW, srcH, current.crop)
                            if (u in 0f..1f && v in 0f..1f) vm.removalTap(u, v, keep = !subtractNow)
                        }
                        while (currentEvent.changes.any { it.pressed }) awaitPointerEvent()
                        return@awaitEachGesture
                    }
                    if (vm.removalBusy) return@awaitEachGesture
                    val zoom = BrushInput.currentZoom()
                    val minDist = BrushInput.minDist(zoom)
                    val base = BrushInput.zoomAdjusted(brushNow, zoom).copy(brush = "solid")
                    val pts = ArrayList<Float>(256)
                    StrokeMath.appendTo(pts, nx(down.position.x), ny(down.position.y), minDist)
                    val now = currentEvent.changes.firstOrNull { it.id == down.id }
                    var lastX = nx(down.position.x)
                    var lastY = ny(down.position.y)
                    if (now != null) {
                        BrushInput.appendChange(pts, now, ::nx, ::ny, minDist)
                        lastX = nx(now.position.x)
                        lastY = ny(now.position.y)
                    }
                    live = base.copy(points = pts.toList())
                    var cancelled = false
                    var pressed = now?.pressed == true
                    while (pressed) {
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
                        pressed = event.changes.any { it.pressed }
                    }
                    if (!cancelled && pts.isNotEmpty()) {
                        BrushInput.appendEnd(pts, lastX, lastY)
                        val src = MosaicMask.toSource(StrokeMath.simplify(base.copy(points = pts.toList()), maxPoints = 2000), srcW, srcH, current.crop)
                        if (src.points.isNotEmpty()) onStrokes(strokesNow + src)
                    }
                    live = null
                }
            },
    ) {
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        fun toBoxFromSource(u: Float, v: Float): Offset {
            val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
            return Offset(box.left + ox * box.width, box.top + oy * box.height)
        }
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            if (tint != null) {
                // Four source corners → their screen positions: exact for crop, rotation, flip and perspective.
                val corners = listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f).map { (u, v) -> toBoxFromSource(u, v) }
                val src = floatArrayOf(0f, 0f, tint.width.toFloat(), 0f, tint.width.toFloat(), tint.height.toFloat(), 0f, tint.height.toFloat())
                val dst = FloatArray(8).also { d -> corners.forEachIndexed { i, c -> d[i * 2] = c.x; d[i * 2 + 1] = c.y } }
                val m = android.graphics.Matrix().apply { setPolyToPoly(src, 0, dst, 0, 4) }
                drawIntoCanvas { it.nativeCanvas.drawBitmap(tint, m, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
            }
        }
        // Tap prompts: green keep / red subtract, white ring for contrast on any photo.
        val pts = vm.removalPoints
        var i = 0
        while (i + 2 < pts.size) {
            val c = toBoxFromSource(pts[i], pts[i + 1])
            drawCircle(Color.White, 9.dp.toPx(), c)
            drawCircle(if (pts[i + 2] > 0.5f) Color(0xFF43A047) else Color(0xFFE53935), 6.dp.toPx(), c)
            i += 3
        }
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            fun drawOne(points: List<Float>, width: Float, toBox: (Float, Float) -> Offset, ring: Boolean) {
                if (points.size < 2) return
                val dia = width * min(box.width, box.height)
                val path = Path()
                var i = 0
                while (i + 1 < points.size) {
                    val p = toBox(points[i], points[i + 1])
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    i += 2
                }
                // A one-point stroke is a dot: nudge so the round cap shows.
                if (points.size == 2) path.relativeLineTo(0.01f, 0f)
                drawPath(path, REMOVE_TINT, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (ring) drawCircle(Color.White, dia / 2f, toBox(points[points.size - 2], points[points.size - 1]), style = DrawStroke(width = 2f))
            }
            for (st in strokes) {
                drawOne(st.points, st.width, { u, v ->
                    val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
                    Offset(box.left + ox * box.width, box.top + oy * box.height)
                }, false)
            }
            live?.let { l -> drawOne(l.points, l.width, { x, y -> Offset(box.left + x * box.width, box.top + y * box.height) }, true) }
        }
    }
}

/** The selection as a red, half-transparent bitmap at mask resolution (alpha follows the mask, so soft edges stay soft). */
private fun selectionBitmap(mask: app.lumen.editor.engine.ai.Mask): Bitmap {
    val px = IntArray(mask.alpha.size) { i -> (((mask.alpha[i].toInt() and 255) * 0.5f).toInt() shl 24) or 0xE53935 }
    return Bitmap.createBitmap(px, mask.width, mask.height, Bitmap.Config.ARGB_8888)
}
