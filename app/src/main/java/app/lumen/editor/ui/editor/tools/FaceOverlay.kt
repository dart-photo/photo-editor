package app.lumen.editor.ui.editor.tools

import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.hypot

private val SELECTED_COLOR = app.lumen.editor.ui.theme.Brand.Overlay

/** Face boxes (tap to pick a face) and press-and-hold to compare via [onCompare]. */
@Composable
fun FaceOverlay(
    state: EditState,
    vm: EditorViewModel,
    preview: Bitmap,
    selected: Int,
    onSelect: (Int) -> Unit,
    onCompare: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val current by rememberUpdatedState(state)
    val facesNow by rememberUpdatedState(vm.faces ?: emptyList())
    val srcW = preview.width
    val srcH = preview.height
    val tapSlop = with(LocalDensity.current) { 24.dp.toPx() }
    val cornerPx = with(LocalDensity.current) { 8.dp.toPx() }
    val overlayDesc = stringResource(R.string.ta_face_desc_overlay)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = overlayDesc }
            .pointerInput(srcW, srcH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = previewBox(size.width.toFloat(), size.height.toFloat(), srcW, srcH, current.crop, false)
                    if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
                    val faces = facesNow
                    // Boxes are only drawn (and pickable) with two or more faces.
                    val hit = if (faces.size >= 2) {
                        val ox = (down.position.x - box.left) / box.width
                        val oy = (down.position.y - box.top) / box.height
                        val (u, v) = Geometry.outputToSource(ox, oy, srcW, srcH, current.crop)
                        faceAt(faces, u, v)
                    } else null

                    if (hit != null) {
                        // Tap on a box picks it; drags and pinches are not taps.
                        var travelled = 0f
                        var multi = false
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) multi = true
                            for (c in event.changes) {
                                travelled = maxOf(travelled, hypot(c.position.x - down.position.x, c.position.y - down.position.y))
                            }
                        } while (event.changes.any { it.pressed })
                        if (!multi && travelled <= tapSlop) onSelect(hit)
                        return@awaitEachGesture
                    }

                    // Elsewhere on the photo: holding shows the original.
                    val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    held.consume()
                    onCompare(true)
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        onCompare(false)
                    }
                }
            },
    ) {
        val faces = facesNow
        if (faces.size < 2) return@Canvas
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            faces.forEachIndexed { i, f ->
                // Rotation or flips move the corners around, so take the bounds of all four.
                val corners = listOf(f.left to f.top, f.right to f.top, f.right to f.bottom, f.left to f.bottom).map { (u, v) ->
                    val (ox, oy) = Geometry.sourceToOutput(u, v, srcW, srcH, state.crop)
                    Offset(box.left + ox * box.width, box.top + oy * box.height)
                }
                val l = corners.minOf { it.x }
                val t = corners.minOf { it.y }
                val r = corners.maxOf { it.x }
                val b = corners.maxOf { it.y }
                val isSel = i == selected
                // Black under the colour so the frame reads on light and dark photos.
                drawRoundRect(Color.Black, Offset(l, t), Size(r - l, b - t), CornerRadius(cornerPx), style = Stroke(width = if (isSel) 6f else 4f))
                drawRoundRect(
                    if (isSel) SELECTED_COLOR else Color.White.copy(alpha = if (f.tooSmall) 0.4f else 0.9f),
                    Offset(l, t),
                    Size(r - l, b - t),
                    CornerRadius(cornerPx),
                    style = Stroke(width = if (isSel) 3f else 2f),
                )
            }
        }
    }
}
