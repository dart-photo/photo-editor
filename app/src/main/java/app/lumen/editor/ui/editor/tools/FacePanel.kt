package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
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

private val GROUPS = listOf("Tự động", "Da", "Mụn & nếp", "Mắt & răng", "Dáng mặt", "Che mặt")

private class FaceSlider(val label: String, val signed: Boolean, val get: (FaceEdit) -> Float, val set: (FaceEdit, Float) -> FaceEdit)

private val SKIN = listOf(
    FaceSlider("Làm mịn", false, { it.smooth }, { e, v -> e.copy(smooth = v) }),
    FaceSlider("Đều màu", false, { it.even }, { e, v -> e.copy(even = v) }),
    FaceSlider("Tông da", true, { it.tone }, { e, v -> e.copy(tone = v) }),
    FaceSlider("Kết cấu", false, { it.texture }, { e, v -> e.copy(texture = v) }),
)
private val LINES = listOf(
    FaceSlider("Rãnh cười", false, { it.smileLines }, { e, v -> e.copy(smileLines = v) }),
    FaceSlider("Nếp quanh miệng", false, { it.mouthLines }, { e, v -> e.copy(mouthLines = v) }),
    FaceSlider("Nếp nhăn", false, { it.wrinkles }, { e, v -> e.copy(wrinkles = v) }),
)
private val EYES_TEETH = listOf(
    FaceSlider("Sáng mắt", false, { it.eyeBright }, { e, v -> e.copy(eyeBright = v) }),
    FaceSlider("Quầng thâm", false, { it.darkCircles }, { e, v -> e.copy(darkCircles = v) }),
    FaceSlider("Trắng răng", false, { it.teeth }, { e, v -> e.copy(teeth = v) }),
)
private val SHAPE = listOf(
    FaceSlider("Thon mặt", true, { it.slim }, { e, v -> e.copy(slim = v) }),
    FaceSlider("Xương hàm", true, { it.jaw }, { e, v -> e.copy(jaw = v) }),
    FaceSlider("Cằm", true, { it.chin }, { e, v -> e.copy(chin = v) }),
    FaceSlider("Trán", true, { it.forehead }, { e, v -> e.copy(forehead = v) }),
    FaceSlider("Chân tóc", true, { it.hairline }, { e, v -> e.copy(hairline = v) }),
    FaceSlider("Mắt to", true, { it.eyeSize }, { e, v -> e.copy(eyeSize = v) }),
    FaceSlider("Khoảng cách mắt", true, { it.eyeDistance }, { e, v -> e.copy(eyeDistance = v) }),
    FaceSlider("Mũi", true, { it.nose }, { e, v -> e.copy(nose = v) }),
    FaceSlider("Miệng", true, { it.mouth }, { e, v -> e.copy(mouth = v) }),
)

/** Face panel: detection, face picker, auto beauty, skin, eyes & teeth, reshape, cover faces. [selected] = face index. */
@Composable
fun FacePanel(state: EditState, vm: EditorViewModel, selected: Int, onSelect: (Int) -> Unit) {
    val faces = vm.faces
    val busy = vm.faceBusy
    var group by rememberSaveable { mutableIntStateOf(0) }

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
                OutlinedButton(onClick = { vm.detectFaces() }, enabled = !busy) { Text("Tìm khuôn mặt") }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = "Đang tìm khuôn mặt" }, strokeWidth = 2.dp)
            }
            Text(
                "Chạy trên máy, không gửi ảnh đi đâu.",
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
                    label = { Text(if (f.tooSmall) "Mặt ${i + 1} (quá nhỏ)" else "Mặt ${i + 1}") },
                )
            }
            if (faces.size > 1) {
                OutlinedButton(
                    onClick = { vm.applyStep { s -> s.copy(face = s.face.copy(edits = applyToAll(s.face.edits, edit))) } },
                    enabled = !tooSmall,
                ) { Text("Áp cho tất cả") }
            }
        }

        // Group picker.
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GROUPS.forEachIndexed { i, label -> FilterChip(selected = group == i, onClick = { group = i }, label = { Text(label) }) }
        }

        // Covering works on any face, even one too small to retouch.
        if (group == 5) {
            CoverGroup(state, vm, faces)
            return@Column
        }
        if (tooSmall) {
            Text("Mặt quá nhỏ", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            return@Column
        }

        @Composable
        fun sliders(list: List<FaceSlider>) {
            list.forEach { sl ->
                LabeledSlider(
                    sl.label,
                    sl.get(edit),
                    if (sl.signed) -1f..1f else 0f..1f,
                    { v -> edit { sl.set(it, v) } },
                    vm::commit,
                )
            }
        }

        when (group) {
            0 -> LabeledSlider("Mức độ", edit.auto, 0f..1f, { v -> edit { autoBeauty(it, v) } }, vm::commit)
            1 -> {
                sliders(SKIN)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SKIN_PRESETS.forEach { p ->
                        FilterChip(selected = false, onClick = { step { skinPreset(it, p.id) } }, label = { Text(p.label) })
                    }
                }
            }
            2 -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val idle = !vm.blemishBusy
                    OutlinedButton(onClick = { vm.removeBlemishes("acne") }, enabled = idle) { Text("Xoá mụn tự động") }
                    OutlinedButton(onClick = { vm.removeBlemishes("mole") }, enabled = idle) { Text("Xoá nốt ruồi") }
                    if (!idle) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = "Đang tìm nốt" }, strokeWidth = 2.dp)
                }
                Text(
                    "Hoàn tác để giữ lại các nốt.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                sliders(LINES)
            }
            3 -> sliders(EYES_TEETH)
            4 -> {
                sliders(SHAPE)
                Row(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedButton(onClick = {
                        step { e -> SHAPE.fold(e) { acc, sl -> sl.set(acc, 0f) } }
                    }) { Text("Đặt lại nhóm") }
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
        }) { Text("Emoji") }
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
        }) { Text("Ô màu") }
        OutlinedButton(enabled = photo != null, onClick = {
            val p = photo ?: return@OutlinedButton
            // Strokes are in source uv, the same space as the mosaic mask, so no crop conversion is needed.
            val added = faces.map { f -> coverStroke(f, p.width, p.height) }
            vm.applyStep { s -> s.copy(mosaic = s.mosaic.copy(strokes = s.mosaic.strokes + added)) }
        }) { Text("Làm mờ") }
    }
    Text(
        "Mỗi lần bấm phủ tất cả khuôn mặt; hoàn tác để gỡ.",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
