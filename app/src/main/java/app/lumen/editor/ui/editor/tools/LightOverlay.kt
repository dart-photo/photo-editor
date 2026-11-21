package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.model.EditState
import app.lumen.editor.model.RayLight
import app.lumen.editor.model.SpotLight
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val SELECTED_COLOR = app.lumen.editor.ui.theme.Brand.Overlay

// The direction handle sits at this fraction of the ray length so it stays reachable inside the photo.
private const val END_FRACTION = 0.3f

private const val KIND_NONE = 0
private const val KIND_RAY_ORIGIN = 1
private const val KIND_RAY_END = 2
private const val KIND_LEAK = 3
private const val KIND_SPOT = 4

/** Handles for the light effects: drag the ray origin / leak anchor, tap to add or pick a spot. Positions are stored in source uv. */
@Composable
fun LightOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, target: String?, onTarget: (String?) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val tgt by rememberUpdatedState(target)
    val touchSlop = with(LocalDensity.current) { 24.dp.toPx() }
    val srcW = preview.width
    val srcH = preview.height
    val diag = hypot(srcW.toFloat(), srcH.toFloat())
    val short = minOf(srcW, srcH).toFloat()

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

    // Source uv of the direction handle: along the ray angle, measured in source pixels.
    fun endUv(r: RayLight): Pair<Float, Float> {
        val a = Math.toRadians(r.angle.toDouble())
        val d = r.length * diag * END_FRACTION
        return Pair(r.x + (cos(a) * d).toFloat() / srcW, r.y + (sin(a) * d).toFloat() / srcH)
    }

    // Screen pixels per source pixel; rotation keeps lengths, so only the crop zoom matters.
    fun pxPerSrc(w: Float, h: Float): Float {
        val box = previewBox(w, h, srcW, srcH, current.crop, false)
        return box.width / (current.crop.width * Geometry.canvasSize(srcW, srcH, current.crop).width)
    }

    fun drag(kind: Int, idx: Int, sx: Float, sy: Float) {
        vm.update { s ->
            val l = s.light
            when (kind) {
                KIND_RAY_ORIGIN -> s.copy(light = l.copy(rays = l.rays.copy(x = sx, y = sy)))
                KIND_RAY_END -> {
                    val dx = (sx - l.rays.x) * srcW
                    val dy = (sy - l.rays.y) * srcH
                    val dist = hypot(dx, dy)
                    if (dist < 1f) s
                    else s.copy(light = l.copy(rays = l.rays.copy(
                        angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat(),
                        length = (dist / (END_FRACTION * diag)).coerceIn(0.1f, 1.5f),
                    )))
                }
                KIND_LEAK -> s.copy(light = l.copy(leak = l.leak.copy(x = sx, y = sy)))
                KIND_SPOT ->
                    if (idx !in l.spots.indices) s
                    else s.copy(light = l.copy(spots = l.spots.toMutableList().also { it[idx] = it[idx].copy(x = sx, y = sy) }))
                else -> s
            }
        }
    }

    Canvas(
        modifier = modifier.pointerInput(srcW, srcH) {
            awaitEachGesture {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val down = awaitFirstDown(requireUnconsumed = false)
                val section = lightSection(tgt)
                val l = current.light

                // Hit-test in screen space so the 24 dp slop does not depend on the crop.
                var kind = KIND_NONE
                var idx = -1
                fun dist(at: Offset) = hypot(at.x - down.position.x, at.y - down.position.y)
                when (section) {
                    "rays" -> {
                        val dOrigin = dist(toScreen(l.rays.x, l.rays.y, w, h))
                        val e = endUv(l.rays)
                        val dEnd = dist(toScreen(e.first, e.second, w, h))
                        // The end handle wins a tie so it can still be pulled off the origin.
                        if (dEnd <= touchSlop && dEnd <= dOrigin) kind = KIND_RAY_END
                        else if (dOrigin <= touchSlop) kind = KIND_RAY_ORIGIN
                    }
                    "leak" -> if (dist(toScreen(l.leak.x, l.leak.y, w, h)) <= touchSlop) kind = KIND_LEAK
                    "spots" -> {
                        var best = Float.MAX_VALUE
                        val ring = pxPerSrc(w, h) * short
                        l.spots.forEachIndexed { i, p ->
                            val d = dist(toScreen(p.x, p.y, w, h))
                            if (d <= maxOf(p.radius * ring, touchSlop) && d < best) { best = d; kind = KIND_SPOT; idx = i }
                        }
                    }
                }
                if (kind == KIND_SPOT) onTarget("spot:$idx")

                var changed = false
                var travelled = 0f
                do {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.size == 1) {
                        val c = pressed[0]
                        travelled = maxOf(travelled, hypot(c.position.x - down.position.x, c.position.y - down.position.y))
                        if (kind != KIND_NONE && travelled > 0f) {
                            toSource(c.position, w, h)?.let { drag(kind, idx, it.first, it.second); changed = true }
                            c.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })

                if (changed) {
                    vm.commit()
                } else if (kind == KIND_NONE && section == "spots" && travelled <= touchSlop) {
                    val src = toSource(down.position, w, h) ?: return@awaitEachGesture
                    val before = current.light.spots.size
                    if (before < SpotLight.MAX) {
                        vm.applyStep { s ->
                            if (s.light.spots.size >= SpotLight.MAX) s
                            else s.copy(light = s.light.copy(spots = s.light.spots + SpotLight(src.first, src.second)))
                        }
                        onTarget("spot:$before")
                    }
                }
            }
        },
    ) {
        val w = size.width
        val h = size.height
        val box = previewBox(w, h, srcW, srcH, state.crop, false)
        val section = lightSection(target)
        val l = state.light
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            when (section) {
                "rays" -> {
                    val o = toScreen(l.rays.x, l.rays.y, w, h)
                    val e = endUv(l.rays).let { toScreen(it.first, it.second, w, h) }
                    drawLine(Color.White, o, e, strokeWidth = 2f)
                    drawCircle(Color.White, 14f, o, style = Stroke(width = 3f))
                    drawCircle(SELECTED_COLOR, 6f, o)
                    drawCircle(SELECTED_COLOR, 10f, e)
                }
                "leak" -> {
                    val at = toScreen(l.leak.x, l.leak.y, w, h)
                    drawCircle(Color.White, 16f, at, style = Stroke(width = 3f))
                    drawCircle(SELECTED_COLOR, 6f, at)
                }
                "spots" -> {
                    val picked = spotIndexOf(target)
                    val ring = pxPerSrc(w, h) * short
                    l.spots.forEachIndexed { i, p ->
                        val at = toScreen(p.x, p.y, w, h)
                        val color = if (i == picked) SELECTED_COLOR else Color.White
                        drawCircle(color, p.radius * ring, at, style = Stroke(width = 2f))
                        drawCircle(color, 5f, at)
                    }
                }
            }
        }
    }
}
