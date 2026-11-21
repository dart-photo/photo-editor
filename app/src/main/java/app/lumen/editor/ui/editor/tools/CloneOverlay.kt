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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.CloneStroke
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.min

/** Brush points are collected in OUTPUT space and converted to source uv on release, like the mosaic brush. */
@Composable
fun CloneOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: CloneStroke, onBrush: (CloneStroke) -> Unit, modifier: Modifier) {
    val currentState by rememberUpdatedState(state)
    val currentBrush by rememberUpdatedState(brush)
    val currentOnBrush by rememberUpdatedState(onBrush)
    // Normalised output-space points of the stroke being dragged.
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }

    fun box(w: Float, h: Float) = previewBox(w, h, preview.width, preview.height, currentState.crop, fullCanvas = false)

    val gestures = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val b = box(size.width.toFloat(), size.height.toFloat())
            if (b.width <= 0f || b.height <= 0f) return@awaitEachGesture
            val crop = currentState.crop
            fun nx(px: Float) = (px - b.left) / b.width
            fun ny(py: Float) = (py - b.top) / b.height
            fun toSrc(o: Offset) = Geometry.outputToSource(o.x, o.y, preview.width, preview.height, crop)
            val brushNow = currentBrush

            val needsSource = cloneNeedsSource(brushNow.mode)
            if (needsSource && brushNow.points.size < 2) {
                // Pick-source mode: a tap sets the source point; drags are ignored.
                var cancelled = false
                var last = down.position
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size >= 2) { cancelled = true; break }
                    event.changes.firstOrNull()?.let { last = it.position }
                } while (event.changes.any { it.pressed })
                val moved = (last - down.position).getDistance()
                val o = Offset(nx(down.position.x), ny(down.position.y))
                if (!cancelled && moved < viewConfiguration.touchSlop * 2 && o.x in 0f..1f && o.y in 0f..1f) {
                    val (sx, sy) = toSrc(o)
                    if (sx.isFinite() && sy.isFinite()) currentOnBrush(brushNow.copy(points = listOf(sx.coerceIn(0f, 1f), sy.coerceIn(0f, 1f))))
                }
                return@awaitEachGesture
            }

            val pts = ArrayList<Offset>()
            pts.add(Offset(nx(down.position.x), ny(down.position.y)))
            live = pts.toList()
            var cancelled = false
            do {
                val event = awaitPointerEvent()
                // A second finger means pinch/pan intent, not painting.
                if (event.changes.size >= 2) { cancelled = true; break }
                for (c in event.changes) {
                    pts.add(Offset(nx(c.position.x), ny(c.position.y)))
                    c.consume()
                }
                live = pts.toList()
            } while (event.changes.any { it.pressed })
            live = emptyList()
            if (cancelled || pts.isEmpty()) return@awaitEachGesture
            val srcPts = ArrayList<Float>(pts.size * 2)
            for (o in pts) {
                val (sx, sy) = toSrc(o)
                if (sx.isFinite() && sy.isFinite()) { srcPts.add(sx); srcPts.add(sy) }
            }
            if (srcPts.size < 2) return@awaitEachGesture
            // Offset is fixed for the whole stroke: source point minus where the stroke began.
            // The concealer has no source: it samples the surroundings.
            val stroke = if (needsSource) brushNow.copy(
                dx = brushNow.points[0] - srcPts[0],
                dy = brushNow.points[1] - srcPts[1],
                points = srcPts,
            ) else brushNow.copy(dx = 0f, dy = 0f, points = srcPts)
            vm.applyStep { it.copy(clone = it.clone.copy(strokes = it.clone.strokes + stroke)) }
        }
    }

    Canvas(modifier.then(gestures)) {
        val b = box(size.width, size.height)
        if (b.width <= 0f || b.height <= 0f) return@Canvas
        val crop = currentState.crop
        val (outW, outH) = Geometry.outputSize(preview.width, preview.height, crop)
        // Brush width is a fraction of the source short side; scale it to screen pixels.
        val diameter = currentBrush.width * min(preview.width, preview.height) * (b.width / outW.coerceAtLeast(1))
        val r = diameter / 2f
        val line = 2.dp.toPx()
        val src = if (cloneNeedsSource(currentBrush.mode)) currentBrush.points else emptyList()
        var srcScreen: Offset? = null
        var srcOut: Offset? = null
        if (src.size >= 2) {
            val (ox, oy) = Geometry.sourceToOutput(src[0], src[1], preview.width, preview.height, crop)
            srcOut = Offset(ox, oy)
            srcScreen = Offset(b.left + ox * b.width, b.top + oy * b.height)
        }
        val l = live
        if (l.isNotEmpty()) {
            // Translucent footprint, since the patched pixels only appear after release.
            for (p in l) {
                drawCircle(Color.White.copy(alpha = 0.18f), r, Offset(b.left + p.x * b.width, b.top + p.y * b.height))
            }
            val first = l.first()
            val tip = l.last()
            if (srcOut != null) {
                // Source ring follows the finger at the fixed offset.
                val c = Offset(b.left + (srcOut.x + tip.x - first.x) * b.width, b.top + (srcOut.y + tip.y - first.y) * b.height)
                drawCircle(app.lumen.editor.ui.theme.Brand.Overlay, r, c, style = DrawStroke(line, cap = StrokeCap.Round))
            }
            drawCircle(Color.White, r, Offset(b.left + tip.x * b.width, b.top + tip.y * b.height), style = DrawStroke(line))
        } else if (srcScreen != null) {
            // The source marker: ring plus a plus sign.
            val c = srcScreen
            val accent = app.lumen.editor.ui.theme.Brand.Overlay
            drawCircle(accent, r.coerceAtLeast(8.dp.toPx()), c, style = DrawStroke(line))
            drawLine(accent, Offset(c.x - 6.dp.toPx(), c.y), Offset(c.x + 6.dp.toPx(), c.y), line)
            drawLine(accent, Offset(c.x, c.y - 6.dp.toPx()), Offset(c.x, c.y + 6.dp.toPx()), line)
        }
    }
}
