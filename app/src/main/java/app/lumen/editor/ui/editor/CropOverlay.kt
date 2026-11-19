package app.lumen.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.CropState
import kotlin.math.abs

private enum class Handle { TopLeft, TopRight, BottomRight, BottomLeft, Move }

private const val MIN_SIZE = 0.08f

/**
 * Crop frame drawn over the full rotated canvas. [canvas] is the canvas pixel size,
 * used to keep a locked aspect ratio in pixels while the rect is stored normalised.
 */
@Composable
fun CropOverlay(
    crop: CropState,
    canvas: Geometry.Size,
    onChange: (CropState) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current by rememberUpdatedState(crop)
    val touchSlop = with(LocalDensity.current) { 32.dp.toPx() }
    var active by remember { mutableStateOf<Handle?>(null) }

    Canvas(
        modifier = modifier.pointerInput(canvas) {
            fun box() = canvasBox(size.width.toFloat(), size.height.toFloat(), canvas)
            detectDragGestures(
                onDragStart = { pos -> active = hit(current, box(), pos, touchSlop) },
                onDragEnd = { if (active != null) onCommit(); active = null },
                onDragCancel = { if (active != null) onCommit(); active = null },
                onDrag = { change, delta ->
                    val handle = active ?: return@detectDragGestures
                    change.consume()
                    val b = box()
                    if (b.width <= 0f) return@detectDragGestures
                    val dx = delta.x / b.width
                    val dy = delta.y / b.height
                    val next = if (handle == Handle.Move) move(current, dx, dy) else resize(current, handle, dx, dy, canvas)
                    if (next != null) onChange(next)
                },
            )
        },
    ) {
        val box = canvasBox(size.width, size.height, canvas)
        val r = Rect(
            box.left + crop.left * box.width, box.top + crop.top * box.height,
            box.left + crop.right * box.width, box.top + crop.bottom * box.height,
        )
        val dim = Color.Black.copy(alpha = 0.55f)
        drawRect(dim, Offset(box.left, box.top), Size(box.width, r.top - box.top))
        drawRect(dim, Offset(box.left, r.bottom), Size(box.width, box.bottom - r.bottom))
        drawRect(dim, Offset(box.left, r.top), Size(r.left - box.left, r.height))
        drawRect(dim, Offset(r.right, r.top), Size(box.right - r.right, r.height))

        val line = Color.White.copy(alpha = 0.5f)
        for (i in 1..2) {
            val x = r.left + r.width * i / 3f
            val y = r.top + r.height * i / 3f
            drawLine(line, Offset(x, r.top), Offset(x, r.bottom), 1f)
            drawLine(line, Offset(r.left, y), Offset(r.right, y), 1f)
        }
        drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
        val h = 18.dp.toPx()
        val w = 4.dp.toPx()
        listOf(r.topLeft to Offset(1f, 1f), r.topRight to Offset(-1f, 1f), r.bottomRight to Offset(-1f, -1f), r.bottomLeft to Offset(1f, -1f))
            .forEach { (p, dir) ->
                drawLine(Color.White, p, p + Offset(dir.x * h, 0f), w)
                drawLine(Color.White, p, p + Offset(0f, dir.y * h), w)
            }
    }
}

private fun canvasBox(w: Float, h: Float, canvas: Geometry.Size): Rect {
    val fit = Geometry.fit(w, h, canvas.aspect)
    return Rect(fit.left, fit.top, fit.left + fit.width, fit.top + fit.height)
}

private fun hit(crop: CropState, box: Rect, pos: Offset, slop: Float): Handle? {
    if (box.width <= 0f) return null
    val corners = listOf(
        Handle.TopLeft to Offset(crop.left, crop.top),
        Handle.TopRight to Offset(crop.right, crop.top),
        Handle.BottomRight to Offset(crop.right, crop.bottom),
        Handle.BottomLeft to Offset(crop.left, crop.bottom),
    )
    for ((handle, n) in corners) {
        val p = Offset(box.left + n.x * box.width, box.top + n.y * box.height)
        if (abs(p.x - pos.x) < slop && abs(p.y - pos.y) < slop) return handle
    }
    val x = (pos.x - box.left) / box.width
    val y = (pos.y - box.top) / box.height
    return if (x in crop.left..crop.right && y in crop.top..crop.bottom) Handle.Move else null
}

private fun move(c: CropState, dx: Float, dy: Float): CropState {
    val mx = dx.coerceIn(-c.left, 1f - c.right)
    val my = dy.coerceIn(-c.top, 1f - c.bottom)
    return c.copy(left = c.left + mx, right = c.right + mx, top = c.top + my, bottom = c.bottom + my)
}

/** Moves one corner; the opposite corner stays fixed. Returns null when the result is invalid. */
private fun resize(c: CropState, handle: Handle, dx: Float, dy: Float, canvas: Geometry.Size): CropState? {
    var l = c.left
    var t = c.top
    var r = c.right
    var b = c.bottom
    when (handle) {
        Handle.TopLeft -> { l += dx; t += dy }
        Handle.TopRight -> { r += dx; t += dy }
        Handle.BottomRight -> { r += dx; b += dy }
        Handle.BottomLeft -> { l += dx; b += dy }
        Handle.Move -> return null
    }
    val aspect = c.aspect
    if (aspect != null) {
        // Keep the pixel aspect: normalised height follows normalised width.
        val nh = (r - l) * canvas.width / (aspect * canvas.height)
        when (handle) {
            Handle.TopLeft, Handle.TopRight -> t = b - nh
            else -> b = t + nh
        }
    }
    if (r - l < MIN_SIZE || b - t < MIN_SIZE) return null
    if (l < -1e-4f || t < -1e-4f || r > 1f + 1e-4f || b > 1f + 1e-4f) return null
    return c.copy(left = l.coerceIn(0f, 1f), top = t.coerceIn(0f, 1f), right = r.coerceIn(0f, 1f), bottom = b.coerceIn(0f, 1f))
}
