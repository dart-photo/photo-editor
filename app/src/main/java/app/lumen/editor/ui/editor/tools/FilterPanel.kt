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
import androidx.compose.foundation.layout.Column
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
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.EditState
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
fun FilterPanel(state: EditState, vm: EditorViewModel) {
    val context = LocalContext.current
    val app = context.applicationContext as LumenApp
    val scope = rememberCoroutineScope()
    var group by remember { mutableStateOf(FilterGroup.All) }
    // Bumped after every store change so the lists below re-read from disk.
    var version by remember { mutableIntStateOf(0) }
    var askName by remember { mutableStateOf(false) }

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

    val all = Looks.all.map { LookItem(it.id, it.name) } + userLuts.map { LookItem(it.id, it.name) }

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
                        onClick = { id -> vm.applyStep { s -> s.copy(filter = s.filter.copy(id = id)) } },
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
                        onClick = { id -> vm.applyStep { s -> s.copy(filter = s.filter.copy(id = id)) } },
                        onLongClick = { id ->
                            app.luts.delete(id)
                            if (state.filter.id == id) vm.applyStep { s -> s.copy(filter = s.filter.copy(id = "none")) }
                            version++
                        })
                }
            }
            FilterGroup.Recipe -> {
                OutlinedButton(onClick = { askName = true }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Lưu công thức")
                }
                if (presets.isEmpty()) {
                    Hint("Lưu tổ hợp chỉnh, đường cong, màu và bộ lọc hiện tại để áp lại một chạm. Giữ lâu để xoá")
                } else {
                    Spacer(Modifier.height(8.dp))
                    LookRow(presets.map { LookItem(it.id, it.name) }, "", emptySet(),
                        onClick = { id -> presets.firstOrNull { it.id == id }?.let { p -> vm.applyStep { s -> app.presets.apply(p, s) } } },
                        onLongClick = { id -> app.presets.delete(id); version++ })
                }
            }
        }
        if (state.filter.id != "none") {
            Spacer(Modifier.height(8.dp))
            LabeledSlider("Cường độ", state.filter.intensity, 0f..1f,
                onChange = { v -> vm.update { s -> s.copy(filter = s.filter.copy(intensity = v)) } },
                onCommit = vm::commit, reset = 1f)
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

/** Reads at most 20 MB; larger files are rejected instead of loaded into memory. */
private fun readCube(context: Context, uri: android.net.Uri): String {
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
            require(total <= MAX_CUBE_BYTES) { "file lớn hơn 20 MB" }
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
