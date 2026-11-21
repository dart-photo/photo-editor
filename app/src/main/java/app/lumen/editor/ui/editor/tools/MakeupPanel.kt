package app.lumen.editor.ui.editor.tools

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.lumen.editor.data.ImageIO
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupState
import app.lumen.editor.model.MakeupStroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** Reference photos for copy makeup only need the face: decode small. */
private const val COPY_REF_SIDE = 1024

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Swatch(argb: Long, selected: Boolean, index: Int, onClick: () -> Unit) {
    val desc = stringResource(R.string.tb_makeup_color_n, index + 1)
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(argb.toInt()))
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClickLabel = stringResource(R.string.tb_pick_color), onClick = onClick)
            .semantics { contentDescription = desc },
    )
}

/**
 * Makeup panel (04 §4.1): looks, per-item editors, moles and the makeup pen. [ui] and [selected] are hoisted in the editor
 * screen so the overlay sees the same group, pen and selected mole; [selected] is the face index shared with the face tool.
 */
@Composable
fun MakeupPanel(
    state: EditState,
    vm: EditorViewModel,
    uiIn: MakeupUi,
    onUi: (MakeupUi) -> Unit,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val faces = vm.faces
    // Male mode (13 B8) offers only some groups; a hidden group falls back to foundation.
    val male = faces != null && state.face.edits.firstOrNull { it.index == selected.coerceIn(0, (faces.size - 1).coerceAtLeast(0)) }?.male == true
    val groups = makeupGroups(male)
    val ui = if (uiIn.group in groups) uiIn else uiIn.copy(group = MakeupGroup.Foundation, slot = 0, picking = false, mole = null)
    LaunchedEffect(ui.group, uiIn.group) { if (ui.group != uiIn.group) onUi(ui) }
    val busy = vm.faceBusy
    // Opening the tool finds the faces right away (on the device); the button stays for a retry.
    // Keyed on the photo: the tool can open before the photo has loaded (straight from Home).
    val photoReady = vm.preview != null
    LaunchedEffect(photoReady) { if (photoReady && state.face.dataId == null && vm.faces == null && !vm.faceBusy) vm.detectFaces() }

    Column(
        // Fixed height: the content changes with the group and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (faces == null) {
            val findingDesc = stringResource(R.string.tb_makeup_finding_faces)
            ChipRow {
                OutlinedButton(onClick = { vm.detectFaces() }, enabled = !busy) { Text(stringResource(R.string.tb_makeup_find_faces)) }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = findingDesc }, strokeWidth = 2.dp)
            }
            Text(
                stringResource(R.string.tb_makeup_need_faces),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            PenGroup(state, vm, ui, onUi)
            return@Column
        }

        val sel = selected.coerceIn(0, (faces.size - 1).coerceAtLeast(0))
        val mk = faceMakeup(state.face.edits, sel)
        val tooSmall = faces.getOrNull(sel)?.tooSmall == true

        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        // 13 B9: reference face from the system photo picker, decoded small, then measured by the view model.
        val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                runCatching { ImageIO.decodeUri(context, uri, COPY_REF_SIDE) }
                    .onSuccess { vm.copyMakeup(it, sel) }
                    .onFailure { Toast.makeText(context, Strings.t(R.string.hs_copy_unreadable), Toast.LENGTH_SHORT).show() }
            }
        }

        fun edit(t: (Makeup) -> Makeup) = vm.update { s ->
            s.copy(face = s.face.copy(edits = withEdit(s.face.edits, sel) { it.copy(makeup = t(it.makeup)) }))
        }
        fun step(t: (Makeup) -> Makeup) = vm.applyStep { s ->
            s.copy(face = s.face.copy(edits = withEdit(s.face.edits, sel) { it.copy(makeup = t(it.makeup)) }))
        }

        // Face picker and copy-to-all.
        ChipRow {
            faces.forEachIndexed { i, f ->
                FilterChip(
                    selected = i == sel,
                    onClick = { onUi(ui.copy(mole = null)); onSelect(i) },
                    label = { Text(stringResource(if (f.tooSmall) R.string.tb_makeup_face_small_n else R.string.tb_makeup_face_n, i + 1)) },
                )
            }
            if (faces.size > 1) {
                OutlinedButton(
                    onClick = {
                        vm.applyStep { s ->
                            // Faces never edited have no entry yet; give each one so the copy reaches them.
                            val all = faces.indices.fold(s.face.edits) { acc, i -> withEdit(acc, i) { it } }
                            s.copy(face = s.face.copy(edits = applyMakeupToAll(all, faceMakeup(s.face.edits, sel))))
                        }
                    },
                    enabled = !tooSmall,
                ) { Text(stringResource(R.string.tb_makeup_apply_all)) }
            }
        }

        // Group picker: 16 groups would fill the panel if wrapped, so this row scrolls sideways.
        ChipRow {
            groups.forEach { g ->
                FilterChip(
                    selected = ui.group == g,
                    onClick = { onUi(ui.copy(group = g, slot = 0, picking = false)) },
                    label = { Text(stringResource(g.label)) },
                )
            }
        }

        // The pen paints on the photo, not on a face, so a tiny face does not matter.
        if (ui.group == MakeupGroup.Pen) {
            PenGroup(state, vm, ui, onUi)
            return@Column
        }
        if (tooSmall) {
            Text(stringResource(R.string.tb_makeup_face_too_small), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            return@Column
        }

        when (ui.group) {
            MakeupGroup.Looks -> {
                ChipRow {
                    MAKEUP_LOOKS.forEach { look ->
                        FilterChip(
                            selected = mk.look == look.id,
                            onClick = { step { applyLook(it, look.id, if (it.look.isNotEmpty() && it.lookLevel > 0f) it.lookLevel else 0.8f) } },
                            label = { Text(stringResource(look.label)) },
                        )
                    }
                }
                if (mk.look.isNotEmpty()) {
                    LabeledSlider(stringResource(R.string.tb_makeup_level), mk.lookLevel, 0f..1f, { v -> edit { applyLook(it, it.look, v) } }, vm::commit, reset = 0.8f)
                }
                ChipRow {
                    OutlinedButton(
                        onClick = { step { clearItems(it) } },
                        enabled = mk.look.isNotEmpty() || mk.items().any { it.amount > 0f },
                    ) { Text(stringResource(R.string.tb_makeup_remove)) }
                    OutlinedButton(
                        onClick = { refPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !vm.copyMakeupBusy,
                    ) { Text(stringResource(R.string.hs_copy_makeup)) }
                    if (vm.copyMakeupBusy) {
                        val copyDesc = stringResource(R.string.hs_copy_busy)
                        CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = copyDesc }, strokeWidth = 2.dp)
                    }
                }
                Text(stringResource(R.string.hs_copy_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            }

            MakeupGroup.Moles -> MoleGroup(mk, ui, onUi, ::edit, ::step, vm)
            MakeupGroup.Pen -> Unit
            else -> ItemGroup(mk, ui, onUi, ::edit, ::step, vm)
        }
    }
}

/** Style, colour (with eyedropper), finish, amount of one item. */
@Composable
private fun ItemGroup(
    mk: Makeup,
    ui: MakeupUi,
    onUi: (MakeupUi) -> Unit,
    edit: ((Makeup) -> Makeup) -> Unit,
    step: ((Makeup) -> Makeup) -> Unit,
    vm: EditorViewModel,
) {
    val g = ui.group
    val item = g.get?.invoke(mk) ?: return
    val slot = ui.slot.coerceIn(0, (g.slots.size - 1).coerceAtLeast(0))

    if (g.styles.size > 1) {
        ChipRow {
            g.styles.forEach { (id, label) ->
                FilterChip(
                    selected = item.style == id || (item.style.isEmpty() && id == g.styles.first().first),
                    onClick = { step { pickStyle(it, g, id) } },
                    label = { Text(stringResource(label)) },
                )
            }
        }
    }
    if (g.slots.isNotEmpty()) {
        ChipRow {
            g.slots.forEachIndexed { i, label ->
                FilterChip(selected = slot == i, onClick = { onUi(ui.copy(slot = i)) }, label = { Text(stringResource(label)) })
            }
        }
    }
    if (g.colors.isNotEmpty()) {
        val current = slotColor(item, slot, g.colors)
        ChipRow {
            g.colors.forEachIndexed { i, c -> Swatch(c, selected = c == current, index = i) { step { pickColor(it, g, slot, c) } } }
            FilterChip(selected = ui.picking, onClick = { onUi(ui.copy(picking = !ui.picking)) }, label = { Text(stringResource(R.string.tb_makeup_eyedropper)) })
        }
        if (ui.picking) {
            Text(stringResource(R.string.tb_makeup_pick_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
    if (g.finishes.isNotEmpty()) {
        ChipRow {
            g.finishes.forEach { (id, label) ->
                FilterChip(
                    selected = item.finish == id || (item.finish.isEmpty() && id == g.finishes.first().first),
                    onClick = { step { pickFinish(it, g, id) } },
                    label = { Text(stringResource(label)) },
                )
            }
        }
    }
    LabeledSlider(stringResource(R.string.tb_strength), item.amount, 0f..1f, { v -> edit { setAmount(it, g, v) } }, vm::commit, reset = 0.6f)
    ChipRow { OutlinedButton(onClick = { step { setAmount(it, g, 0f) } }, enabled = item.amount > 0f) { Text(stringResource(R.string.tb_makeup_off)) } }
}

/** Add, pick, resize and delete moles / freckles; moving is a drag on the photo. */
@Composable
private fun MoleGroup(
    mk: Makeup,
    ui: MakeupUi,
    onUi: (MakeupUi) -> Unit,
    edit: ((Makeup) -> Makeup) -> Unit,
    step: ((Makeup) -> Makeup) -> Unit,
    vm: EditorViewModel,
) {
    val idx = ui.mole?.takeIf { it in mk.moles.indices }
    ChipRow {
        OutlinedButton(onClick = { val n = mk.moles.size; step { addMole(it, "mole") }; onUi(ui.copy(mole = n)) }) { Text(stringResource(R.string.tb_makeup_add_mole)) }
        OutlinedButton(onClick = { val n = mk.moles.size; step { addMole(it, "freckles") }; onUi(ui.copy(mole = n)) }) { Text(stringResource(R.string.tb_makeup_add_freckles)) }
    }
    if (mk.moles.isNotEmpty()) {
        ChipRow {
            mk.moles.forEachIndexed { i, m ->
                FilterChip(
                    selected = i == idx,
                    onClick = { onUi(ui.copy(mole = i)) },
                    label = { Text(stringResource(if (m.kind == "freckles") R.string.tb_makeup_freckles_n else R.string.tb_makeup_mole_n, i + 1)) },
                )
            }
        }
        Text(stringResource(R.string.tb_makeup_drag_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    }
    val mole = idx?.let { mk.moles[it] } ?: return
    val i = idx
    val range = if (mole.kind == "freckles") 0.2f..1.6f else 0.01f..0.12f
    LabeledSlider(stringResource(R.string.tb_size), mole.size, range, { v -> edit { updateMole(it, i) { m -> m.copy(size = v) } } }, vm::commit, reset = if (mole.kind == "freckles") 0.9f else 0.04f)
    LabeledSlider(stringResource(R.string.tb_strength), mole.amount, 0f..1f, { v -> edit { updateMole(it, i) { m -> m.copy(amount = v) } } }, vm::commit, reset = 0.8f)
    ChipRow { OutlinedButton(onClick = { step { removeMole(it, i) }; onUi(ui.copy(mole = null)) }) { Text(stringResource(R.string.tb_delete)) } }
}

/** Makeup pen: type, colour (with eyedropper), size, opacity, softness, glitter, undo last stroke, clear. */
@Composable
private fun PenGroup(state: EditState, vm: EditorViewModel, ui: MakeupUi, onUi: (MakeupUi) -> Unit) {
    val pen = ui.pen
    fun set(t: (MakeupStroke) -> MakeupStroke) = onUi(ui.copy(pen = t(pen)))

    ChipRow {
        PEN_TYPES.forEach { (id, label) ->
            FilterChip(selected = pen.pen == id, onClick = { onUi(ui.copy(pen = setPenType(pen, id), picking = false)) }, label = { Text(stringResource(label)) })
        }
    }
    val palette = penPalette(pen.pen)
    if (palette.isNotEmpty()) {
        ChipRow {
            palette.forEachIndexed { i, c -> Swatch(c, selected = c == pen.color, index = i) { set { it.copy(color = c) } } }
            FilterChip(selected = ui.picking, onClick = { onUi(ui.copy(picking = !ui.picking)) }, label = { Text(stringResource(R.string.tb_makeup_eyedropper)) })
        }
        if (ui.picking) {
            Text(stringResource(R.string.tb_makeup_pick_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
    LabeledSlider(stringResource(R.string.tb_brush_size), pen.width, 0.005f..0.15f, { v -> set { it.copy(width = v) } }, {}, reset = 0.03f)
    LabeledSlider(stringResource(R.string.tb_opacity), pen.opacity, 0f..1f, { v -> set { it.copy(opacity = v) } }, {}, reset = 0.6f)
    LabeledSlider(stringResource(R.string.tb_softness), pen.softness, 0f..1f, { v -> set { it.copy(softness = v) } }, {}, reset = 0.6f)
    if (pen.pen != "eraser") {
        LabeledSlider(stringResource(R.string.tb_makeup_glitter), pen.grain, 0f..1f, { v -> set { it.copy(grain = v) } }, {})
    }
    val strokes = state.makeup.strokes
    ChipRow {
        OutlinedButton(onClick = { vm.applyStep { s -> s.copy(makeup = removeLastStroke(s.makeup)) } }, enabled = strokes.isNotEmpty()) { Text(stringResource(R.string.tb_undo_stroke)) }
        OutlinedButton(onClick = { vm.applyStep { s -> s.copy(makeup = MakeupState()) } }, enabled = strokes.isNotEmpty()) { Text(stringResource(R.string.tb_clear_all)) }
    }
}
