package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

private fun kindLabel(kind: String) = when (kind) {
    "linear" -> "Tuyến tính"
    "brush" -> "Cọ"
    "subject" -> "Chủ thể"
    else -> "Tròn"
}

/** Local masks: add radial / linear / brush regions and their adjustment sliders. */
@Composable
fun RegionPanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, onBrush: (Stroke) -> Unit) {
    val regions = state.regions
    // Subject regions read the cutout mask; without one their weight is 0.
    val hasCutout = vm.cutoutMask != null
    // A stale index (region removed by undo) shows the empty selection instead of crashing.
    val idx = selected?.takeIf { it in regions.indices }
    val region = idx?.let { regions[it] }

    fun add(kind: String) {
        if (regions.size >= MaskedRegion.MAX) return
        val fresh = if (kind == "linear") MaskedRegion(kind = kind, x = 0.5f, y = 0.3f, x2 = 0.5f, y2 = 0.7f) else MaskedRegion(kind = kind)
        val at = regions.size
        vm.applyStep { s -> if (s.regions.size >= MaskedRegion.MAX) s else s.copy(regions = s.regions + fresh) }
        onSelect(at)
    }

    fun edit(transform: (MaskedRegion) -> MaskedRegion) {
        val i = idx ?: return
        vm.update { s ->
            if (i !in s.regions.indices) s
            else s.copy(regions = s.regions.toMutableList().also { it[i] = transform(it[i]) })
        }
    }

    Column(
        // Fixed height: the content changes with the selection and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val full = regions.size >= MaskedRegion.MAX
            OutlinedButton(onClick = { add("radial") }, enabled = !full) { Text("＋ Tròn") }
            OutlinedButton(onClick = { add("linear") }, enabled = !full) { Text("＋ Tuyến tính") }
            OutlinedButton(onClick = { add("brush") }, enabled = !full) { Text("＋ Cọ") }
            OutlinedButton(onClick = { add("subject") }, enabled = !full && hasCutout) { Text("＋ Chủ thể") }
        }
        if (regions.isEmpty()) {
            Text(
                "Thêm vùng để chỉnh riêng một phần ảnh.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            regions.forEachIndexed { i, r ->
                FilterChip(
                    selected = i == idx,
                    onClick = { onSelect(i) },
                    label = { Text("Vùng ${i + 1} · ${kindLabel(r.kind)}") },
                )
            }
        }
        if (region == null) {
            Text(
                "Chọn một vùng ở trên để chỉnh.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }

        val at: Int = idx
        if (region.kind == "brush") {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val erasing = brush.brush == "eraser"
                FilterChip(selected = !erasing, onClick = { onBrush(brush.copy(brush = "solid")) }, label = { Text("Vẽ") })
                FilterChip(selected = erasing, onClick = { onBrush(brush.copy(brush = "eraser")) }, label = { Text("Tẩy") })
            }
            LabeledSlider("Cỡ cọ", brush.width, 0.01f..0.3f, { v -> onBrush(brush.copy(width = v)) }, {}, reset = 0.06f)
        }

        if (region.kind == "subject" || region.kind == "radial") {
            Row(Modifier.padding(horizontal = 16.dp)) {
                FilterChip(
                    selected = region.kind == "subject",
                    onClick = { edit { it.copy(kind = if (it.kind == "subject") "radial" else "subject") } },
                    enabled = hasCutout || region.kind == "subject",
                    label = { Text("Chủ thể") },
                )
            }
        }
        LabeledSlider("Bộ lọc", region.filter, -1f..1f, { v -> edit { it.copy(filter = v) } }, vm::commit)
        LabeledSlider("Phơi sáng", region.exposure, -1f..1f, { v -> edit { it.copy(exposure = v) } }, vm::commit)
        LabeledSlider("Tương phản", region.contrast, -1f..1f, { v -> edit { it.copy(contrast = v) } }, vm::commit)
        LabeledSlider("Vùng sáng", region.highlights, -1f..1f, { v -> edit { it.copy(highlights = v) } }, vm::commit)
        LabeledSlider("Vùng tối", region.shadows, -1f..1f, { v -> edit { it.copy(shadows = v) } }, vm::commit)
        LabeledSlider("Bão hoà", region.saturation, -1f..1f, { v -> edit { it.copy(saturation = v) } }, vm::commit)
        LabeledSlider("Nhiệt độ", region.temperature, -1f..1f, { v -> edit { it.copy(temperature = v) } }, vm::commit)
        LabeledSlider("Sắc thái", region.tint, -1f..1f, { v -> edit { it.copy(tint = v) } }, vm::commit)
        LabeledSlider("Rõ nét", region.clarity, -1f..1f, { v -> edit { it.copy(clarity = v) } }, vm::commit)
        // Linear regions fade between their two handles, so feather only applies to the ellipse.
        if (region.kind == "radial") {
            LabeledSlider("Độ mềm", region.feather, 0f..1f, { v -> edit { it.copy(feather = v) } }, vm::commit, reset = 0.5f)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Đảo vùng", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = region.invert,
                onCheckedChange = { on ->
                    vm.applyStep { s ->
                        if (at !in s.regions.indices) s
                        else s.copy(regions = s.regions.toMutableList().also { it[at] = it[at].copy(invert = on) })
                    }
                },
            )
        }
        Row(Modifier.padding(horizontal = 16.dp)) {
            OutlinedButton(onClick = {
                vm.applyStep { s -> s.copy(regions = s.regions.filterIndexed { i, _ -> i != at }) }
                onSelect(null)
            }) { Text("Xoá vùng") }
        }
    }
}
