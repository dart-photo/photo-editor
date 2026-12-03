package app.lumen.editor.ui.editor.tools

import app.lumen.editor.ui.i18n.Strings
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import app.lumen.editor.ui.common.rememberPhotoPicker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.CutoutState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import kotlinx.coroutines.launch

private val SWATCHES = listOf(0xFFFFFFFFL, 0xFF000000L, 0xFFE53935L, 0xFFFFB300L, 0xFF43A047L, 0xFF1E88E5L)

internal val OUTLINE_STYLES = listOf("solid", "dashed", "glow", "double", "pencil", "dots")

@StringRes
internal fun outlineStyleLabel(id: String): Int = when (id) {
    "dashed" -> R.string.ta_cutout_outline_dashed
    "glow" -> R.string.ta_cutout_outline_glow
    "double" -> R.string.ta_cutout_outline_double
    "pencil" -> R.string.ta_cutout_outline_pencil
    "dots" -> R.string.ta_cutout_outline_dots
    else -> R.string.ta_cutout_outline_solid
}

/** Black, dark grey, brown, navy, white. */
internal val SHADOW_SWATCHES = listOf(0xFF000000L, 0xFF424242L, 0xFF5D4037L, 0xFF1A237EL, 0xFFFFFFFFL)

/** Panel sections: many controls on a fixed-height panel, so one section shows at a time. */
internal enum class CutoutGroup(@StringRes val label: Int) {
    Cut(R.string.ta_cutout_group_cut), Edge(R.string.ta_cutout_group_edge), Background(R.string.ta_cutout_group_background),
    Outline(R.string.ta_cutout_group_outline), Shadow(R.string.ta_cutout_group_shadow),
}

@StringRes
private fun backgroundLabel(id: String): Int = when (id) {
    "keep" -> R.string.ta_cutout_bg_keep
    "transparent" -> R.string.ta_cutout_bg_transparent
    "image" -> R.string.mont_bg_image
    "color" -> R.string.ta_color
    "gradient" -> R.string.ta_gradient
    else -> R.string.ta_blur
}

@Composable
private fun SwatchRow(selected: Long, label: String, colors: List<Long> = SWATCHES, onPick: (Long) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        colors.forEach { argb ->
            val on = argb == selected
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .semantics {
                        role = Role.RadioButton
                        this.selected = on
                        contentDescription = "$label ${"%06X".format(argb and 0xFFFFFF)}"
                    }
                    .clickable { onPick(argb) },
            )
        }
    }
}

/** Background removal: run the model, refine with brushes and edge sliders, pick the new background, outline and shadow. */
@Composable
fun CutoutPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit, autoAddPicture: Boolean = false, pasted: PastedPictures? = null) {
    val c = state.cutout
    val hasMask = vm.cutoutMask != null
    val busy = vm.cutoutBusy
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var stickerBusy by remember { mutableStateOf(false) }
    var productOpen by remember { mutableStateOf(false) }
    if (productOpen) ProductDialog(vm, onStatus = { status = it }, onDismiss = { productOpen = false })
    var addBusy by remember { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf(CutoutGroup.Cut) }
    // System picker: no storage permission needed.
    val picker = rememberPhotoPicker { uris ->
        val uri = uris.firstOrNull()
        if (uri != null) {
            addBusy = true
            scope.launch {
                status = try {
                    CutoutActions.addCutoutPicture(context, vm, uri)
                } finally {
                    addBusy = false
                }
            }
        }
    }

    // "Nền: Ảnh": pick the photo that goes behind the subject.
    val bgPicker = rememberPhotoPicker { uris ->
        val uri = uris.firstOrNull()
        if (uri != null) scope.launch {
            status = runCatching { vm.setBackgroundImage(uri) }.fold({ null }, { Strings.t(R.string.mont_bg_failed) })
        }
    }
    // Opened from Home "Ghép tách nền": go straight to picking the first photo to cut out.
    var autoAdded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoAddPicture) {
        if (autoAddPicture && !autoAdded) {
            autoAdded = true
            picker.launch()
        }
    }
    val addPictureButton: @Composable () -> Unit = {
        OutlinedButton(onClick = { picker.launch() }, enabled = !stickerBusy && !busy && !addBusy) { Text(stringResource(R.string.ta_cutout_add_picture)) }
        OutlinedButton(onClick = {
            addBusy = true
            scope.launch {
                status = try {
                    CutoutActions.pasteFromClipboard(context, vm)
                } finally {
                    addBusy = false
                }
            }
        }, enabled = !stickerBusy && !busy && !addBusy) { Text(stringResource(R.string.clip_paste)) }
    }

    fun edit(transform: (CutoutState) -> CutoutState) = vm.update { s -> s.copy(cutout = transform(s.cutout)) }
    fun step(transform: (CutoutState) -> CutoutState) = vm.applyStep { s -> s.copy(cutout = transform(s.cutout)) }

    Column(
        // Fixed height: the content changes with the mask state and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (pasted != null) PastedPictureBar(state, pasted, vm)
        if (pasted?.mode != null) return@Column
        if (!hasMask) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { vm.runCutout("auto") }, enabled = !busy) { Text(stringResource(R.string.ta_auto)) }
                OutlinedButton(onClick = { vm.runCutout("subject") }, enabled = !busy) { Text(stringResource(R.string.ta_cutout_subject)) }
                OutlinedButton(onClick = { vm.runCutout("portrait") }, enabled = !busy) { Text(stringResource(R.string.ta_cutout_portrait)) }
                OutlinedButton(onClick = { onBrush(brush.copy(brush = TAP_BRUSH)) }, enabled = !busy) { Text(stringResource(R.string.tap_select)) }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            // Pasting a cut-out from another photo does not need this photo to be cut first.
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                addPictureButton()
                if (addBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }
            Text(stringResource(R.string.mont_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            if (isTapBrush(brush.brush)) {
                Text(
                    stringResource(if (busy) R.string.tap_analysing else R.string.tap_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Text(
                stringResource(R.string.ta_on_device_note),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CutoutGroup.entries.forEach { g ->
                FilterChip(selected = group == g, onClick = {
                    group = g
                    // A stray tap on another page must not start a selection.
                    if (g != CutoutGroup.Cut && isTapBrush(brush.brush)) onBrush(brush.copy(brush = "solid"))
                }, label = { Text(stringResource(g.label)) })
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }

        when (group) {
            CutoutGroup.Cut -> {
                Text(stringResource(R.string.clip_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tapOn = isTapBrush(brush.brush)
                    val id = if (tapOn) "" else cutoutStrokeBrush(brush.brush)
                    FilterChip(selected = tapOn, onClick = { onBrush(brush.copy(brush = TAP_BRUSH)) }, label = { Text(stringResource(R.string.tap_select)) })
                    FilterChip(selected = id == "solid", onClick = { onBrush(brush.copy(brush = "solid")) }, label = { Text(stringResource(R.string.ta_cutout_brush_add)) })
                    FilterChip(selected = id == "quick", onClick = { onBrush(brush.copy(brush = "quick")) }, label = { Text(stringResource(R.string.ta_cutout_brush_quick)) })
                    FilterChip(selected = id == "eraser", onClick = { onBrush(brush.copy(brush = "eraser")) }, label = { Text(stringResource(R.string.ta_cutout_brush_erase)) })
                }
                if (isTapBrush(brush.brush)) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(selected = brush.brush == TAP_BRUSH, onClick = { onBrush(brush.copy(brush = TAP_BRUSH)) }, label = { Text(stringResource(R.string.tap_add)) })
                        FilterChip(selected = brush.brush == TAP_REMOVE_BRUSH, onClick = { onBrush(brush.copy(brush = TAP_REMOVE_BRUSH)) }, label = { Text(stringResource(R.string.tap_remove)) })
                        OutlinedButton(onClick = { vm.samUndoPoint() }, enabled = !busy && c.tapPoints.isNotEmpty()) { Text(stringResource(R.string.tap_undo_point)) }
                    }
                    Text(
                        stringResource(if (busy) R.string.tap_analysing else R.string.tap_hint),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                } else {
                    LabeledSlider(stringResource(R.string.ta_brush_size), brush.width, 0.01f..0.2f, { v -> onBrush(brush.copy(width = v)) }, {}, reset = 0.05f)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.ta_cutout_invert), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = c.invert, onCheckedChange = { on -> step { it.copy(invert = on) } })
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = { vm.runCutout("auto") }, enabled = !busy) { Text(stringResource(R.string.ta_cutout_recut)) }
                    OutlinedButton(onClick = {
                        step { it.copy(strokes = emptyList(), feather = 0.2f, shift = 0f, invert = false, edgeSmooth = 0f, hairRefine = 0f) }
                    }) { Text(stringResource(R.string.ta_cutout_reset_refine)) }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            stickerBusy = true
                            scope.launch {
                                status = try {
                                    CutoutActions.makeSticker(context, vm)
                                } catch (e: Exception) {
                                    Strings.t(R.string.ta_cutout_sticker_failed)
                                } finally {
                                    stickerBusy = false
                                }
                            }
                        },
                        enabled = !stickerBusy && !busy && !addBusy,
                    ) { Text(stringResource(R.string.ta_cutout_make_sticker)) }
                    OutlinedButton(onClick = { productOpen = true }, enabled = !busy && vm.cutoutMask != null) { Text(stringResource(R.string.ta_cutout_product)) }
                    addPictureButton()
                    if (stickerBusy || addBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            CutoutGroup.Edge -> {
                LabeledSlider(stringResource(R.string.ta_edge_softness), c.feather, 0f..1f, { v -> edit { it.copy(feather = v) } }, vm::commit, reset = 0.2f)
                LabeledSlider(stringResource(R.string.ta_cutout_grow_shrink), c.shift, -1f..1f, { v -> edit { it.copy(shift = v) } }, vm::commit)
                LabeledSlider(stringResource(R.string.ta_cutout_smooth_edge), c.edgeSmooth, 0f..1f, { v -> edit { it.copy(edgeSmooth = v) } }, vm::commit)
                LabeledSlider(stringResource(R.string.ta_cutout_refine_hair), c.hairRefine, 0f..1f, { v -> edit { it.copy(hairRefine = v) } }, vm::commit)
            }
            CutoutGroup.Background -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("keep", "image", "transparent", "color", "gradient", "blur").forEach { id ->
                        FilterChip(
                            selected = c.background == id,
                            onClick = { if (id == "image" && c.bgImage == null) bgPicker.launch() else step { it.copy(background = id) } },
                            label = { Text(stringResource(backgroundLabel(id))) },
                        )
                    }
                }
                when (c.background) {
                    "color" -> SwatchRow(c.color, stringResource(R.string.ta_cutout_bg_color)) { v -> step { it.copy(color = v) } }
                    "gradient" -> {
                        SwatchRow(c.color, stringResource(R.string.ta_cutout_start_color)) { v -> step { it.copy(color = v) } }
                        SwatchRow(c.color2, stringResource(R.string.ta_cutout_end_color)) { v -> step { it.copy(color2 = v) } }
                        LabeledSlider(stringResource(R.string.ta_cutout_direction), c.angle, 0f..360f, { v -> edit { it.copy(angle = v) } }, vm::commit, reset = 90f, scale = 1f, unit = "°")
                    }
                    "blur" -> LabeledSlider(stringResource(R.string.ta_blur_amount), c.blur, 0f..1f, { v -> edit { it.copy(blur = v) } }, vm::commit, reset = 0.6f)
                    "image" -> {
                        OutlinedButton(onClick = { bgPicker.launch() }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.mont_bg_change)) }
                        LabeledSlider(stringResource(R.string.mont_bg_zoom), c.bgScale, 1f..4f, { v -> edit { it.copy(bgScale = v) } }, vm::commit, reset = 1f, scale = 100f, unit = "%")
                        LabeledSlider(stringResource(R.string.mont_bg_x), c.bgX, -1f..1f, { v -> edit { it.copy(bgX = v) } }, vm::commit)
                        LabeledSlider(stringResource(R.string.mont_bg_y), c.bgY, -1f..1f, { v -> edit { it.copy(bgY = v) } }, vm::commit)
                    }
                }
            }
            CutoutGroup.Outline -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OUTLINE_STYLES.forEach { id ->
                        FilterChip(selected = c.outlineStyle == id, onClick = { step { it.copy(outlineStyle = id) } }, label = { Text(stringResource(outlineStyleLabel(id))) })
                    }
                }
                LabeledSlider(stringResource(R.string.ta_cutout_group_outline), c.outlineWidth, 0f..1f, { v -> edit { it.copy(outlineWidth = v) } }, vm::commit)
                if (c.outlineWidth > 0f) SwatchRow(c.outlineColor, stringResource(R.string.ta_cutout_outline_color)) { v -> step { it.copy(outlineColor = v) } }
                LabeledSlider(stringResource(R.string.ta_cutout_outline2), c.outline2Width, 0f..1f, { v -> edit { it.copy(outline2Width = v) } }, vm::commit)
                if (c.outline2Width > 0f) SwatchRow(c.outline2Color, stringResource(R.string.ta_cutout_outline2_color)) { v -> step { it.copy(outline2Color = v) } }
            }
            CutoutGroup.Shadow -> {
                LabeledSlider(stringResource(R.string.ta_cutout_group_shadow), c.shadow, 0f..1f, { v -> edit { it.copy(shadow = v) } }, vm::commit)
                if (c.shadow > 0f) {
                    LabeledSlider(stringResource(R.string.ta_cutout_shadow_softness), c.shadowBlur, 0f..1f, { v -> edit { it.copy(shadowBlur = v) } }, vm::commit, reset = 0.5f)
                    LabeledSlider(stringResource(R.string.ta_cutout_shadow_x), c.shadowX, -0.05f..0.05f, { v -> edit { it.copy(shadowX = v) } }, vm::commit, reset = 0.01f)
                    LabeledSlider(stringResource(R.string.ta_cutout_shadow_y), c.shadowY, -0.05f..0.05f, { v -> edit { it.copy(shadowY = v) } }, vm::commit, reset = 0.015f)
                    SwatchRow(c.shadowColor, stringResource(R.string.ta_cutout_shadow_color), SHADOW_SWATCHES) { v -> step { it.copy(shadowColor = v) } }
                }
            }
        }
        status?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
    }
}

/** Pasted-picture controls of the cut-out tool, hoisted to EditorScreen because the overlays live there. */
class PastedPictures(
    val mode: String?,
    val eraseWidth: Float,
    val selected: String?,
    val onMode: (String?) -> Unit,
    val onEraseWidth: (Float) -> Unit,
    val onSelect: (String?) -> Unit,
)

/**
 * "Ảnh đã thêm": shown once a cut-out picture is pasted. Dời & phóng to = drag, pinch to resize, twist to turn;
 * Tẩy = erase parts of it with a brush; Xong = back to cutting this photo. Undo covers both.
 */
@Composable
private fun PastedPictureBar(state: EditState, p: PastedPictures, vm: EditorViewModel) {
    val pictures = state.layers.filterIsInstance<app.lumen.editor.model.ImageLayer>()
    if (pictures.isEmpty()) {
        if (p.mode != null) LaunchedEffect(Unit) { p.onMode(null) }
        return
    }
    fun enter(mode: String) {
        // Act on the selected picture, or on the last one pasted.
        if (pictures.none { it.id == p.selected }) p.onSelect(pictures.last().id)
        p.onMode(mode)
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.pasted_title), style = MaterialTheme.typography.labelLarge)
        FilterChip(selected = p.mode == "move", onClick = { enter("move") }, label = { Text(stringResource(R.string.pasted_move)) })
        FilterChip(selected = p.mode == "erase", onClick = { enter("erase") }, label = { Text(stringResource(R.string.pasted_erase)) })
        FilterChip(selected = p.mode == "tone", onClick = { enter("tone") }, label = { Text(stringResource(R.string.pasted_tone)) })
        if (p.mode != null) FilterChip(selected = false, onClick = { p.onMode(null) }, label = { Text(stringResource(R.string.pasted_done)) })
    }
    // Up / down among all layers (text, stickers, other pictures) for the picture being adjusted.
    val sel = p.selected
    if (p.mode != null && sel != null) app.lumen.editor.engine.LayerMath.stackPosition(state.layers, sel)?.let { pos ->
        app.lumen.editor.ui.common.StackOrderRow(
            pos,
            onRaise = { vm.applyStep { s -> s.copy(layers = app.lumen.editor.engine.LayerMath.raise(s.layers, sel)) } },
            onLower = { vm.applyStep { s -> s.copy(layers = app.lumen.editor.engine.LayerMath.lower(s.layers, sel)) } },
        )
    }
    when (p.mode) {
        "tone" -> (state.layers.firstOrNull { it.id == p.selected } as? app.lumen.editor.model.ImageLayer)?.let { PictureToneControls(it, vm) }
        "move" -> Text(stringResource(R.string.pasted_move_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        "erase" -> {
            Text(stringResource(R.string.pasted_erase_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pasted_brush), style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.Slider(value = p.eraseWidth, onValueChange = p.onEraseWidth, valueRange = 0.015f..0.15f, modifier = Modifier.weight(1f).padding(start = 12.dp).systemGestureExclusion())
            }
        }
    }
}
