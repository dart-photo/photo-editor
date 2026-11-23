package app.lumen.editor.ui.slideshow

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.BuiltinSlideshowPresets
import app.lumen.editor.data.SlideshowPreset
import app.lumen.editor.data.SlideshowPresetStore
import app.lumen.editor.engine.BeatStyle
import app.lumen.editor.engine.Transition
import app.lumen.editor.ui.common.readPresetText
import app.lumen.editor.ui.common.sharePresetText
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@StringRes
private fun builtinName(id: String): Int = when (id.removePrefix(SlideshowPresetStore.BUILTIN_PREFIX)) {
    "beat_drop" -> R.string.slp_beat_drop
    "hype" -> R.string.slp_hype
    "glitch" -> R.string.slp_glitch
    "flash" -> R.string.slp_flash
    "story" -> R.string.slp_story
    "travel" -> R.string.slp_travel
    "memories" -> R.string.slp_memories
    "cinematic" -> R.string.slp_cinematic
    else -> R.string.slp_gentle
}

/** A short line under a preset name: what it does, e.g. "9:16 · 1s · Mờ dần · ♪ Rung". */
@Composable
private fun summary(p: SlideshowPreset, withMusic: Boolean): String {
    val l = p.look
    val beat = stringResource(
        when (l.beatStyle) {
            BeatStyle.Mix -> R.string.slide_beat_mix; BeatStyle.Punch -> R.string.slide_beat_punch; BeatStyle.Shake -> R.string.slide_beat_shake
            BeatStyle.Glitch -> R.string.slide_beat_glitch; BeatStyle.Flash -> R.string.slide_beat_flash; BeatStyle.Cuts -> R.string.slide_beat_cuts
        },
    )
    val move = stringResource(
        when (l.transition) { Transition.Fade -> R.string.slide_fade; Transition.Slide -> R.string.slide_slide; Transition.KenBurns -> R.string.slide_kenburns },
    )
    // With music the transition is not used (cuts on the beat), so only the beat effect is named.
    val effect = if (withMusic) "♪ $beat" else "$move · ♪ $beat"
    val s = if (l.seconds % 1f == 0f) l.seconds.toInt().toString() else l.seconds.toString()
    return "${l.ratio.first}:${l.ratio.second} · ${s}s · $effect"
}

/**
 * Slideshow presets, managed like the photo presets: "Có sẵn" (built in), "Của tôi" (saved here or imported; hold one
 * to share or delete it), and "Lưu preset" / "Nhập từ file".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SlideshowPresetSection(vm: SlideshowViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var askName by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val withMusic = vm.music != null
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { readPresetText(context, uri) }.mapCatching { vm.importPreset(it).getOrThrow() } }
            result.onSuccess { Toast.makeText(context, Strings.t(R.string.preset_imported, it.name), Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(context, Strings.t(R.string.preset_import_failed, it.message ?: ""), Toast.LENGTH_LONG).show() }
        }
    }

    Text(stringResource(R.string.slp_section), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    Text(stringResource(R.string.preset_builtin_section), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BuiltinSlideshowPresets.ALL.forEach { p ->
            PresetTile(stringResource(builtinName(p.id)), summary(p, withMusic), vm.isApplied(p), onClick = { vm.applyPreset(p) })
        }
    }
    Text(stringResource(R.string.preset_mine_section), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
    val mine = vm.myPresets
    if (mine.isEmpty()) {
        Text(stringResource(R.string.slp_mine_empty), style = MaterialTheme.typography.bodySmall)
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            mine.forEach { p ->
                Box {
                    PresetTile(p.name, summary(p, withMusic), vm.isApplied(p), onClick = { vm.applyPreset(p) }, onLongClick = { menuFor = p.id })
                    DropdownMenu(expanded = menuFor == p.id, onDismissRequest = { menuFor = null }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.preset_share)) }, onClick = {
                            menuFor = null
                            vm.presetStore?.let { sharePresetText(context, p.name, it.exportJson(p)) }
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.preset_delete)) }, onClick = {
                            menuFor = null
                            vm.deletePreset(p.id)
                        })
                    }
                }
            }
        }
        Text(stringResource(R.string.preset_mine_hint), style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { askName = true }) { Text(stringResource(R.string.preset_save)) }
        OutlinedButton(onClick = { importPicker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.preset_import)) }
    }

    if (askName) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text(stringResource(R.string.preset_save)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.preset_name)) })
                    Text(stringResource(R.string.slp_save_note), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    askName = false
                    vm.savePreset(name)?.let { Toast.makeText(context, Strings.t(R.string.preset_saved, it.name), Toast.LENGTH_SHORT).show() }
                }, enabled = name.isNotBlank()) { Text(stringResource(R.string.preset_save_confirm)) }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text(stringResource(R.string.core_cancel)) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PresetTile(name: String, detail: String, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.secondaryContainer else colors.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
        modifier = Modifier
            .semantics { role = Role.Button; this.selected = selected }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}
