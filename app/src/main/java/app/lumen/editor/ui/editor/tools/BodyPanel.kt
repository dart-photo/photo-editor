package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.BodyState
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

/** Body panel (04 §4.3): find the person, then shape sliders, long legs / taller (crop stretch band) and background protection. */
@Composable
fun BodyPanel(state: EditState, vm: EditorViewModel, srcW: Int, srcH: Int) {
    val b = state.body
    val busy = vm.bodyBusy

    fun edit(transform: (BodyState) -> BodyState) = vm.update { s -> s.copy(body = transform(s.body)) }
    fun stretch(kind: String, v: Float) = vm.update { s -> setBodyStretch(s, kind, v, srcW, srcH) }

    @Composable
    fun Spinner() {
        if (busy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = "Đang tìm dáng người" }, strokeWidth = 2.dp)
    }

    Column(
        // Fixed height: the content changes with the detection state and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (b.pose.isEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { vm.detectBody() }, enabled = !busy) { Text("Tìm dáng người") }
                Spinner()
            }
            Text(
                "Chạy trên máy, không gửi ảnh đi đâu. Dùng cho ảnh một người.",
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
            OutlinedButton(onClick = { vm.detectBody() }, enabled = !busy) { Text("Tìm lại") }
            Spinner()
            OutlinedButton(onClick = { vm.applyStep { s -> resetBody(s) } }) { Text("Đặt lại") }
        }

        LabeledSlider("Thon người", b.slim, -1f..1f, { v -> edit { it.copy(slim = v) } }, vm::commit)
        LabeledSlider("Eo", b.waist, -1f..1f, { v -> edit { it.copy(waist = v) } }, vm::commit)
        LabeledSlider("Chân thon", b.legs, -1f..1f, { v -> edit { it.copy(legs = v) } }, vm::commit)
        LabeledSlider("Tay thon", b.arms, -1f..1f, { v -> edit { it.copy(arms = v) } }, vm::commit)
        LabeledSlider("Ngực", b.chest, -1f..1f, { v -> edit { it.copy(chest = v) } }, vm::commit)
        LabeledSlider("Hông", b.hips, -1f..1f, { v -> edit { it.copy(hips = v) } }, vm::commit)
        LabeledSlider("Vai", b.shoulders, -1f..1f, { v -> edit { it.copy(shoulders = v) } }, vm::commit)
        LabeledSlider("Cổ cao", b.neck, -1f..1f, { v -> edit { it.copy(neck = v) } }, vm::commit)
        LabeledSlider("Đầu nhỏ", b.head, -1f..1f, { v -> edit { it.copy(head = v) } }, vm::commit)
        LabeledSlider("Chân dài", b.legsLong, 0f..1f, { v -> stretch("legs", v) }, vm::commit)
        LabeledSlider("Cao lên", b.height, 0f..1f, { v -> stretch("height", v) }, vm::commit)

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Bảo vệ nền")
            Switch(checked = b.protect, onCheckedChange = { on -> vm.applyStep { s -> s.copy(body = s.body.copy(protect = on)) } })
        }
    }
}

/** Sliders back to 0 and the stretch band off; the detected pose and mask stay so "Đặt lại" does not need a new search. */
fun resetBody(s: EditState): EditState {
    val wasStretched = s.body.legsLong != 0f || s.body.height != 0f
    return s.copy(
        body = s.body.copy(
            slim = 0f, waist = 0f, legs = 0f, arms = 0f, chest = 0f, hips = 0f, shoulders = 0f, neck = 0f, head = 0f,
            legsLong = 0f, height = 0f,
        ),
        crop = if (wasStretched) s.crop.copy(stretchAmount = 0f) else s.crop,
    )
}
