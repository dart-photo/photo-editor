package app.lumen.editor.ui.editor.tools

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.FrameDecor
import app.lumen.editor.engine.FrameMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FrameState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

private val BACKGROUNDS: List<Pair<String, Int>> = listOf(
    "color" to R.string.ta_color, "gradient" to R.string.ta_gradient, "blur" to R.string.ta_frame_bg_blur,
    "mirror" to R.string.ta_frame_bg_mirror, "edge" to R.string.ta_frame_bg_edge,
)

/** Name of a size preset: the named ones (original, Facebook cover, story, post, postcard) by size, ratios as they are. */
@StringRes
internal fun framePresetNameRes(w: Int, h: Int): Int? = when {
    w == 0 && h == 0 -> R.string.ta_crop_original
    w == 820 && h == 312 -> R.string.ta_frame_preset_fb_cover
    w == 1080 && h == 1920 -> R.string.ta_frame_preset_story
    w == 1080 && h == 1350 -> R.string.ta_frame_preset_post
    w == 3 && h == 2 -> R.string.ta_frame_preset_postcard
    else -> null
}
private val STYLE_NAMES: List<Pair<String, Int>> = listOf(
    "none" to R.string.ta_frame_style_none, "polaroid" to R.string.ta_frame_style_polaroid, "film" to R.string.ta_frame_style_film,
    "stamp" to R.string.ta_frame_style_stamp, "floral" to R.string.ta_frame_style_floral, "scallop" to R.string.ta_frame_style_scallop,
    "double" to R.string.ta_frame_style_double, "stitch" to R.string.ta_frame_style_stitch, "tape" to R.string.ta_frame_style_tape,
    "corners" to R.string.ta_frame_style_corners, "hearts" to R.string.ta_frame_style_hearts, "dots" to R.string.ta_frame_style_dots,
    "torn" to R.string.ta_frame_style_torn,
)

private const val MAX_DIM = 20000
private val SWATCHES = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF5EFE6, 0xFF2B2B2B, 0xFFE8D5C4, 0xFFC9D6DF, 0xFFFFE0E6, 0xFFDFF5E1)

@Composable
fun FramePanel(state: EditState, vm: EditorViewModel) {
    val f = FrameMath.clamp(state.frame)
    fun step(t: (FrameState) -> FrameState) = vm.applyStep { it.copy(frame = t(it.frame)) }
    Column(
        Modifier.heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ToggleRow(stringResource(R.string.ta_frame_enable), f.active) { on -> step { it.copy(active = on) } }
        // Decorative frames (13 D7): picking one turns the frame on with its own margin and colour.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ta_frame_style), style = MaterialTheme.typography.bodySmall)
            for ((key, labelRes) in STYLE_NAMES) {
                FilterChip(selected = f.style == key, onClick = {
                    val d = FrameDecor.defaults(key)
                    step { s -> if (d == null) s.copy(style = "none") else s.copy(active = true, style = key, padding = d.padding, background = "color", color = d.color, cornerRadius = 0f) }
                }, label = { Text(stringResource(labelRes)) })
            }
        }
        // Controls stay editable while the frame is off so settings can be prepared; they apply once it is on.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in FrameMath.SIZE_PRESETS) {
                FilterChip(selected = f.aspectW == p.w && f.aspectH == p.h, onClick = { step { it.copy(aspectW = p.w, aspectH = p.h) } }, label = { Text(framePresetNameRes(p.w, p.h)?.let { stringResource(it) } ?: p.label) })
            }
        }
        CustomSize(f.aspectW, f.aspectH) { w, h -> step { it.copy(aspectW = w, aspectH = h) } }
        LabeledSlider(stringResource(R.string.ta_frame_margin), f.padding, 0f..0.3f, { v -> vm.update { it.copy(frame = it.frame.copy(padding = v)) } }, vm::commit, reset = 0.05f)
        LabeledSlider(stringResource(R.string.ta_frame_corner), f.cornerRadius, 0f..0.2f, { v -> vm.update { it.copy(frame = it.frame.copy(cornerRadius = v)) } }, vm::commit, reset = 0f)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((key, labelRes) in BACKGROUNDS) {
                FilterChip(selected = f.background == key, onClick = { step { it.copy(background = key) } }, label = { Text(stringResource(labelRes)) })
            }
        }
        if (f.background == "color" || f.background == "gradient") {
            Swatches(f.color) { c -> step { it.copy(color = c) } }
            if (f.background == "gradient") Swatches(f.color2) { c -> step { it.copy(color2 = c) } }
        }
        ToggleRow(stringResource(R.string.ta_frame_shadow), f.shadow) { on -> step { it.copy(shadow = on) } }
    }
}

/** Digits-only width x height fields; both must be set (1..20000) before they change the ratio. */
@Composable
private fun CustomSize(aspectW: Int, aspectH: Int, onChange: (Int, Int) -> Unit) {
    var w by remember(aspectW) { mutableStateOf(if (aspectW > 0) aspectW.toString() else "") }
    var h by remember(aspectH) { mutableStateOf(if (aspectH > 0) aspectH.toString() else "") }
    fun push(nw: String, nh: String) {
        val a = nw.toIntOrNull()
        val b = nh.toIntOrNull()
        if (a != null && b != null && a > 0 && b > 0) onChange(a.coerceIn(1, MAX_DIM), b.coerceIn(1, MAX_DIM))
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.ta_frame_custom), style = MaterialTheme.typography.labelMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val keys = KeyboardOptions(keyboardType = KeyboardType.Number)
            OutlinedTextField(
                value = w, onValueChange = { v -> val d = v.filter(Char::isDigit).take(5); w = d; push(d, h) },
                label = { Text(stringResource(R.string.ta_frame_width_px)) }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f),
            )
            Text("×")
            OutlinedTextField(
                value = h, onValueChange = { v -> val d = v.filter(Char::isDigit).take(5); h = d; push(w, d) },
                label = { Text(stringResource(R.string.ta_frame_height_px)) }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Swatches(selected: Long, onPick: (Long) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (c in SWATCHES) {
            val on = c == selected
            Box(
                Modifier
                    .size(32.dp)
                    .background(Color(c.toInt()), CircleShape)
                    .border(BorderStroke(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline), CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}
