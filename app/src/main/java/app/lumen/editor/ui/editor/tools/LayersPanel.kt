package app.lumen.editor.ui.editor.tools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import android.net.Uri
import app.lumen.editor.data.StickerLibrary
import app.lumen.editor.engine.LayerMask
import app.lumen.editor.engine.LayerMath
import app.lumen.editor.engine.ShapeMath
import app.lumen.editor.engine.StickerPack
import app.lumen.editor.engine.TextStyles
import app.lumen.editor.model.EditState
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.TextLayer
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val SHAPE_NAMES = listOf(
    "rect" to "Chữ nhật", "ellipse" to "Elip", "star" to "Sao", "heart" to "Tim", "arrow" to "Mũi tên", "line" to "Đường thẳng",
)

private val BLEND_NAMES = listOf(
    "normal" to "Thường", "multiply" to "Nhân", "screen" to "Sáng màn", "overlay" to "Phủ",
    "softlight" to "Sáng dịu", "darken" to "Tối hơn", "lighten" to "Sáng hơn",
)

private val MASK_NAMES = listOf(
    "none" to "Không", "circle" to "Tròn", "rect" to "Chữ nhật", "heart" to "Tim", "star" to "Sao",
)

private val TEXT_COLORS =listOf(
    0xFFFFFFFFL, 0xFF000000L, 0xFFE53935L, 0xFFFB8C00L, 0xFFFDD835L, 0xFF43A047L, 0xFF1E88E5L, 0xFFD81B60L,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LayersPanel(state: EditState, vm: EditorViewModel, selected: String?, onSelect: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { onSelect(vm.addImageLayer(uri)) }
    }
    val layer = state.layers.firstOrNull { it.id == selected }
    var shapeRow by remember { mutableStateOf(false) }
    var stickerRow by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val library = remember { StickerLibrary(File(context.filesDir, CutoutActions.STICKER_DIR)) }
    var mine by remember { mutableStateOf<List<File>>(emptyList()) }
    var toDelete by remember { mutableStateOf<File?>(null) }
    // Read on open (and after a delete), off the main thread: the folder can hold many PNGs.
    LaunchedEffect(Unit) { mine = withContext(Dispatchers.IO) { library.list() } }

    fun edit(l: Layer) = vm.update { s -> s.copy(layers = LayerMath.replace(s.layers, LayerMath.clamp(l))) }
    fun step(l: Layer) = vm.applyStep { s -> s.copy(layers = LayerMath.replace(s.layers, LayerMath.clamp(l))) }

    toDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Xoá sticker này?") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        withContext(Dispatchers.IO) { library.delete(f) }
                        mine = withContext(Dispatchers.IO) { library.list() }
                    }
                }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Huỷ") } },
        )
    }

    // Capped and scrollable so the controls never squeeze the preview down to a thumbnail.
    Column(
        Modifier.fillMaxWidth().heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Scrolls sideways: four add buttons do not fit a phone width, and a squeezed button wraps letter by letter.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val t = TextLayer(id = UUID.randomUUID().toString(), text = "Chữ")
                vm.applyStep { it.copy(layers = it.layers + t) }
                onSelect(t.id)
            }) { Text("Thêm chữ") }
            OutlinedButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text("Thêm ảnh") }
            OutlinedButton(onClick = { shapeRow = !shapeRow }) { Text("Thêm hình") }
            OutlinedButton(onClick = { stickerRow = !stickerRow }) { Text("Sticker") }
        }
        if (stickerRow) {
            // Scrolling chip row stands in for a grid so the capped panel height holds.
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StickerPack.all.forEach { st ->
                    FilterChip(selected = false, onClick = {
                        val sh = ShapeLayer(id = UUID.randomUUID().toString(), shape = "sticker:${st.id}", fill = 0xFFFFD54F, strokeColor = 0xFF000000, strokeWidth = 0.004f)
                        vm.applyStep { it.copy(layers = it.layers + sh) }
                        onSelect(sh.id)
                        stickerRow = false
                    }, label = { Text(st.name) })
                }
            }
        }
        if (shapeRow) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SHAPE_NAMES.forEach { (id, name) ->
                    FilterChip(selected = false, onClick = {
                        val sh = ShapeLayer(id = UUID.randomUUID().toString(), shape = id, aspect = if (id == "line") 5f else 1f)
                        vm.applyStep { it.copy(layers = it.layers + sh) }
                        onSelect(sh.id)
                        shapeRow = false
                    }, label = { Text(name) })
                }
            }
        }

        if (mine.isNotEmpty()) {
            Text("Sticker của tôi", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                mine.forEach { file ->
                    val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file.path) {
                        value = withContext(Dispatchers.IO) { decodeThumb(file) }
                    }
                    Box(
                        Modifier.size(56.dp).border(1.dp, Color.Gray, MaterialTheme.shapes.small)
                            .combinedClickable(
                                onClick = { scope.launch { onSelect(vm.addImageLayer(Uri.fromFile(file))) } },
                                onLongClick = { toDelete = file },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        thumb?.let { Image(it, contentDescription = "Sticker của tôi", contentScale = ContentScale.Fit, modifier = Modifier.size(52.dp)) }
                    }
                }
            }
        }

        when (layer) {
            null -> Text(
                if (state.layers.isEmpty()) "Chưa có layer nào." else "Chạm vào một layer trên ảnh để chỉnh.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            is TextLayer -> TextControls(layer, ::edit, ::step, vm)
            is ImageLayer -> {
                LabeledSlider("Cỡ", layer.scale, 0.05f..3f, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.4f)
                LabeledSlider("Độ trong", layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
                Row(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedButton(onClick = { step(layer.copy(flipH = !layer.flipH)) }) { Text("Lật") }
                }
            }
            // Paint layers are never selected here.
            is PaintLayer -> Unit
            is ShapeLayer -> ShapeControls(layer, ::edit, ::step, vm)
        }

        // Every layer type can be blended, except freehand paint which is never selected here.
        if (layer != null && layer !is PaintLayer) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Hoà trộn", style = MaterialTheme.typography.bodySmall)
                BLEND_NAMES.forEach { (id, name) ->
                    FilterChip(selected = ShapeMath.blendOrNormal(layer.blend) == id, onClick = {
                        step(when (layer) {
                            is TextLayer -> layer.copy(blend = id)
                            is ImageLayer -> layer.copy(blend = id)
                            is ShapeLayer -> layer.copy(blend = id)
                            is PaintLayer -> layer
                        })
                    }, label = { Text(name) })
                }
            }
        }

        // Masks clip text, image and shape layers; freehand paint is never selected here.
        if (layer != null && layer !is PaintLayer) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Mask", style = MaterialTheme.typography.bodySmall)
                MASK_NAMES.forEach { (id, name) ->
                    FilterChip(selected = LayerMask.nameOrNone(layer.mask) == id, onClick = {
                        step(when (layer) {
                            is TextLayer -> layer.copy(mask = id)
                            is ImageLayer -> layer.copy(mask = id)
                            is ShapeLayer -> layer.copy(mask = id)
                            is PaintLayer -> layer
                        })
                    }, label = { Text(name) })
                }
            }
            if (LayerMask.nameOrNone(layer.mask) != "none") {
                fun withFeather(v: Float): Layer = when (layer) {
                    is TextLayer -> layer.copy(maskFeather = v)
                    is ImageLayer -> layer.copy(maskFeather = v)
                    is ShapeLayer -> layer.copy(maskFeather = v)
                    is PaintLayer -> layer
                }
                LabeledSlider("Viền mềm", layer.maskFeather, 0f..0.5f, { edit(withFeather(it)) }, vm::commit, reset = 0f)
            }
        }

        if (layer != null) {
            val index = state.layers.indexOfFirst { it.id == layer.id }
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.applyStep { s -> s.copy(layers = LayerMath.reorder(s.layers, layer.id, index + 1)) } }) { Text("Lên trên") }
                OutlinedButton(onClick = { vm.applyStep { s -> s.copy(layers = LayerMath.reorder(s.layers, layer.id, index - 1)) } }) { Text("Xuống dưới") }
                OutlinedButton(onClick = {
                    val id = UUID.randomUUID().toString()
                    val copy = LayerMath.move(
                        when (layer) {
                            is TextLayer -> layer.copy(id = id)
                            is ImageLayer -> layer.copy(id = id)
                            is PaintLayer -> layer.copy(id = id)
                            is ShapeLayer -> layer.copy(id = id)
                        },
                        0.04f, 0.04f,
                    )
                    vm.applyStep { s -> s.copy(layers = s.layers + copy) }
                    onSelect(id)
                }) { Text("Nhân bản") }
                OutlinedButton(onClick = {
                    vm.applyStep { s -> s.copy(layers = s.layers.filter { it.id != layer.id }) }
                    onSelect(null)
                }) { Text("Xoá") }
            }
        }
    }
}

@Composable
private fun ShapeControls(layer: ShapeLayer, edit: (Layer) -> Unit, step: (Layer) -> Unit, vm: EditorViewModel) {
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Tô", style = MaterialTheme.typography.bodySmall)
        FilterChip(selected = layer.fill == 0L, onClick = { step(layer.copy(fill = 0L)) }, label = { Text("Không tô") })
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.fill == c) 3.dp else 1.dp, if (layer.fill == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(fill = c)) },
            ) {}
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Màu chuyển", style = MaterialTheme.typography.bodySmall)
        FilterChip(selected = layer.fill2 == 0L, onClick = { step(layer.copy(fill2 = 0L)) }, label = { Text("Không") })
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.fill2 == c) 3.dp else 1.dp, if (layer.fill2 == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(fill2 = c)) },
            ) {}
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Màu viền", style = MaterialTheme.typography.bodySmall)
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.strokeColor == c) 3.dp else 1.dp, if (layer.strokeColor == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(strokeColor = c)) },
            ) {}
        }
    }
    LabeledSlider("Viền", layer.strokeWidth, 0f..0.05f, { edit(layer.copy(strokeWidth = it)) }, vm::commit, reset = 0f)
    LabeledSlider("Tỉ lệ", layer.aspect, 0.2f..5f, { edit(layer.copy(aspect = it)) }, vm::commit, reset = 1f)
    LabeledSlider("Cỡ", layer.scale, 0.03f..2f, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.3f)
    LabeledSlider("Độ trong", layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
}

@Composable
private fun TextControls(layer: TextLayer, edit: (Layer) -> Unit, step: (Layer) -> Unit, vm: EditorViewModel) {
    OutlinedTextField(
        value = layer.text,
        onValueChange = { v -> vm.applyStep { s -> s.copy(layers = LayerMath.replace(s.layers, layer.copy(text = v))) } },
        label = { Text("Nội dung") },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("sans" to "Không chân", "serif" to "Có chân", "mono" to "Đơn cách").forEach { (id, name) ->
            FilterChip(selected = layer.font == id, onClick = { step(layer.copy(font = id)) }, label = { Text(name) })
        }
        FilterChip(selected = layer.bold, onClick = { step(layer.copy(bold = !layer.bold)) }, label = { Text("Đậm") })
        FilterChip(selected = layer.italic, onClick = { step(layer.copy(italic = !layer.italic)) }, label = { Text("Nghiêng") })
        listOf(0 to "Trái", 1 to "Giữa", 2 to "Phải").forEach { (a, name) ->
            FilterChip(selected = layer.align == a, onClick = { step(layer.copy(align = a)) }, label = { Text(name) })
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Kiểu mẫu", style = MaterialTheme.typography.bodySmall)
        TextStyles.all.forEach { st ->
            FilterChip(selected = false, onClick = { step(st.apply(layer)) }, label = { Text(st.name) })
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.color == c) 3.dp else 1.dp, if (layer.color == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(color = c)) },
            ) {}
        }
    }
    LabeledSlider("Cỡ chữ", layer.scale, 0.02f..0.5f, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.08f)
    LabeledSlider("Viền", layer.strokeWidth, 0f..0.2f, { edit(layer.copy(strokeWidth = it)) }, vm::commit)
    LabeledSlider("Bóng", layer.shadow, 0f..1f, { edit(layer.copy(shadow = it)) }, vm::commit)
    LabeledSlider("Độ trong", layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Lặp toàn ảnh (watermark)", style = MaterialTheme.typography.bodySmall)
        Switch(checked = layer.tile, onCheckedChange = { step(layer.copy(tile = it)) })
    }
    if (layer.tile) LabeledSlider("Khoảng cách", layer.tileGap, 0.02f..0.5f, { edit(layer.copy(tileGap = it)) }, vm::commit, reset = 0.15f)
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Nền chữ", style = MaterialTheme.typography.bodySmall)
        listOf(0L to "Không", 0x99000000L to "Đen 60%", 0x99FFFFFFL to "Trắng 60%").forEach { (c, name) ->
            FilterChip(selected = layer.background == c, onClick = { step(layer.copy(background = c)) }, label = { Text(name) })
        }
    }
}

/** Decodes a sticker PNG at thumbnail size so a long list never holds full-size bitmaps. */
private fun decodeThumb(file: File): androidx.compose.ui.graphics.ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 128) sample *= 2
    val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return bmp.asImageBitmap()
}
