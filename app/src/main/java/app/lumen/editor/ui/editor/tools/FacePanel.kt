package app.lumen.editor.ui.editor.tools

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.TextLayer
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import java.util.UUID

private val GROUPS = listOf(
    R.string.ta_face_group_auto, R.string.ta_face_group_skin, R.string.ta_face_group_blemish,
    R.string.ta_face_group_eyes, R.string.ta_face_group_shape, R.string.ta_face_group_fill, R.string.ta_face_group_cover,
)
private const val GROUP_SHAPE = 4
private const val GROUP_FILL = 5
private val GROUP_COVER = GROUPS.lastIndex

private class FaceSlider(@StringRes val label: Int, val signed: Boolean, val get: (FaceEdit) -> Float, val set: (FaceEdit, Float) -> FaceEdit)

private val SKIN = listOf(
    FaceSlider(R.string.ta_face_smooth, false, { it.smooth }, { e, v -> e.copy(smooth = v) }),
    FaceSlider(R.string.ta_face_even, false, { it.even }, { e, v -> e.copy(even = v) }),
    FaceSlider(R.string.ta_face_tone, true, { it.tone }, { e, v -> e.copy(tone = v) }),
    FaceSlider(R.string.ta_adjust_texture, false, { it.texture }, { e, v -> e.copy(texture = v) }),
)
private val LINES = listOf(
    FaceSlider(R.string.ta_face_smile_lines, false, { it.smileLines }, { e, v -> e.copy(smileLines = v) }),
    FaceSlider(R.string.ta_face_mouth_lines, false, { it.mouthLines }, { e, v -> e.copy(mouthLines = v) }),
    FaceSlider(R.string.ta_face_wrinkles, false, { it.wrinkles }, { e, v -> e.copy(wrinkles = v) }),
    FaceSlider(R.string.ta_face_neck_lines, false, { it.neckLines }, { e, v -> e.copy(neckLines = v) }),
)
private val EYES_TEETH = listOf(
    FaceSlider(R.string.ta_face_eye_bright, false, { it.eyeBright }, { e, v -> e.copy(eyeBright = v) }),
    FaceSlider(R.string.ta_face_dark_circles, false, { it.darkCircles }, { e, v -> e.copy(darkCircles = v) }),
    FaceSlider(R.string.ta_face_eye_bags, false, { it.eyeBags }, { e, v -> e.copy(eyeBags = v) }),
    FaceSlider(R.string.ta_face_tear_trough, false, { it.tearTrough }, { e, v -> e.copy(tearTrough = v) }),
    FaceSlider(R.string.ta_face_teeth, false, { it.teeth }, { e, v -> e.copy(teeth = v) }),
)
private val SHAPE = listOf(
    FaceSlider(R.string.ta_face_slim, true, { it.slim }, { e, v -> e.copy(slim = v) }),
    FaceSlider(R.string.ta_face_jaw, true, { it.jaw }, { e, v -> e.copy(jaw = v) }),
    FaceSlider(R.string.ta_face_chin, true, { it.chin }, { e, v -> e.copy(chin = v) }),
    FaceSlider(R.string.ta_face_forehead, true, { it.forehead }, { e, v -> e.copy(forehead = v) }),
    FaceSlider(R.string.ta_face_hairline, true, { it.hairline }, { e, v -> e.copy(hairline = v) }),
    FaceSlider(R.string.ta_face_eye_size, true, { it.eyeSize }, { e, v -> e.copy(eyeSize = v) }),
    FaceSlider(R.string.ta_face_eye_distance, true, { it.eyeDistance }, { e, v -> e.copy(eyeDistance = v) }),
    FaceSlider(R.string.ta_face_nose, true, { it.nose }, { e, v -> e.copy(nose = v) }),
    FaceSlider(R.string.ta_face_mouth, true, { it.mouth }, { e, v -> e.copy(mouth = v) }),
    FaceSlider(R.string.ta_face_symmetry, false, { it.symmetry }, { e, v -> e.copy(symmetry = v) }),
)
private val FILL = listOf(
    FaceSlider(R.string.ta_face_plump, false, { it.plump }, { e, v -> e.copy(plump = v) }),
    FaceSlider(R.string.ta_face_lift, false, { it.lift }, { e, v -> e.copy(lift = v) }),
    FaceSlider(R.string.ta_face_cheeks, false, { it.cheeks }, { e, v -> e.copy(cheeks = v) }),
    FaceSlider(R.string.ta_face_forehead_fill, false, { it.foreheadFill }, { e, v -> e.copy(foreheadFill = v) }),
    FaceSlider(R.string.ta_face_double_chin, false, { it.doubleChin }, { e, v -> e.copy(doubleChin = v) }),
)

/** Face panel: detection, face picker, auto beauty, skin, eyes & teeth, reshape, cover faces. [selected] = face index. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FacePanel(state: EditState, vm: EditorViewModel, selected: Int, onSelect: (Int) -> Unit) {
    val faces = vm.faces
    val busy = vm.faceBusy
    var group by rememberSaveable { mutableIntStateOf(0) }
    val findingDesc = stringResource(R.string.ta_face_searching)
    val spotsDesc = stringResource(R.string.ta_face_finding_spots)
    // Opening the tool finds the faces right away (on the device); the button stays for a retry.
    // Keyed on the photo: the tool can open before the photo has loaded (straight from Home).
    val photoReady = vm.preview != null
    LaunchedEffect(photoReady) { if (photoReady && state.face.dataId == null && vm.faces == null && !vm.faceBusy) vm.detectFaces() }

    Column(
        // Fixed height: the content changes with the detection state and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (faces == null) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { vm.detectFaces() }, enabled = !busy) { Text(stringResource(R.string.ta_face_find)) }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = findingDesc }, strokeWidth = 2.dp)
            }
            Text(
                stringResource(R.string.ta_on_device_note),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }

        val sel = selected.coerceIn(0, (faces.size - 1).coerceAtLeast(0))
        val edit = state.face.edits.firstOrNull { it.index == sel } ?: FaceEdit(index = sel)
        val tooSmall = faces.getOrNull(sel)?.tooSmall == true

        fun edit(transform: (FaceEdit) -> FaceEdit) =
            vm.update { s -> s.copy(face = s.face.copy(edits = withEdit(s.face.edits, sel, transform))) }
        fun step(transform: (FaceEdit) -> FaceEdit) =
            vm.applyStep { s -> s.copy(face = s.face.copy(edits = withEdit(s.face.edits, sel, transform))) }

        // Face picker.
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            faces.forEachIndexed { i, f ->
                FilterChip(
                    selected = i == sel,
                    onClick = { onSelect(i) },
                    label = { Text(stringResource(if (f.tooSmall) R.string.ta_face_n_small else R.string.ta_face_n, i + 1)) },
                )
            }
            if (faces.size > 1) {
                OutlinedButton(
                    onClick = { vm.applyStep { s -> s.copy(face = s.face.copy(edits = applyToAll(s.face.edits, edit))) } },
                    enabled = !tooSmall,
                ) { Text(stringResource(R.string.ta_face_apply_all)) }
            }
        }

        // Group picker: wraps so every group is visible without scrolling sideways.
        FlowRow(
            Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GROUPS.forEachIndexed { i, label -> FilterChip(selected = group == i, onClick = { group = i }, label = { Text(stringResource(label)) }) }
        }

        // Covering works on any face, even one too small to retouch.
        if (group == GROUP_COVER) {
            CoverGroup(state, vm, faces)
            return@Column
        }
        if (tooSmall) {
            Text(stringResource(R.string.ta_face_too_small), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            return@Column
        }

        @Composable
        fun sliders(list: List<FaceSlider>) {
            list.forEach { sl ->
                LabeledSlider(
                    stringResource(sl.label),
                    sl.get(edit),
                    if (sl.signed) -1f..1f else 0f..1f,
                    { v -> edit { sl.set(it, v) } },
                    vm::commit,
                )
            }
        }

        when (group) {
            0 -> {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.ta_face_male))
                    Switch(checked = edit.male, onCheckedChange = { on -> step { setMale(it, on) } })
                }
                if (edit.male) {
                    Text(
                        stringResource(R.string.ta_face_male_note),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                LabeledSlider(stringResource(R.string.ta_face_level), edit.auto, 0f..1f, { v -> edit { autoBeauty(it, v) } }, vm::commit)
            }
            1 -> {
                sliders(SKIN)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SKIN_PRESETS.forEach { p ->
                        FilterChip(selected = false, onClick = { step { skinPreset(it, p.id) } }, label = { Text(stringResource(p.label)) })
                    }
                }
                RetouchButton(vm, R.string.ta_face_shine, vm::reduceShine)
            }
            2 -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val idle = !vm.blemishBusy
                    OutlinedButton(onClick = { vm.removeBlemishes("acne") }, enabled = idle) { Text(stringResource(R.string.ta_face_remove_acne)) }
                    OutlinedButton(onClick = { vm.removeBlemishes("mole") }, enabled = idle) { Text(stringResource(R.string.ta_face_remove_moles)) }
                    if (!idle) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = spotsDesc }, strokeWidth = 2.dp)
                }
                Text(
                    stringResource(R.string.ta_face_undo_spots),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                sliders(LINES)
            }
            3 -> {
                sliders(EYES_TEETH)
                RetouchButton(vm, R.string.ta_face_red_eye, vm::fixRedEyes)
                // Glasses glare (13 A7): MI-GAN, so it has its own busy flag.
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = vm::removeGlare, enabled = !vm.repairBusy) { Text(stringResource(R.string.fc_glare)) }
                    if (vm.repairBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            GROUP_SHAPE -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FACE_SHAPES.forEach { p ->
                        FilterChip(selected = faceShapeMatches(edit, p.id), onClick = { step { faceShape(it, p.id) } }, label = { Text(stringResource(p.label)) })
                    }
                }
                sliders(SHAPE)
                Row(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedButton(onClick = {
                        step { e -> SHAPE.fold(e) { acc, sl -> sl.set(acc, 0f) } }
                    }) { Text(stringResource(R.string.ta_face_reset_group)) }
                }
            }
            GROUP_FILL -> {
                sliders(FILL)
                Row(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedButton(onClick = {
                        step { e -> FILL.fold(e) { acc, sl -> sl.set(acc, 0f) } }
                    }) { Text(stringResource(R.string.ta_face_reset_group)) }
                }
            }
        }
    }
}

/** Cover buttons: one emoji, black ellipse or blur brush stroke over every detected face, as a single undo step. */
@Composable
private fun CoverGroup(state: EditState, vm: EditorViewModel, faces: List<app.lumen.editor.engine.ai.Face>) {
    val photo = vm.preview
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(enabled = photo != null, onClick = {
            val p = photo ?: return@OutlinedButton
            val added = faces.map { f ->
                val pose = coverPose(f, p.width, p.height, state.crop)
                TextLayer(id = UUID.randomUUID().toString(), text = "🙂", cx = pose.cx, cy = pose.cy, scale = pose.emojiScale)
            }
            vm.applyStep { s -> s.copy(layers = s.layers + added) }
        }) { Text(stringResource(R.string.ta_face_cover_emoji)) }
        OutlinedButton(enabled = photo != null, onClick = {
            val p = photo ?: return@OutlinedButton
            val added = faces.map { f ->
                val pose = coverPose(f, p.width, p.height, state.crop)
                ShapeLayer(
                    id = UUID.randomUUID().toString(),
                    shape = "ellipse",
                    fill = 0xFF000000,
                    aspect = pose.aspect.coerceIn(0.2f, 5f),
                    cx = pose.cx,
                    cy = pose.cy,
                    // A little larger than the box so the ellipse still covers the corners of the face.
                    scale = (pose.widthFraction * 1.15f).coerceIn(0.03f, 2f),
                )
            }
            vm.applyStep { s -> s.copy(layers = s.layers + added) }
        }) { Text(stringResource(R.string.ta_face_cover_block)) }
        OutlinedButton(enabled = photo != null, onClick = {
            val p = photo ?: return@OutlinedButton
            // Strokes are in source uv, the same space as the mosaic mask, so no crop conversion is needed.
            val added = faces.map { f -> coverStroke(f, p.width, p.height) }
            vm.applyStep { s -> s.copy(mosaic = s.mosaic.copy(strokes = s.mosaic.strokes + added)) }
        }) { Text(stringResource(R.string.ta_blur)) }
    }
    Text(
        stringResource(R.string.ta_face_cover_note),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** A one-tap retouch (red eye, shine) with a spinner while it runs; undo removes it like any step. */
@Composable
private fun RetouchButton(vm: EditorViewModel, label: Int, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = onClick, enabled = !vm.retouchBusy) { Text(stringResource(label)) }
        if (vm.retouchBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}
