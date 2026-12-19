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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.MosaicMask
import app.lumen.editor.engine.RegionMask
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val SELECTED_COLOR = app.lumen.editor.ui.theme.Brand.Overlay

private const val KIND_NONE = 0
private const val KIND_START = 1   // radial centre / linear start
private const val KIND_END = 2     // linear end
private const val KIND_RX = 3
private const val KIND_RY = 4
private const val KIND_BRUSH = 5
private const val ELLIPSE_STEPS = 64

/** Handles for the selected region (ellipse / gradient line) or brush painting into it. Positions are stored in source uv. */
@Composable
fun RegionOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val sel by rememberUpdatedState(selected)
    val brushNow by rememberUpdatedState(brush)
    val touchSlop = with(LocalDensity.current) { 24.dp.toPx() }
    val srcW = preview.width
    val srcH = preview.height
    val short = max(1, min(srcW, srcH)).toFloat()
    // Brush stroke being dragged, in OUTPUT space; converted to source uv on release.
    var live by remember { mutableStateOf<Stroke?>(null) }

    // Screen position -> source uv, or null when the touch is outside the rendered image.
    fun toSource(pos: Offset, w: Float, h: Float): Pair<Float, Float>? {
        val box = previewBox(w, h, srcW, srcH, current.crop, false)
        val ox = (pos.x - box.left) / box.width
        val oy = (pos.y - box.top) / box.height
        if (ox < 0f || ox > 1f || oy < 0f || oy > 1f) return null
        return Geometry.outputToSource(ox, oy, srcW, srcH, current.crop)
    }

    // Screen position of a source uv; may fall outside the photo, where the drawing is clipped.
    fun toScreen(sx: Float, sy: Float, w: Float, h: Float): Offset {
        val box = previewBox(w, h, srcW, srcH, current.crop, false)
        val (ox, oy) = Geometry.sourceToOutput(sx, sy, srcW, srcH, current.crop)
        return Offset(box.left + ox * box.width, box.top + oy * box.height)
    }

    // Source uv of a point given in the ellipse's own frame (short sides, before rotation).
    fun ellipseUv(r: MaskedRegion, lx: Float, ly: Float): Pair<Float, Float> {
        val a = Math.toRadians(r.rotation.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val dx = c * lx - s * ly
        val dy = s * lx + c * ly
        return Pair(r.x + dx * short / srcW, r.y + dy * short / srcH)
    }

    // Inverse of ellipseUv: a source uv expressed in the ellipse's own frame.
    fun ellipseLocal(r: MaskedRegion, sx: Float, sy: Float): Pair<Float, Float> {
        val dx = (sx - r.x) * srcW / short
        val dy = (sy - r.y) * srcH / short
        val a = Math.toRadians(r.rotation.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        return Pair(c * dx + s * dy, -s * dx + c * dy)
    }

    fun update(idx: Int, transform: (MaskedRegion) -> MaskedRegion) {
        vm.update { s ->
            if (idx !in s.regions.indices) s
            else s.copy(regions = s.regions.toMutableList().also { it[idx] = transform(it[idx]) })
        }
    }

    fun drag(kind: Int, idx: Int, sx: Float, sy: Float) {
        val x = sx.coerceIn(0f, 1f)
        val y = sy.coerceIn(0f, 1f)
        when (kind) {
            KIND_START -> update(idx) { it.copy(x = x, y = y) }
            KIND_END -> update(idx) { it.copy(x2 = x, y2 = y) }
            KIND_RX -> update(idx) { it.copy(rx = abs(ellipseLocal(it, sx, sy).first).coerceIn(0.02f, 1.5f)) }
            KIND_RY -> update(idx) { it.copy(ry = abs(ellipseLocal(it, sx, sy).second).coerceIn(0.02f, 1.5f)) }
        }
    }

    Canvas(
        modifier = modifier.pointerInput(srcW, srcH) {
            awaitEachGesture {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val down = awaitFirstDown(requireUnconsumed = false)
                val regions = current.regions
                val picked = sel?.takeIf { it in regions.indices }

                // Hit-test in screen space so the 24 dp slop does not depend on the crop.
                fun dist(u: Pair<Float, Float>): Float {
                    val at = toScreen(u.first, u.second, w, h)
                    return hypot(at.x - down.position.x, at.y - down.position.y)
                }
                fun hit(i: Int): Int {
                    val r = RegionMask.clamp(regions[i])
                    return when (r.kind) {
                        "radial" -> {
                            val dc = dist(Pair(r.x, r.y))
                            val dx = dist(ellipseUv(r, r.rx, 0f))
                            val dy = dist(ellipseUv(r, 0f, r.ry))
                            // Edge handles win ties so they can be pulled off a small ellipse's centre.
                            if (dx <= touchSlop && dx <= dy && dx <= dc) KIND_RX
                            else if (dy <= touchSlop && dy <= dc) KIND_RY
                            else if (dc <= touchSlop) KIND_START
                            else KIND_NONE
                        }
                        "linear" -> {
                            val d0 = dist(Pair(r.x, r.y))
                            val d1 = dist(Pair(r.x2, r.y2))
                            if (d1 <= touchSlop && d1 <= d0) KIND_END else if (d0 <= touchSlop) KIND_START else KIND_NONE
                        }
                        else -> KIND_NONE
                    }
                }

                var kind = KIND_NONE
                var idx = -1
                if (picked != null) {
                    kind = hit(picked)
                    if (kind != KIND_NONE) idx = picked
                }
                if (kind == KIND_NONE) {
                    for (i in regions.indices) {
                        if (i == picked) continue
                        val k = hit(i)
                        if (k != KIND_NONE) { kind = k; idx = i; break }
                    }
                    if (kind != KIND_NONE) onSelect(idx)
                }
                if (kind == KIND_NONE && picked != null && regions[picked].kind == "brush") {
                    kind = KIND_BRUSH
                    idx = picked
                }
                if (kind == KIND_NONE) return@awaitEachGesture

                val box = previewBox(w, h, srcW, srcH, current.crop, false)
                if (kind == KIND_BRUSH) {
                    if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
                    fun nx(px: Float) = (px - box.left) / box.width
                    fun ny(py: Float) = (py - box.top) / box.height
                    val zoom = BrushInput.currentZoom()
                    val minDist = BrushInput.minDist(zoom)
                    val base = BrushInput.zoomAdjusted(brushNow, zoom).copy(brush = if (brushNow.brush == "eraser") "eraser" else "solid")
                    val pts = ArrayList<Float>(256)
                    StrokeMath.appendTo(pts, nx(down.position.x), ny(down.position.y), minDist)
                    live = base.copy(points = pts.toList())
                    var cancelled = false
                    var lastX = nx(down.position.x)
                    var lastY = ny(down.position.y)
                    do {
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
                    } while (event.changes.any { it.pressed })
                    if (!cancelled && pts.isNotEmpty()) {
                        BrushInput.appendEnd(pts, lastX, lastY)
                        val src = MosaicMask.toSource(StrokeMath.simplify(base.copy(points = pts.toList()), maxPoints = 2000), srcW, srcH, current.crop)
                        if (src.points.isNotEmpty()) {
                            // A new strokes list is what tells the renderer to re-rasterise the mask.
                            vm.applyStep { st ->
                                if (idx !in st.regions.indices) st
                                else st.copy(regions = st.regions.toMutableList().also { it[idx] = it[idx].copy(strokes = it[idx].strokes + src) })
                            }
                        }
                    }
                    live = null
                    return@awaitEachGesture
                }

                var changed = false
                do {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size == 1) {
                        val c = pressed[0]
                        if (hypot(c.position.x - down.position.x, c.position.y - down.position.y) > 0f) {
                            toSource(c.position, w, h)?.let { drag(kind, idx, it.first, it.second); changed = true }
                            c.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })
                if (changed) vm.commit()
            }
        },
    ) {
        val w = size.width
        val h = size.height
        val box = previewBox(w, h, srcW, srcH, state.crop, false)
        val picked = selected?.takeIf { it in state.regions.indices }
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            state.regions.forEachIndexed { i, r0 ->
                val r = RegionMask.clamp(r0)
                val on = i == picked
                val color = if (on) SELECTED_COLOR else Color.White.copy(alpha = 0.55f)
                val line = if (on) 3f else 1.5f
                when (r.kind) {
                    "radial" -> {
                        val path = Path()
                        for (k in 0..ELLIPSE_STEPS) {
                            val t = (k * 2.0 * Math.PI / ELLIPSE_STEPS)
                            val u = ellipseUv(r, (r.rx * cos(t)).toFloat(), (r.ry * sin(t)).toFloat())
                            val p = toScreen(u.first, u.second, w, h)
                            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                        }
                        path.close()
                        drawPath(path, color, style = DrawStroke(width = line, join = StrokeJoin.Round))
                        val c = toScreen(r.x, r.y, w, h)
                        drawCircle(color, 6f, c)
                        if (on) {
                            val ex = ellipseUv(r, r.rx, 0f).let { toScreen(it.first, it.second, w, h) }
                            val ey = ellipseUv(r, 0f, r.ry).let { toScreen(it.first, it.second, w, h) }
                            drawCircle(Color.White, 10f, ex, style = DrawStroke(width = 3f))
                            drawCircle(Color.White, 10f, ey, style = DrawStroke(width = 3f))
                            drawCircle(SELECTED_COLOR, 5f, ex)
                            drawCircle(SELECTED_COLOR, 5f, ey)
                        }
                    }
                    "linear" -> {
                        val a = toScreen(r.x, r.y, w, h)
                        val b = toScreen(r.x2, r.y2, w, h)
                        val len = hypot(b.x - a.x, b.y - a.y)
                        if (len > 1f) {
                            // Three parallel lines: start (full effect ends), middle, end (effect gone).
                            val reach = hypot(w, h)
                            val nrm = Offset(-(b.y - a.y) / len * reach, (b.x - a.x) / len * reach)
                            val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                            for ((p, alpha) in listOf(a to 1f, mid to 0.5f, b to 1f)) {
                                drawLine(color.copy(alpha = color.alpha * alpha), p - nrm, p + nrm, strokeWidth = line)
                            }
                        }
                        drawCircle(color, if (on) 10f else 6f, a)
                        drawCircle(color, if (on) 10f else 6f, b, style = DrawStroke(width = 3f))
                    }
                }
            }
            val l = live
            if (l != null && l.points.size >= 2) {
                val path = Path()
                var i = 0
                while (i + 1 < l.points.size) {
                    val px = box.left + l.points[i] * box.width
                    val py = box.top + l.points[i + 1] * box.height
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    i += 2
                }
                val dia = l.width * min(box.width, box.height)
                val tint = if (l.brush == "eraser") Color.Red.copy(alpha = 0.4f) else SELECTED_COLOR.copy(alpha = 0.5f)
                drawPath(path, tint, style = DrawStroke(width = dia, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
