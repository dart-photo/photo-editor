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
import androidx.compose.foundation.systemGestureExclusion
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.engine.ColorWheel
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.AdjustGroup
import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.CurveChannel
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HslBand
import kotlin.math.roundToInt
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** Colour tab: HSL per band, or split toning. */
@Composable
fun ColorPanel(state: EditState, vm: EditorViewModel) {
    var split by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            FilterChip(selected = !split, onClick = { split = false }, label = { Text("HSL") })
            FilterChip(selected = split, onClick = { split = true }, label = { Text(stringResource(R.string.ta_color_split)) })
        }
        if (split) SplitTonePanel(state, vm) else HslBandsPanel(state, vm)
    }
}

@Composable
private fun SplitTonePanel(state: EditState, vm: EditorViewModel) {
    val t = state.splitTone
    fun set(transform: (app.lumen.editor.model.SplitTone) -> app.lumen.editor.model.SplitTone) = vm.update { s -> s.copy(splitTone = transform(s.splitTone)) }
    LazyColumn(Modifier.fillMaxWidth().height(230.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ColorWheelControl(
                    stringResource(R.string.ta_adjust_shadows), t.shadowHue, t.shadowAmount,
                    onChange = { h, a -> set { it.copy(shadowHue = h, shadowAmount = a) } },
                    onCommit = vm::commit,
                    onReset = { set { it.copy(shadowHue = 0.6f, shadowAmount = 0f) }; vm.commit() },
                )
                ColorWheelControl(
                    stringResource(R.string.ta_color_midtones), t.midHue, t.midAmount,
                    onChange = { h, a -> set { it.copy(midHue = h, midAmount = a) } },
                    onCommit = vm::commit,
                    onReset = { set { it.copy(midHue = 0.08f, midAmount = 0f) }; vm.commit() },
                )
                ColorWheelControl(
                    stringResource(R.string.ta_adjust_highlights), t.highlightHue, t.highlightAmount,
                    onChange = { h, a -> set { it.copy(highlightHue = h, highlightAmount = a) } },
                    onCommit = vm::commit,
                    onReset = { set { it.copy(highlightHue = 0.1f, highlightAmount = 0f) }; vm.commit() },
                )
            }
        }
        item { HueSlider(stringResource(R.string.ta_color_shadow_hue), t.shadowHue, { v -> set { it.copy(shadowHue = v) } }, vm::commit) }
        item { LabeledSlider(stringResource(R.string.ta_color_shadow_amount), t.shadowAmount, 0f..1f, { v -> set { it.copy(shadowAmount = v) } }, vm::commit) }
        item { HueSlider(stringResource(R.string.ta_color_highlight_hue), t.highlightHue, { v -> set { it.copy(highlightHue = v) } }, vm::commit) }
        item { LabeledSlider(stringResource(R.string.ta_color_highlight_amount), t.highlightAmount, 0f..1f, { v -> set { it.copy(highlightAmount = v) } }, vm::commit) }
        item { LabeledSlider(stringResource(R.string.ta_color_balance), t.balance, -1f..1f, { v -> set { it.copy(balance = v) } }, vm::commit) }
    }
}

/** Small colour wheel: drag sets hue (angle) and amount (distance from the centre); double-tap resets. */
@Composable
private fun ColorWheelControl(
    label: String,
    hue: Float,
    amount: Float,
    onChange: (Float, Float) -> Unit,
    onCommit: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val reset by rememberUpdatedState(onReset)
    val wheelDesc = stringResource(R.string.ta_color_wheel_desc, label, (hue * 360).roundToInt(), (amount * 100).roundToInt())
    val ring = remember { List(13) { i -> Color.hsv(((1f - i / 12f) * 360f) % 360f, 1f, 1f) } }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(72.dp)
                .semantics { contentDescription = wheelDesc }
                .pointerInput(Unit) {
                    var lastTap = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val r = size.width / 2f
                        // Screen y points down, the wheel maths has y up.
                        fun apply(p: Offset) {
                            val (h, a) = ColorWheel.fromWheel((p.x - r) / r, -(p.y - r) / r)
                            change(h, a)
                        }
                        down.consume()
                        apply(down.position)
                        var moved = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) {
                                c.consume()
                                break
                            }
                            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            apply(c.position)
                            c.consume() // keeps the panel from scrolling while a finger is on the wheel
                        }
                        val now = down.uptimeMillis
                        if (!moved && now - lastTap < 300L) {
                            lastTap = 0L
                            reset()
                        } else {
                            lastTap = if (moved) 0L else now
                            commit()
                        }
                    }
                },
        ) {
            val r = size.minDimension / 2f
            val c = center
            drawCircle(Brush.sweepGradient(ring, c), radius = r, center = c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFBBBBBB), Color.Transparent), c, r), radius = r, center = c)
            val (x, y) = ColorWheel.toWheel(hue, amount)
            val dot = Offset(c.x + x * r, c.y - y * r)
            drawCircle(Color.White, radius = 6.dp.toPx(), center = dot, style = Stroke(2.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.4f), radius = 7.dp.toPx(), center = dot, style = Stroke(1.dp.toPx()))
        }
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** Hue picker: a slider with a swatch of the chosen colour. */
@Composable
private fun HueSlider(label: String, hue: Float, onChange: (Float) -> Unit, onCommit: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(16.dp).background(Color.hsv(hue * 360f, 1f, 1f), CircleShape))
        }
        Slider(value = hue, onValueChange = onChange, valueRange = 0f..0.999f, onValueChangeFinished = onCommit, modifier = Modifier.height(32.dp).systemGestureExclusion())
    }
}

@Composable
private fun HslBandsPanel(state: EditState, vm: EditorViewModel) {
    var band by remember { mutableStateOf(HslBand.Red) }
    val i = band.ordinal
    val bandName = stringResource(hslBandRes(band))
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            HslBand.entries.forEach { b ->
                Box(
                    Modifier
                        .size(if (b == band) 30.dp else 24.dp)
                        .background(Color(b.color), CircleShape)
                        .border(if (b == band) 2.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                        .clickable { band = b },
                )
            }
        }
        LabeledSlider(stringResource(R.string.ta_hsl_hue, bandName), state.hsl.hue[i], -1f..1f,
            onChange = { v -> vm.update { s -> s.copy(hsl = s.hsl.copy(hue = s.hsl.hue.replace(i, v))) } }, onCommit = vm::commit)
        LabeledSlider(stringResource(R.string.ta_hsl_saturation, bandName), state.hsl.saturation[i], -1f..1f,
            onChange = { v -> vm.update { s -> s.copy(hsl = s.hsl.copy(saturation = s.hsl.saturation.replace(i, v))) } }, onCommit = vm::commit)
        LabeledSlider(stringResource(R.string.ta_hsl_luminance, bandName), state.hsl.luminance[i], -1f..1f,
            onChange = { v -> vm.update { s -> s.copy(hsl = s.hsl.copy(luminance = s.hsl.luminance.replace(i, v))) } }, onCommit = vm::commit)
    }
}

private fun List<Float>.replace(index: Int, value: Float) = mapIndexed { i, v -> if (i == index) value else v }
