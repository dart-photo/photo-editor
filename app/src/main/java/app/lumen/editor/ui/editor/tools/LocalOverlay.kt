package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.AdjustGroup
import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.CurveChannel
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HslBand
import kotlin.math.roundToInt
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import app.lumen.editor.engine.LocalMath
import app.lumen.editor.model.LocalPoint
import app.lumen.editor.ui.editor.previewBox
import kotlin.math.hypot
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider



private val SELECTED_COLOR = app.lumen.editor.ui.theme.Brand.Overlay

/** Eyedropper for the selective colour, or draggable local adjustment points. Positions are stored in source space. */
@Composable
fun LocalOverlay(
    state: EditState,
    vm: EditorViewModel,
    preview: Bitmap,
    picking: Boolean,
    onPicked: () -> Unit,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier,
) {
    val current by rememberUpdatedState(state)
    val sel by rememberUpdatedState(selected)
    val isPicking by rememberUpdatedState(picking)
    val touchSlop = with(LocalDensity.current) { 24.dp.toPx() }
    val srcW = preview.width
    val srcH = preview.height

    // Screen position -> source uv, or null when the touch is outside the rendered image.
    fun toSource(pos: Offset, w: Float, h: Float): Pair<Float, Float>? {
        val box = previewBox(w, h, srcW, srcH, current.crop, false)
        val ox = (pos.x - box.left) / box.width
        val oy = (pos.y - box.top) / box.height
        if (ox < 0f || ox > 1f || oy < 0f || oy > 1f) return null
        return Geometry.outputToSource(ox, oy, srcW, srcH, current.crop)
    }

    // Screen position of a source uv, or null when it falls outside the current crop.
    fun toScreen(sx: Float, sy: Float, w: Float, h: Float): Offset? {
        val box = previewBox(w, h, srcW, srcH, current.crop, false)
        val (ox, oy) = Geometry.sourceToOutput(sx, sy, srcW, srcH, current.crop)
        if (ox < 0f || ox > 1f || oy < 0f || oy > 1f) return null
        return Offset(box.left + ox * box.width, box.top + oy * box.height)
    }

    fun pickColor(sx: Float, sy: Float): Int {
        val cx = (sx * srcW).toInt()
        val cy = (sy * srcH).toInt()
        var r = 0
        var g = 0
        var b = 0
        var n = 0
        for (dy in -2..2) for (dx in -2..2) {
            val px = (cx + dx).coerceIn(0, srcW - 1)
            val py = (cy + dy).coerceIn(0, srcH - 1)
            val c = preview.getPixel(px, py)
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
            n++
        }
        return (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
    }

    fun movePoint(i: Int, sx: Float, sy: Float) {
        vm.update { s ->
            if (i !in s.localPoints.indices) s
            else s.copy(localPoints = s.localPoints.toMutableList().also { it[i] = LocalMath.clamp(it[i].copy(x = sx, y = sy)) })
        }
    }

    fun scaleRadius(i: Int, factor: Float) {
        vm.update { s ->
            if (i !in s.localPoints.indices) s
            else s.copy(localPoints = s.localPoints.toMutableList().also { it[i] = LocalMath.clamp(it[i].copy(radius = it[i].radius * factor)) })
        }
    }

    Canvas(
        modifier = modifier.pointerInput(srcW, srcH) {
            awaitEachGesture {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val down = awaitFirstDown(requireUnconsumed = false)
                if (isPicking) {
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    val src = toSource(up.position, w, h) ?: return@awaitEachGesture
                    val argb = pickColor(src.first, src.second)
                    vm.applyStep { it.copy(selective = it.selective.copy(active = true, hue = LocalMath.hueOf(argb))) }
                    onPicked()
                    return@awaitEachGesture
                }

                // Hit-test in screen space so the 24 dp slop does not depend on the crop.
                var dragIdx: Int? = null
                var best = touchSlop
                current.localPoints.forEachIndexed { i, p ->
                    val at = toScreen(p.x, p.y, w, h) ?: return@forEachIndexed
                    val d = hypot(at.x - down.position.x, at.y - down.position.y)
                    if (d <= best) { best = d; dragIdx = i }
                }
                dragIdx?.let { onSelect(it) }

                var changed = false
                var travelled = 0f
                var lastSpan = 0f
                do {
                    val event = awaitPointerEvent()
                    val down2 = event.changes.filter { it.pressed }
                    if (down2.size >= 2) {
                        val span = hypot(down2[0].position.x - down2[1].position.x, down2[0].position.y - down2[1].position.y)
                        val target = sel
                        if (lastSpan > 0f && span > 0f && target != null) {
                            scaleRadius(target, span / lastSpan)
                            changed = true
                        }
                        lastSpan = span
                        travelled = Float.MAX_VALUE
                        event.changes.forEach { it.consume() }
                    } else if (down2.size == 1) {
                        lastSpan = 0f
                        val c = down2[0]
                        travelled = maxOf(travelled, hypot(c.position.x - down.position.x, c.position.y - down.position.y))
                        val idx = dragIdx
                        if (idx != null && travelled > 0f) {
                            toSource(c.position, w, h)?.let { movePoint(idx, it.first, it.second); changed = true }
                            c.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })

                if (changed) {
                    vm.commit()
                } else if (dragIdx == null && travelled <= touchSlop) {
                    val src = toSource(down.position, w, h) ?: return@awaitEachGesture
                    val before = current.localPoints.size
                    if (before < LocalPoint.MAX) {
                        vm.applyStep { it.copy(localPoints = LocalMath.add(it.localPoints, src.first, src.second)) }
                        onSelect(before)
                    }
                }
            }
        },
    ) {
        if (picking) return@Canvas
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        val canvasPx = Geometry.canvasSize(srcW, srcH, state.crop)
        // Screen pixels per source pixel; rotation keeps lengths, so only the crop zoom matters.
        val pxPerSrc = box.width / (state.crop.width * canvasPx.width)
        val short = minOf(srcW, srcH).toFloat()
        state.localPoints.forEachIndexed { i, p ->
            val at = toScreen(p.x, p.y, size.width, size.height) ?: return@forEachIndexed
            val color = if (i == selected) SELECTED_COLOR else Color.White
            drawCircle(color, p.radius * short * pxPerSrc, at, style = Stroke(width = 2f))
            drawCircle(color, 5f, at)
        }
    }
}
