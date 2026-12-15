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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.R
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.min

private val ADD_TINT = app.lumen.editor.ui.theme.Brand.Overlay.copy(alpha = 0.45f)
private val REMOVE_TINT = Color(0xFFE53935).copy(alpha = 0.45f)

/**
 * Sky brush: drags add a stroke (SOURCE uv) to the sky mask — "solid" adds sky, "eraser" removes it — one step per
 * stroke; holding still shows the original via [onCompare]. Only active while a sky replacement is on.
 */
@Composable
fun SkyOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, onCompare: (Boolean) -> Unit, modifier: Modifier) {
    if (!state.sky.active) return
    val current by rememberUpdatedState(state)
    val brushNow by rememberUpdatedState(brush)
    val srcW = preview.width
    val srcH = preview.height
    var live by remember { mutableStateOf<Stroke?>(null) }
    val desc = stringResource(R.string.skyr_overlay_desc)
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
                    // Hold still for the long-press time = compare; moving past the touch slop or lifting first = paint.
                    // (awaitLongPressOrCancellation is not used: it does not give up on movement, so slow strokes
                    // turned into compare.)
                    val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var done = false
                        while (!done) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            done = c == null || !c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop
                        }
                        true
                    }
                    if (settled == null) {
                        currentEvent.changes.forEach { it.consume() }
                        onCompare(true)
                        try {
                            do { val event = awaitPointerEvent() } while (event.changes.any { it.pressed })
                        } finally {
                            onCompare(false)
                        }
                        return@awaitEachGesture
                    }
                    val base = brushNow.copy(brush = if (brushNow.brush == "eraser") "eraser" else "solid", points = emptyList())
                    var s = StrokeMath.append(base, nx(down.position.x), ny(down.position.y))
                    val now = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (now != null) s = StrokeMath.append(s, nx(now.position.x), ny(now.position.y))
                    live = s
                    var cancelled = false
                    var pressed = now?.pressed == true
                    while (pressed) {
                        val event = awaitPointerEvent()
                        // A second finger means pinch / pan, not painting.
                        if (event.changes.size >= 2) { cancelled = true; break }
                        for (c in event.changes) {
                            s = StrokeMath.append(s, nx(c.position.x), ny(c.position.y))
                            c.consume()
                        }
                        live = s
                        pressed = event.changes.any { it.pressed }
                    }
                    live = null
                    if (!cancelled && s.points.isNotEmpty()) {
                        val src = MosaicMask.toSource(StrokeMath.simplify(s), srcW, srcH, current.crop)
                        if (src.points.isNotEmpty()) vm.applyStep { st -> st.copy(sky = st.sky.copy(strokes = st.sky.strokes + src)) }
                    }
                }
            },
    ) {
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            live?.let { l ->
                if (l.points.size < 2) return@let
                val dia = l.width * min(box.width, box.height)
                val path = Path()
                var i = 0
                while (i + 1 < l.points.size) {
                    val p = Offset(box.left + l.points[i] * box.width, box.top + l.points[i + 1] * box.height)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    i += 2
                }
                if (l.points.size == 2) path.relativeLineTo(0.01f, 0f)
                drawPath(path, if (l.brush == "eraser") REMOVE_TINT else ADD_TINT, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
