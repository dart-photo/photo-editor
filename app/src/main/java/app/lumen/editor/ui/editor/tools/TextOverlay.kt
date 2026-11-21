package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.R
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ai.OcrMath
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox

/** Index of the line under source uv ([u], [v]); the smallest when several overlap. Null when none. */
fun textLineAt(lines: List<OcrMath.TextLine>?, u: Float, v: Float): Int? =
    lines?.withIndex()
        ?.filter { (_, l) -> u in l.left..l.right && v in l.top..l.bottom }
        ?.minByOrNull { (_, l) -> (l.right - l.left) * (l.bottom - l.top) }
        ?.index

private val LINE_COLOR = Color(0xFF29B6F6)

/** "Sửa chữ": the found lines as blue boxes; a tap picks one, holding the photo compares with the original. */
@Composable
fun TextOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, onCompare: (Boolean) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val desc = stringResource(R.string.tx_overlay_desc)
    val srcW = preview.width
    val srcH = preview.height
    val lines = vm.textLines
    Canvas(
        modifier = modifier
            .semantics { contentDescription = desc }
            .pointerInput(srcW, srcH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = previewBox(size.width.toFloat(), size.height.toFloat(), srcW, srcH, current.crop, false)
                    if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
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
                    val up = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (up != null && !up.pressed && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop && !vm.repairBusy) {
                        val (u, v) = Geometry.outputToSource((up.position.x - box.left) / box.width, (up.position.y - box.top) / box.height, srcW, srcH, current.crop)
                        textLineAt(vm.textLines, u, v)?.let(vm::pickTextLine)
                    }
                    while (currentEvent.changes.any { it.pressed }) awaitPointerEvent()
                }
            },
    ) {
        if (lines.isNullOrEmpty()) return@Canvas
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        fun at(u: Float, v: Float): Offset {
            val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
            return Offset(box.left + ox * box.width, box.top + oy * box.height)
        }
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            for (l in lines) {
                // Four corners through the crop, so rotation and perspective are followed.
                val path = Path().apply {
                    val a = at(l.left, l.top); moveTo(a.x, a.y)
                    val b = at(l.right, l.top); lineTo(b.x, b.y)
                    val c = at(l.right, l.bottom); lineTo(c.x, c.y)
                    val d = at(l.left, l.bottom); lineTo(d.x, d.y)
                    close()
                }
                drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(width = 5f))
                drawPath(path, LINE_COLOR, style = Stroke(width = 2.5f))
            }
        }
    }
}
