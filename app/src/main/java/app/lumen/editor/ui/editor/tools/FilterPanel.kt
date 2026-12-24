package app.lumen.editor.ui.editor.tools

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
import android.content.Context
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import app.lumen.editor.ui.common.rememberPhotoPicker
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import app.lumen.editor.data.ImageIO
import app.lumen.editor.engine.ColorTransfer
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FilterGroup(@StringRes val label: Int) {
    All(R.string.ta_filter_all), Favourite(R.string.ta_filter_favourite), Mine(R.string.ta_filter_mine)
}

private const val MAX_CUBE_BYTES = 20 * 1024 * 1024
// The reference photo only feeds colour statistics; a small decode is plenty.
private const val MATCH_REF_SIDE = 512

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
    // While on, the next picked filter is appended to the stack instead of replacing the main one.
    var adding by remember { mutableStateOf(false) }
    var layerSel by remember { mutableStateOf<Int?>(null) }

    val favourites = remember(version) { app.presets.favourites() }
    val userLuts = remember(version) { app.luts.list() }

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
                    Toast.makeText(context, Strings.t(R.string.ta_filter_cube_invalid, it.message ?: Strings.t(R.string.ta_filter_unreadable)), Toast.LENGTH_LONG).show()
                }
        }
    }

    // i18n: core Names (lookNameRes) for the built-in look names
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
    fun regionFull() = Toast.makeText(context, Strings.t(R.string.ta_filter_regions_full, MaskedRegion.MAX), Toast.LENGTH_SHORT).show()
    // Opens (or creates) a filter-removing region; null kind = brush.
    fun removeFrom(kind: String, invert: Boolean = false) {
        val pick = ensureFilterRegion(state.regions, kind, invert)
        if (pick == null) { regionFull(); return }
        vm.applyStep { s -> ensureFilterRegion(s.regions, kind, invert)?.let { s.copy(regions = it.regions) } ?: s }
        if (kind == "brush") onEditRegion(pick.index)
    }
    val hasCutout = vm.cutoutMask != null
    val refPicker = rememberPhotoPicker { uris ->
        val uri = uris.firstOrNull() ?: return@rememberPhotoPicker
        scope.launch {
            runCatching { ImageIO.decodeUri(context, uri, MATCH_REF_SIDE) }
                .onSuccess { vm.matchColors(it) }
                .onFailure { Toast.makeText(context, Strings.t(R.string.ta_filter_unreadable), Toast.LENGTH_SHORT).show() }
        }
    }
    // "Trích bộ lọc": the match alone as a .cube in the user LUT library, like an imported file.
    fun extract() {
        val m = state.filter.match ?: return
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val name = Strings.t(R.string.ta_match_lut_name, java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date()))
                    val text = ColorTransfer.toCube(m, name)
                    val entry = app.luts.import(name, text).getOrThrow()
                    Looks.registerCustom(entry.id, CubeLut.parse(text).getOrThrow().toLooksTexture())
                    entry
                }
            }
            result.onSuccess {
                version++
                Toast.makeText(context, Strings.t(R.string.ta_match_extracted, it.name), Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(context, it.message ?: Strings.t(R.string.ta_filter_unreadable), Toast.LENGTH_LONG).show() }
        }
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            items(FilterGroup.entries) { g ->
                FilterChip(selected = group == g, onClick = { group = g }, label = { Text(stringResource(g.label)) })
            }
        }
        Spacer(Modifier.height(8.dp))
        when (group) {
            FilterGroup.All, FilterGroup.Favourite -> {
                val shown = if (group == FilterGroup.All) all else all.filter { it.id in favourites }
                if (shown.isEmpty()) {
                    Hint(stringResource(R.string.ta_filter_hint_favourite))
                } else {
                    LookRow(shown, state.filter.id, favourites,
                        onClick = { id -> pick(id) },
                        onLongClick = { id -> app.presets.toggleFavourite(id); version++ })
                }
            }
            FilterGroup.Mine -> {
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.ta_filter_import_cube))
                }
                if (userLuts.isEmpty()) {
                    Hint(stringResource(R.string.ta_filter_hint_no_lut))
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
        }
        if (state.filter.id != "none") {
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(nameOf(state.filter.id), style = MaterialTheme.typography.labelLarge)
                TextButton(
                    onClick = {
                        adding = false
                        layerSel = null
                        vm.applyStep { s -> s.copy(filter = s.filter.copy(id = "none", intensity = 1f, stack = emptyList())) }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.ta_filter_remove)) }
            }
            LabeledSlider(stringResource(R.string.ta_intensity), state.filter.intensity, 0f..1f,
                onChange = { v -> vm.update { s -> s.copy(filter = s.filter.copy(intensity = v)) } },
                onCommit = vm::commit, reset = 1f)
            StackSection(state, ::nameOf, adding, { adding = it }, layerSel, { layerSel = it }, vm)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.ta_filter_by_region), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { removeFrom("brush") }) { Text(stringResource(R.string.ta_filter_brush_remove)) }
                OutlinedButton(onClick = { removeFrom("subject") }, enabled = hasCutout) { Text(stringResource(R.string.ta_filter_keep_subject)) }
                OutlinedButton(onClick = { removeFrom("subject", invert = true) }, enabled = hasCutout) { Text(stringResource(R.string.ta_filter_keep_background)) }
            }
            if (!hasCutout) Hint(stringResource(R.string.ta_filter_hint_cutout))
        }
        // 13 A4: colour match to a reference photo (system photo picker, no permission).
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.ta_match_title), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
        val match = state.filter.match
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { refPicker.launch() },
                enabled = !vm.matchBusy && vm.preview != null,
            ) { Text(stringResource(if (match == null) R.string.ta_match_pick else R.string.ta_match_repick)) }
            if (match != null) {
                OutlinedButton(onClick = ::extract) { Text(stringResource(R.string.ta_match_extract)) }
                TextButton(onClick = { vm.applyStep { s -> s.copy(filter = s.filter.copy(match = null)) } }) { Text(stringResource(R.string.ta_match_remove)) }
            }
        }
        if (match != null) {
            LabeledSlider(stringResource(R.string.ta_match_strength), match.strength, 0f..1f,
                onChange = { v -> vm.update { s -> s.copy(filter = s.filter.copy(match = s.filter.match?.copy(strength = v))) } },
                onCommit = vm::commit, reset = 0.8f)
        }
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
            Text(stringResource(if (adding) R.string.ta_filter_stack_picking else R.string.ta_filter_stack_add))
        }
        if (!canStack(f)) Text(stringResource(R.string.ta_filter_stack_full, MAX_STACKED + 1), style = MaterialTheme.typography.bodySmall)
    }
    if (f.stack.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = false, onClick = {}, label = { Text(nameOf(f.id)) })
        f.stack.forEachIndexed { i, l ->
            FilterChip(selected = i == sel, onClick = { onSelect(if (i == sel) null else i) }, label = { Text("+ ${nameOf(l.id)}") })
        }
    }
    if (sel != null) {
        LabeledSlider(stringResource(R.string.ta_filter_stack_intensity, nameOf(f.stack[sel].id)), f.stack[sel].intensity, 0f..1f,
            onChange = { v -> vm.update { s -> s.copy(filter = setStackedIntensity(s.filter, sel, v)) } },
            onCommit = vm::commit, reset = 1f)
        TextButton(onClick = {
            vm.applyStep { s -> s.copy(filter = removeStacked(s.filter, sel)) }
            onSelect(null)
        }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.ta_filter_stack_remove)) }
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
    // Each look shows the sample photo through it (DemoThumbs).
    app.lumen.editor.ui.editor.RequestDemos(items.map { "look:${it.id}" to EditState(filter = app.lumen.editor.model.FilterState(it.id, 1f)) })
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
        items(items) { item ->
            app.lumen.editor.ui.editor.DemoTile(
                key = "look:${item.id}",
                label = (if (item.id in favourites) "★ " else "") + item.name,
                selected = item.id == selectedId,
                onClick = { onClick(item.id) },
                onLongClick = { onLongClick(item.id) },
            )
        }
    }
}

private fun readCube(context: Context, uri: android.net.Uri): String =
    readLimited(context, uri, MAX_CUBE_BYTES)

/** Reads at most [limit] bytes; larger files are rejected instead of loaded into memory. */
private fun readLimited(context: Context, uri: android.net.Uri, limit: Int): String {
    val stream = context.contentResolver.openInputStream(uri) ?: error(Strings.t(R.string.ta_filter_open_failed))
    stream.use {
        // readNBytes needs API 33; minSdk is 29, so read in chunks and stop at the limit.
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = it.read(chunk)
            if (n < 0) break
            total += n
            require(total <= limit) { Strings.t(R.string.ta_filter_too_big, limit / 1024) }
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
