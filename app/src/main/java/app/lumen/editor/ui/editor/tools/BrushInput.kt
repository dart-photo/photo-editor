package app.lumen.editor.ui.editor.tools

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorZoom

/**
 * Shared zoom-aware, smooth stroke capture helpers for drawing overlays.
 * Uses historical pointer samples, O(1) buffered appends, and zoom-compensated brush width/spacing
 * so zooming in lets you draw finer details smoothly without enlarging the brush on screen.
 */
internal object BrushInput {
    fun currentZoom(): Float = EditorZoom.state.scale.coerceAtLeast(1f)

    /** Returns a stroke template with width compensated for current preview zoom. */
    fun zoomAdjusted(brush: Stroke, zoom: Float = currentZoom()): Stroke =
        brush.copy(width = StrokeMath.widthForZoom(brush.width, zoom), points = emptyList())

    /** Sampling step in normalised image coordinates scaled to current zoom. */
    fun minDist(zoom: Float = currentZoom()): Float = StrokeMath.minDistForZoom(zoom)

    /** True when a second finger landed or the parent pinch/pan gesture consumed the event. */
    fun isCancelled(event: PointerEvent): Boolean =
        event.changes.count { it.pressed } >= 2 || event.changes.any { it.isConsumed }

    /** Appends all historical intermediate positions and the current position from [change]. */
    @OptIn(ExperimentalComposeUiApi::class)
    fun appendChange(
        points: MutableList<Float>,
        change: PointerInputChange,
        nx: (Float) -> Float,
        ny: (Float) -> Float,
        minDist: Float,
    ): Boolean {
        var added = false
        for (h in change.historical) {
            if (StrokeMath.appendTo(points, nx(h.position.x), ny(h.position.y), minDist)) added = true
        }
        if (StrokeMath.appendTo(points, nx(change.position.x), ny(change.position.y), minDist)) added = true
        return added
    }

    /** Appends the final point on finger lift without skipping the exact end of the stroke. */
    fun appendEnd(points: MutableList<Float>, x: Float, y: Float) {
        StrokeMath.appendTo(points, x, y, minDist = 0f)
    }
}
