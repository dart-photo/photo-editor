package app.lumen.editor.engine

/**
 * Zooming the editor's preview (pinch, two-finger pan, + / − buttons) for the editing tools. The fitted box of the photo
 * is scaled by [State.scale] about the view centre and moved by the pan, then kept so the photo never leaves an empty
 * band inside the view. The GL renderer and every overlay's previewBox use the same box, so drawing and touches agree.
 */
object ViewZoom {
    const val MAX = 8f

    /** [panX] / [panY] in view pixels, applied after scaling. */
    data class State(val scale: Float = 1f, val panX: Float = 0f, val panY: Float = 0f) {
        val isIdentity: Boolean get() = scale == 1f && panX == 0f && panY == 0f
    }

    fun box(fit: Geometry.Box, viewW: Float, viewH: Float, z: State): Geometry.Box {
        if (z.isIdentity) return fit
        val w = fit.width * z.scale
        val h = fit.height * z.scale
        val cx = viewW / 2f + (fit.left + fit.width / 2f - viewW / 2f) * z.scale + z.panX
        val cy = viewH / 2f + (fit.top + fit.height / 2f - viewH / 2f) * z.scale + z.panY
        return Geometry.Box(cx - w / 2f, cy - h / 2f, w, h)
    }

    /** [z] with the scale in 1..MAX and the pan limited: a side wider than the view covers it, a narrower side is centred. */
    fun clamp(fit: Geometry.Box, viewW: Float, viewH: Float, z: State): State {
        val s = z.scale.coerceIn(1f, MAX)
        if (s == 1f) return State()
        val b = box(fit, viewW, viewH, z.copy(scale = s))
        fun axis(start: Float, size: Float, view: Float): Float =
            if (size <= view) (view - size) / 2f else start.coerceIn(view - size, 0f)
        val left = axis(b.left, b.width, viewW)
        val top = axis(b.top, b.height, viewH)
        return State(s, z.panX + (left - b.left), z.panY + (top - b.top))
    }

    /**
     * Two fingers: zoom by [zoomBy] about the fingers' centre ([fx], [fy]) — that point of the photo stays under them —
     * and move by the centre's travel ([dx], [dy]).
     */
    fun pinch(fit: Geometry.Box, viewW: Float, viewH: Float, z: State, fx: Float, fy: Float, zoomBy: Float, dx: Float, dy: Float): State {
        val b = box(fit, viewW, viewH, z)
        if (b.width <= 0f || b.height <= 0f) return z
        val u = (fx - b.left) / b.width
        val v = (fy - b.top) / b.height
        val s = (z.scale * zoomBy).coerceIn(1f, MAX)
        val w = fit.width * s
        val h = fit.height * s
        val cx = fx + dx - u * w + w / 2f
        val cy = fy + dy - v * h + h / 2f
        val panX = cx - viewW / 2f - (fit.left + fit.width / 2f - viewW / 2f) * s
        val panY = cy - viewH / 2f - (fit.top + fit.height / 2f - viewH / 2f) * s
        return clamp(fit, viewW, viewH, State(s, panX, panY))
    }

    /** + / − buttons: zoom by [factor] about the view centre. */
    fun step(fit: Geometry.Box, viewW: Float, viewH: Float, z: State, factor: Float): State =
        pinch(fit, viewW, viewH, z, viewW / 2f, viewH / 2f, factor, 0f, 0f)
}
