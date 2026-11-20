package app.lumen.editor.ui.editor.tools

import android.content.Context
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.lumen.editor.LumenApp
import app.lumen.editor.data.CubeLut
import app.lumen.editor.data.MAX_IMPORT_BYTES
import app.lumen.editor.data.Preset
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FilterGroup(val label: String) {
    All("Tất cả"), Favourite("Yêu thích"), Mine("Của tôi"), Recipe("Công thức")
}

private const val MAX_CUBE_BYTES = 20 * 1024 * 1024

private data class LookItem(val id: String, val name: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilterPanel(state: EditState, vm: EditorViewModel, onEditRegion: (Int) -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as LumenApp
    val scope = rememberCoroutineScope()
    var group by remember { mutableStateOf(FilterGroup.All) }
    // Bumped after every store change so the lists below re-read from disk.
    var version by remember { mutableIntStateOf(0) }
    var askName by remember { mutableStateOf(false) }
    // While on, the next picked filter is appended to the stack instead of replacing the main one.
    var adding by remember { mutableStateOf(false) }
    var layerSel by remember { mutableStateOf<Int?>(null) }

    val favourites = remember(version) { app.presets.favourites() }
    val userLuts = remember(version) { app.luts.list() }
    val presets = remember(version) { app.presets.list() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = readCube(context, uri)
                    val name = displayName(context, uri).removeSuffix(".cube").removeSuffix(".CUBE")
                    val lut = CubeLut.parse(text).getOrThrow()
                    val entry = app.luts.import(name, text).getOrThrow()
                    Looks.registerCustom(entry.id, lut.toLooksTexture())
                    entry
                }
            }
            result.onSuccess { version++ }
                .onFailure {
                    Toast.makeText(context, "File .cube không hợp lệ: ${it.message ?: "không đọc được"}", Toast.LENGTH_LONG).show()
                }
        }
    }

    // Preset being exported; set from the long-press menu, consumed by the save-file picker.
    var exporting by remember { mutableStateOf<Preset?>(null) }
    var menuFor by remember { mutableStateOf<Preset?>(null) }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val p = exporting
        exporting = null
        if (uri == null || p == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri) ?: error("không mở được file")
                    out.use { it.write(app.presets.exportJson(p).toByteArray(Charsets.UTF_8)) }
                }
            }
            ok.onFailure {
                Toast.makeText(context, "Không xuất được công thức: ${it.message ?: "lỗi ghi file"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { readLimited(context, uri, MAX_IMPORT_BYTES) }
                    .mapCatching { text ->
                        val known = app.luts.list().map { it.id }.toSet()
                        app.presets.importJson(text) { it in known }.getOrThrow()
                    }
            }
            result.onSuccess { version++ }
                .onFailure {
                    Toast.makeText(context, "Không nhập được công thức: ${it.message ?: "file không hợp lệ"}", Toast.LENGTH_LONG).show()
                }
        }
    }

    val all = Looks.all.map { LookItem(it.id, it.name) } + userLuts.map { LookItem(it.id, it.name) }
    fun nameOf(id: String) = all.firstOrNull { it.id == id }?.name ?: id
    fun pick(id: String) {
        if (adding) {
            vm.applyStep { s -> s.copy(filter = addStacked(s.filter, id)) }
            adding = false
        } else {
            vm.applyStep { s -> s.copy(filter = setMainFilter(s.filter, id)) }
        }
    }
    fun regionFull() = Toast.makeText(context, "Đã đủ ${MaskedRegion.MAX} vùng", Toast.LENGTH_SHORT).show()
    // Opens (or creates) a filter-removing region; null kind = brush.
    fun removeFrom(kind: String, invert: Boolean = false) {
        val pick = ensureFilterRegion(state.regions, kind, invert)
        if (pick == null) { regionFull(); return }
        vm.applyStep { s -> ensureFilterRegion(s.regions, kind, invert)?.let { s.copy(regions = it.regions) } ?: s }
        if (kind == "brush") onEditRegion(pick.index)
    }
    val hasCutout = vm.cutoutMask != null

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            items(FilterGroup.entries) { g ->
                FilterChip(selected = group == g, onClick = { group = g }, label = { Text(g.label) })
            }
        }
        Spacer(Modifier.height(8.dp))
        when (group) {
            FilterGroup.All, FilterGroup.Favourite -> {
                val shown = if (group == FilterGroup.All) all else all.filter { it.id in favourites }
                if (shown.isEmpty()) {
                    Hint("Giữ lâu một bộ lọc để thêm vào Yêu thích")
                } else {
                    LookRow(shown, state.filter.id, favourites,
                        onClick = { id -> pick(id) },
                        onLongClick = { id -> app.presets.toggleFavourite(id); version++ })
                }
            }
            FilterGroup.Mine -> {
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Nhập .cube")
                }
                if (userLuts.isEmpty()) {
                    Hint("Chưa có LUT nào. Giữ lâu để xoá sau khi nhập")
                } else {
                    Spacer(Modifier.height(8.dp))
                    LookRow(userLuts.map { LookItem(it.id, it.name) }, state.filter.id, favourites,
                        onClick = { id -> pick(id) },
                        onLongClick = { id ->
                            app.luts.delete(id)
                            if (state.filter.id == id) vm.applyStep { s -> s.copy(filter = setMainFilter(s.filter, "none")) }
                            version++
                        })
                }
            }
            FilterGroup.Recipe -> {
                OutlinedButton(onClick = { askName = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Lưu công thức")
                }
                OutlinedButton(onClick = { importPicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Nhập công thức")
                }
                if (presets.isEmpty()) {
                    Hint("Lưu tổ hợp chỉnh, đường cong, màu và bộ lọc hiện tại để áp lại một chạm. Giữ lâu để xuất hoặc xoá")
                } else {
                    Spacer(Modifier.height(8.dp))
                    LookRow(presets.map { LookItem(it.id, it.name) }, "", emptySet(),
                        onClick = { id -> presets.firstOrNull { it.id == id }?.let { p -> vm.applyStep { s -> app.presets.apply(p, s) } } },
                        onLongClick = { id -> menuFor = presets.firstOrNull { it.id == id } })
                }
            }
        }
        if (state.filter.id != "none") {
            Spacer(Modifier.height(8.dp))
            LabeledSlider("Cường độ", state.filter.intensity, 0f..1f,
                onChange = { v -> vm.update { s -> s.copy(filter = s.filter.copy(intensity = v)) } },
                onCommit = vm::commit, reset = 1f)
            StackSection(state, ::nameOf, adding, { adding = it }, layerSel, { layerSel = it }, vm)
            Spacer(Modifier.height(8.dp))
            Text("Bộ lọc theo vùng", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { removeFrom("brush") }) { Text("Cọ gỡ bộ lọc") }
                OutlinedButton(onClick = { removeFrom("subject") }, enabled = hasCutout) { Text("Giữ ảnh gốc cho chủ thể") }
                OutlinedButton(onClick = { removeFrom("subject", invert = true) }, enabled = hasCutout) { Text("Giữ ảnh gốc cho nền") }
            }
            if (!hasCutout) Hint("Hãy tách nền trước để giữ ảnh gốc cho chủ thể hoặc nền")
        }
    }

    menuFor?.let { p ->
        DropdownMenu(expanded = true, onDismissRequest = { menuFor = null }) {
            DropdownMenuItem(text = { Text("Xuất") }, onClick = {
                menuFor = null
                exporting = p
                val safe = p.name.replace(Regex("[\\/:*?\"<>|]"), "").trim().ifEmpty { "congthuc" }
                exportPicker.launch("$safe.lumenpreset.json")
            })
            DropdownMenuItem(text = { Text("Xoá") }, onClick = {
                menuFor = null
                app.presets.delete(p.id)
                version++
            })
        }
    }

    if (askName) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text("Lưu công thức") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text("Tên") }) },
            confirmButton = {
                TextButton(onClick = {
                    app.presets.save(name, state)
                    askName = false
                    version++
                }, enabled = name.isNotBlank()) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun StackSection(
    state: EditState,
    nameOf: (String) -> String,
    adding: Boolean,
    onAdding: (Boolean) -> Unit,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    vm: EditorViewModel,
) {
    val f = state.filter
    val sel = selected?.takeIf { it in f.stack.indices }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { onAdding(!adding) }, enabled = canStack(f) || adding) {
            Text(if (adding) "Chọn bộ lọc để chồng…" else "Thêm bộ lọc chồng")
        }
        if (!canStack(f)) Text("Đã đủ ${MAX_STACKED + 1} bộ lọc", style = MaterialTheme.typography.bodySmall)
    }
    if (f.stack.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = false, onClick = {}, label = { Text(nameOf(f.id)) })
        f.stack.forEachIndexed { i, l ->
            FilterChip(selected = i == sel, onClick = { onSelect(if (i == sel) null else i) }, label = { Text("+ ${nameOf(l.id)}") })
        }
    }
    if (sel != null) {
        LabeledSlider("Cường độ ${nameOf(f.stack[sel].id)}", f.stack[sel].intensity, 0f..1f,
            onChange = { v -> vm.update { s -> s.copy(filter = setStackedIntensity(s.filter, sel, v)) } },
            onCommit = vm::commit, reset = 1f)
        TextButton(onClick = {
            vm.applyStep { s -> s.copy(filter = removeStacked(s.filter, sel)) }
            onSelect(null)
        }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Gỡ") }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LookRow(
    items: List<LookItem>,
    selectedId: String,
    favourites: Set<String>,
    onClick: (String) -> Unit,
    onLongClick: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        items(items) { item ->
            val selected = item.id == selectedId
            val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
            Text(
                (if (item.id in favourites) "★ " else "") + item.name,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .combinedClickable(onClick = { onClick(item.id) }, onLongClick = { onLongClick(item.id) })
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

private fun readCube(context: Context, uri: android.net.Uri): String =
    readLimited(context, uri, MAX_CUBE_BYTES)

/** Reads at most [limit] bytes; larger files are rejected instead of loaded into memory. */
private fun readLimited(context: Context, uri: android.net.Uri, limit: Int): String {
    val stream = context.contentResolver.openInputStream(uri) ?: error("không mở được file")
    stream.use {
        // readNBytes needs API 33; minSdk is 29, so read in chunks and stop at the limit.
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = it.read(chunk)
            if (n < 0) break
            total += n
            require(total <= limit) { "file lớn hơn ${limit / 1024} KB" }
            out.write(chunk, 0, n)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}

private fun displayName(context: Context, uri: android.net.Uri): String {
    val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "LUT"
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: fallback
}
