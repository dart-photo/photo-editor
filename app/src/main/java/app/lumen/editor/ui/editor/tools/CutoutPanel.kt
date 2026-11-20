package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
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

internal fun outlineStyleLabel(id: String) = when (id) {
    "dashed" -> "Nét đứt"
    "glow" -> "Phát sáng"
    "double" -> "Viền đôi"
    "pencil" -> "Nét chì"
    "dots" -> "Chấm"
    else -> "Liền"
}

/** Black, dark grey, brown, navy, white. */
internal val SHADOW_SWATCHES = listOf(0xFF000000L, 0xFF424242L, 0xFF5D4037L, 0xFF1A237EL, 0xFFFFFFFFL)

/** Panel sections: many controls on a fixed-height panel, so one section shows at a time. */
internal enum class CutoutGroup(val label: String) { Cut("Tách"), Edge("Biên"), Background("Nền"), Outline("Viền"), Shadow("Bóng") }

private fun backgroundLabel(id: String) = when (id) {
    "keep" -> "Giữ nguyên"
    "transparent" -> "Trong suốt"
    "color" -> "Màu"
    "gradient" -> "Chuyển màu"
    else -> "Làm mờ"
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
                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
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
fun CutoutPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit) {
    val c = state.cutout
    val hasMask = vm.cutoutMask != null
    val busy = vm.cutoutBusy
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var stickerBusy by remember { mutableStateOf(false) }
    var addBusy by remember { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf(CutoutGroup.Cut) }
    // System picker: no storage permission needed.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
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

    fun edit(transform: (CutoutState) -> CutoutState) = vm.update { s -> s.copy(cutout = transform(s.cutout)) }
    fun step(transform: (CutoutState) -> CutoutState) = vm.applyStep { s -> s.copy(cutout = transform(s.cutout)) }

    Column(
        // Fixed height: the content changes with the mask state and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!hasMask) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { vm.runCutout("auto") }, enabled = !busy) { Text("Tự động") }
                OutlinedButton(onClick = { vm.runCutout("subject") }, enabled = !busy) { Text("Chủ thể") }
                OutlinedButton(onClick = { vm.runCutout("portrait") }, enabled = !busy) { Text("Chân dung") }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            Text(
                "Chạy trên máy, không gửi ảnh đi đâu.",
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
                FilterChip(selected = group == g, onClick = { group = g }, label = { Text(g.label) })
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }

        when (group) {
            CutoutGroup.Cut -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val id = cutoutStrokeBrush(brush.brush)
                    FilterChip(selected = id == "solid", onClick = { onBrush(brush.copy(brush = "solid")) }, label = { Text("Thêm") })
                    FilterChip(selected = id == "quick", onClick = { onBrush(brush.copy(brush = "quick")) }, label = { Text("Cọ nhanh") })
                    FilterChip(selected = id == "eraser", onClick = { onBrush(brush.copy(brush = "eraser")) }, label = { Text("Xoá") })
                }
                LabeledSlider("Cỡ cọ", brush.width, 0.01f..0.2f, { v -> onBrush(brush.copy(width = v)) }, {}, reset = 0.05f)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Đảo vùng", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = c.invert, onCheckedChange = { on -> step { it.copy(invert = on) } })
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = { vm.runCutout("auto") }, enabled = !busy) { Text("Tách lại") }
                    OutlinedButton(onClick = {
                        step { it.copy(strokes = emptyList(), feather = 0.2f, shift = 0f, invert = false, edgeSmooth = 0f, hairRefine = 0f) }
                    }) { Text("Đặt lại tinh chỉnh") }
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
                                    "Không tạo được sticker."
                                } finally {
                                    stickerBusy = false
                                }
                            }
                        },
                        enabled = !stickerBusy && !busy && !addBusy,
                    ) { Text("Thành sticker") }
                    OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !stickerBusy && !busy && !addBusy) { Text("Thêm ảnh tách nền") }
                    if (stickerBusy || addBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            CutoutGroup.Edge -> {
                LabeledSlider("Mềm viền", c.feather, 0f..1f, { v -> edit { it.copy(feather = v) } }, vm::commit, reset = 0.2f)
                LabeledSlider("Nở / co", c.shift, -1f..1f, { v -> edit { it.copy(shift = v) } }, vm::commit)
                LabeledSlider("Làm mượt biên", c.edgeSmooth, 0f..1f, { v -> edit { it.copy(edgeSmooth = v) } }, vm::commit)
                LabeledSlider("Tinh chỉnh tóc", c.hairRefine, 0f..1f, { v -> edit { it.copy(hairRefine = v) } }, vm::commit)
            }
            CutoutGroup.Background -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("keep", "transparent", "color", "gradient", "blur").forEach { id ->
                        FilterChip(selected = c.background == id, onClick = { step { it.copy(background = id) } }, label = { Text(backgroundLabel(id)) })
                    }
                }
                when (c.background) {
                    "color" -> SwatchRow(c.color, "Màu nền") { v -> step { it.copy(color = v) } }
                    "gradient" -> {
                        SwatchRow(c.color, "Màu đầu") { v -> step { it.copy(color = v) } }
                        SwatchRow(c.color2, "Màu cuối") { v -> step { it.copy(color2 = v) } }
                        LabeledSlider("Hướng", c.angle, 0f..360f, { v -> edit { it.copy(angle = v) } }, vm::commit, reset = 90f, scale = 1f, unit = "°")
                    }
                    "blur" -> LabeledSlider("Độ mờ", c.blur, 0f..1f, { v -> edit { it.copy(blur = v) } }, vm::commit, reset = 0.6f)
                }
            }
            CutoutGroup.Outline -> {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OUTLINE_STYLES.forEach { id ->
                        FilterChip(selected = c.outlineStyle == id, onClick = { step { it.copy(outlineStyle = id) } }, label = { Text(outlineStyleLabel(id)) })
                    }
                }
                LabeledSlider("Viền", c.outlineWidth, 0f..1f, { v -> edit { it.copy(outlineWidth = v) } }, vm::commit)
                if (c.outlineWidth > 0f) SwatchRow(c.outlineColor, "Màu viền") { v -> step { it.copy(outlineColor = v) } }
                LabeledSlider("Viền thứ hai", c.outline2Width, 0f..1f, { v -> edit { it.copy(outline2Width = v) } }, vm::commit)
                if (c.outline2Width > 0f) SwatchRow(c.outline2Color, "Màu viền thứ hai") { v -> step { it.copy(outline2Color = v) } }
            }
            CutoutGroup.Shadow -> {
                LabeledSlider("Bóng", c.shadow, 0f..1f, { v -> edit { it.copy(shadow = v) } }, vm::commit)
                if (c.shadow > 0f) {
                    LabeledSlider("Độ mềm", c.shadowBlur, 0f..1f, { v -> edit { it.copy(shadowBlur = v) } }, vm::commit, reset = 0.5f)
                    LabeledSlider("Lệch ngang", c.shadowX, -0.05f..0.05f, { v -> edit { it.copy(shadowX = v) } }, vm::commit, reset = 0.01f)
                    LabeledSlider("Lệch dọc", c.shadowY, -0.05f..0.05f, { v -> edit { it.copy(shadowY = v) } }, vm::commit, reset = 0.015f)
                    SwatchRow(c.shadowColor, "Màu bóng", SHADOW_SWATCHES) { v -> step { it.copy(shadowColor = v) } }
                }
            }
        }
        status?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
    }
}
