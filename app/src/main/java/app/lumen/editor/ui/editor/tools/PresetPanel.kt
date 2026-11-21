package app.lumen.editor.ui.editor.tools

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.LumenApp
import app.lumen.editor.R
import app.lumen.editor.data.BuiltinPresets
import app.lumen.editor.data.Preset
import app.lumen.editor.data.Presets
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.common.readPresetText
import app.lumen.editor.ui.common.sharePreset
import app.lumen.editor.ui.editor.DemoTile
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.RequestDemos
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Display name of a built-in preset (ids from BuiltinPresets). */
@StringRes
fun builtinPresetNameRes(id: String): Int = when (id.removePrefix(Presets.BUILTIN_PREFIX)) {
    "natural_portrait" -> R.string.preset_natural_portrait
    "bright_skin" -> R.string.preset_bright_skin
    "clear" -> R.string.preset_clear
    "landscape" -> R.string.preset_landscape
    "night" -> R.string.preset_night
    "film" -> R.string.preset_film
    "vintage" -> R.string.preset_vintage
    else -> R.string.preset_mono
}

/**
 * "Preset": one tap applies a whole look (colour, filter, effect, face retouch and makeup). "Tự động" picks and tunes a
 * built-in preset for this photo; "Của tôi" holds presets saved from earlier edits, which can be shared as a file.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PresetPanel(state: EditState, vm: EditorViewModel) {
    val context = LocalContext.current
    val app = context.applicationContext as LumenApp
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val mine = remember(version) { app.presets.list() }
    var askName by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Preset?>(null) }
    val busy = vm.presetBusy

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { readPresetText(context, uri) }.mapCatching { text ->
                    val known = app.luts.list().map { it.id }.toSet()
                    app.presets.importJson(text) { it in known }.getOrThrow()
                }
            }
            result.onSuccess {
                version++
                Toast.makeText(context, Strings.t(R.string.preset_imported, it.name), Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, Strings.t(R.string.preset_import_failed, it.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        // Fixed height so the photo does not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.preset_builtin_section), style = MaterialTheme.typography.labelLarge)
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        // Demo pictures: each preset's colour on the sample photo; "Tự động" shows the sample tuned automatically.
        val demoSample = remember { android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.demo_macaw) }
        val autoDemo = remember(demoSample) {
            val px = IntArray(demoSample.width * demoSample.height)
            demoSample.getPixels(px, 0, demoSample.width, 0, 0, demoSample.width, demoSample.height)
            Presets.auto(px, demoSample.width, demoSample.height, hasFaces = false)
        }
        RequestDemos(
            listOf("preset:auto" to Presets.apply(autoDemo, EditState())) +
                BuiltinPresets.ALL.map { "preset:${it.id}" to Presets.apply(it, EditState()) } +
                mine.map { "preset:${it.id}" to Presets.apply(it, EditState()) },
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DemoTile("preset:auto", stringResource(R.string.preset_auto), vm.lastPreset == Presets.AUTO_ID, onClick = { vm.autoPreset() }, enabled = !busy)
            BuiltinPresets.ALL.forEach { p ->
                DemoTile("preset:${p.id}", stringResource(builtinPresetNameRes(p.id)), vm.lastPreset == p.id, onClick = { vm.applyPreset(p) }, enabled = !busy)
            }
        }

        Text(stringResource(R.string.preset_mine_section), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (mine.isEmpty()) {
            Text(stringResource(R.string.preset_mine_empty), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                mine.forEach { p ->
                    Box {
                        DemoTile(
                            "preset:${p.id}", p.name, vm.lastPreset == p.id,
                            onClick = { vm.applyPreset(p) }, onLongClick = { menuFor = p }, enabled = !busy,
                        )
                        DropdownMenu(expanded = menuFor?.id == p.id, onDismissRequest = { menuFor = null }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.preset_share)) }, onClick = {
                                menuFor = null
                                sharePreset(context, app.presets, p)
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.preset_delete)) }, onClick = {
                                menuFor = null
                                app.presets.delete(p.id)
                                version++
                            })
                        }
                    }
                }
            }
            Text(stringResource(R.string.preset_mine_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { askName = true }) { Text(stringResource(R.string.preset_save)) }
            OutlinedButton(onClick = { importPicker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.preset_import)) }
        }
    }

    if (askName) {
        var name by remember { mutableStateOf("") }
        val withFace = Presets.faceTemplate(state) != null
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text(stringResource(R.string.preset_save)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.preset_name)) })
                    Text(
                        stringResource(if (withFace) R.string.preset_save_note_face else R.string.preset_save_note),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val saved = app.presets.save(name, state)
                    askName = false
                    version++
                    Toast.makeText(context, Strings.t(R.string.preset_saved, saved.name), Toast.LENGTH_SHORT).show()
                }, enabled = name.isNotBlank()) { Text(stringResource(R.string.preset_save_confirm)) }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text(stringResource(R.string.core_cancel)) } },
        )
    }
}
