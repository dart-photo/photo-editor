package app.lumen.editor.ui.editor.tools

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorZoom
import kotlin.math.hypot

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

    /** Appends all historical intermediate positions and the current position from [change] with velocity-adaptive smoothing. */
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
            if (appendSmoothed(points, nx(h.position.x), ny(h.position.y), minDist)) added = true
        }
        if (appendSmoothed(points, nx(change.position.x), ny(change.position.y), minDist)) added = true
        return added
    }

    /**
     * Velocity-adaptive exponential smoothing: softens fingertip micro-jitter on slow strokes
     * while tracking fast sweeping curves closely for a natural hand-drawn feel.
     */
    fun appendSmoothed(points: MutableList<Float>, rawX: Float, rawY: Float, minDist: Float): Boolean {
        if (rawX.isNaN() || rawY.isNaN()) return false
        val n = points.size
        if (n < 2) return StrokeMath.appendTo(points, rawX, rawY, minDist)
        val prevX = points[n - 2]
        val prevY = points[n - 1]
        val dist = hypot(rawX - prevX, rawY - prevY)
        if (dist < minDist) return false
        // Slow move -> softer alpha (0.38) removes wobble; fast move -> higher alpha (0.86) stays responsive.
        val alpha = (0.38f + (dist / (minDist * 14f)).coerceIn(0f, 1f) * 0.48f)
        val sx = prevX + (rawX - prevX) * alpha
        val sy = prevY + (rawY - prevY) * alpha
        return StrokeMath.appendTo(points, sx, sy, minDist * 0.5f)
    }

    /** Appends the final point on finger lift without skipping the exact end of the stroke. */
    fun appendEnd(points: MutableList<Float>, x: Float, y: Float) {
        StrokeMath.appendTo(points, x, y, minDist = 0f)
    }
}
