package app.lumen.editor.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
import androidx.compose.ui.unit.dp
import app.lumen.editor.ui.theme.LumenLogo
import app.lumen.editor.LumenApp
import app.lumen.editor.data.ExportFormat
import app.lumen.editor.data.ModelPack
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.data.ModelDownloader
import app.lumen.editor.ui.common.formatPackSize
import app.lumen.editor.ui.common.PackProgress
import app.lumen.editor.ui.common.downloadFailureMessage
import app.lumen.editor.ui.common.packNameRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val EDITOR_SIZES: List<Pair<Int?, Int>> = listOf(R.string.home_settings_size_original to Int.MAX_VALUE, null to 4096, null to 2048, null to 1080)
private val LANGUAGE_LABELS = listOf("system" to R.string.home_settings_language_system, "vi" to R.string.home_settings_language_vi, "en" to R.string.home_settings_language_en)
private val THEME_LABELS = listOf("system" to R.string.home_settings_theme_system, "dark" to R.string.home_settings_theme_dark, "light" to R.string.home_settings_theme_light)
private val COLLAGE_SIZES = listOf(2000, 3000, 4000, 6000)

@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as LumenApp
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(app.settings.load()) }
    var draftBytes by remember { mutableLongStateOf(0L) }
    var lutCount by remember { mutableStateOf(0) }
    var presetCount by remember { mutableStateOf(0) }
    var quality by remember { mutableStateOf(settings.exportQuality.toFloat()) }

    // Every change is saved at once, so there is no "apply" button to forget.
    fun update(next: app.lumen.editor.data.AppSettings) {
        settings = next
        app.settings.save(next)
    }

    // Language and theme are read when the activity starts, so a change recreates it.
    fun updateAndRecreate(next: app.lumen.editor.data.AppSettings) {
        update(next)
        context.findActivity()?.recreate()
    }

    suspend fun refreshStorage() {
        withContext(Dispatchers.IO) {
            draftBytes = app.drafts.storageBytes()
            lutCount = app.luts.list().size
            presetCount = app.presets.list().size
        }
    }
    LaunchedEffect(Unit) { refreshStorage() }

    var installed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleting by remember { mutableStateOf<ModelPack?>(null) }
    var deletingAll by remember { mutableStateOf(false) }
    // Bytes of imported model files (bundled ones are not counted: they cannot be removed).
    var importedBytes by remember { mutableStateOf(0L) }
    suspend fun refreshPacks() {
        installed = withContext(Dispatchers.IO) { ModelPacks.ALL.filter { app.modelStore.isInstalled(it) }.map { it.id }.toSet() }
        importedBytes = withContext(Dispatchers.IO) {
            ModelPacks.ALL.flatMap { it.files }.sumOf { app.modelStore.file(it.name)?.length() ?: 0L }
        }
    }
    // Loaded sessions hold the old files; drop them so the next use asks for the pack again.
    fun releaseModels() {
        app.hairSegmenter.close()
        app.poseDetector.close()
        app.models.close()
    }
    LaunchedEffect(Unit) { refreshPacks() }
    // Downloads run app-wide; here they only update the rows and report how they ended.
    val downloading by app.modelDownloads.progress.collectAsState()
    LaunchedEffect(Unit) {
        app.modelDownloads.outcomes.collect { o ->
            refreshPacks()
            val msg = when (o) {
                is ModelDownloader.Outcome.Installed -> Strings.t(R.string.core_model_installed)
                is ModelDownloader.Outcome.Corrupt -> Strings.t(R.string.pack_download_corrupt)
                is ModelDownloader.Outcome.Failed -> downloadFailureMessage(o)
                is ModelDownloader.Outcome.Cancelled -> null
            }
            if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.home_settings_back)) }
            Text(stringResource(R.string.home_settings_title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        }

        Section(stringResource(R.string.home_settings_save_section))
        Label(stringResource(R.string.home_settings_format))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportFormat.entries.forEach { f ->
                FilterChip(selected = f == settings.exportFormat, onClick = { update(settings.copy(exportFormat = f)) }, label = { Text(f.label) })
            }
        }
        if (settings.exportFormat.lossy) {
            Label(stringResource(R.string.home_settings_quality, quality.roundToInt()))
            Slider(
                value = quality,
                onValueChange = { quality = it },
                onValueChangeFinished = { update(settings.copy(exportQuality = quality.roundToInt())) },
                valueRange = 70f..100f,
                modifier = Modifier.systemGestureExclusion(),
            )
        }
        Label(stringResource(R.string.home_settings_edit_size))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EDITOR_SIZES.forEach { (labelRes, side) ->
                FilterChip(selected = side == settings.editorExportSize, onClick = { update(settings.copy(editorExportSize = side)) }, label = { Text(if (labelRes != null) stringResource(labelRes) else "$side") })
            }
        }
        Label(stringResource(R.string.home_settings_collage_size))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            COLLAGE_SIZES.forEach { side ->
                FilterChip(selected = side == settings.collageExportSize, onClick = { update(settings.copy(collageExportSize = side)) }, label = { Text("$side") })
            }
        }

        Section(stringResource(R.string.home_settings_storage_section))
        Label(stringResource(R.string.home_settings_drafts_size, formatMb(draftBytes)))
        Label(stringResource(R.string.home_settings_counts, lutCount, presetCount))
        TextButton(onClick = {
            scope.launch {
                val freed = app.drafts.cleanOrphanSources()
                Toast.makeText(context, Strings.t(R.string.home_freed, formatMb(freed)), Toast.LENGTH_SHORT).show()
                refreshStorage()
            }
        }) { Text(stringResource(R.string.home_clean_storage)) }

        // Collapsed by default so Settings stays short; a running download opens it so the progress is visible.
        var packsOpen by rememberSaveable { mutableStateOf(packGroupStartsOpen(downloading.size)) }
        LaunchedEffect(downloading.isNotEmpty()) { if (downloading.isNotEmpty()) packsOpen = true }
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp).clickable { packsOpen = !packsOpen }
                .semantics { stateDescription = if (packsOpen) "expanded" else "collapsed" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.pack_settings_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Label(stringResource(R.string.pack_group_summary, installed.size, ModelPacks.ALL.size, formatPackSize(importedBytes)))
            }
            Icon(
                if (packsOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(if (packsOpen) R.string.pack_group_collapse else R.string.pack_group_expand),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        AnimatedVisibility(packsOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(stringResource(R.string.pack_settings_note))
                ModelPacks.ALL.forEach { pack ->
                    val isIn = pack.id in installed
                    val progress = downloading[pack.id]
                    val actions = packActions(isIn, progress != null, pack.files.any { app.modelStore.file(it.name) != null })
                    // Name and status on the left, actions on the right: one line per pack keeps the list short.
                    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(packNameRes(pack.id)), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
                                Label(stringResource(if (isIn) R.string.pack_installed else R.string.pack_missing) + " · " + formatPackSize(pack.bytes) + " · " + pack.licence)
                            }
                            actions.forEach { a ->
                                when (a) {
                                    PackAction.Download -> TextButton(onClick = { app.modelDownloads.start(pack) }) { Text(stringResource(R.string.pack_download_short)) }
                                    PackAction.Cancel -> TextButton(onClick = { app.modelDownloads.cancel(pack.id) }) { Text(stringResource(R.string.pack_cancel_short)) }
                                    PackAction.Remove -> TextButton(
                                        onClick = { deleting = pack },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    ) { Text(stringResource(R.string.pack_delete)) }
                                }
                            }
                        }
                        if (progress != null) PackProgress(progress, Modifier.padding(top = 4.dp))
                    }
                }
                if (importedBytes > 0L) {
                    OutlinedButton(
                        onClick = { deletingAll = true },
                        enabled = downloading.isEmpty(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(R.string.pack_delete_all)) }
                }
            }
        }

        Section(stringResource(R.string.home_settings_language_section))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LANGUAGE_LABELS.forEach { (code, labelRes) ->
                FilterChip(selected = code == settings.language, onClick = { if (code != settings.language) updateAndRecreate(settings.copy(language = code)) }, label = { Text(stringResource(labelRes)) })
            }
        }

        Section(stringResource(R.string.home_settings_theme_section))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            THEME_LABELS.forEach { (code, labelRes) ->
                FilterChip(selected = code == settings.theme, onClick = { if (code != settings.theme) updateAndRecreate(settings.copy(theme = code)) }, label = { Text(stringResource(labelRes)) })
            }
        }

        Section(stringResource(R.string.home_settings_about_section))
        LumenLogo(64.dp, Modifier.padding(vertical = 8.dp))
        Label(stringResource(R.string.home_settings_version, versionName(context)))
        // The one-line description that used to sit under the Home header.
        Label(stringResource(R.string.home_tagline))
        Label(stringResource(R.string.home_settings_offline))
        var showLicenses by remember { mutableStateOf(false) }
        TextButton(onClick = { showLicenses = true }) { Text(stringResource(R.string.settings_licenses_button)) }
        if (showLicenses) {
            AlertDialog(
                onDismissRequest = { showLicenses = false },
                title = { Text(stringResource(R.string.settings_licenses_title)) },
                text = { Text(stringResource(R.string.settings_licenses_body), style = MaterialTheme.typography.bodySmall) },
                confirmButton = {
                    TextButton(onClick = { showLicenses = false }) { Text(stringResource(R.string.settings_licenses_close)) }
                },
            )
        }
    }

    if (deletingAll) {
        AlertDialog(
            onDismissRequest = { deletingAll = false },
            title = { Text(stringResource(R.string.pack_delete_all_title)) },
            text = { Text(stringResource(R.string.pack_delete_all_message, formatPackSize(importedBytes))) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingAll = false
                        scope.launch {
                            withContext(Dispatchers.IO) { ModelPacks.ALL.forEach { app.modelStore.delete(it) } }
                            releaseModels()
                            refreshPacks()
                            Toast.makeText(context, Strings.t(R.string.pack_deleted_all), Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.pack_delete)) }
            },
            dismissButton = { TextButton(onClick = { deletingAll = false }) { Text(stringResource(R.string.core_cancel)) } },
        )
    }

    deleting?.let { pack ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.pack_delete_title, stringResource(packNameRes(pack.id)))) },
            text = { Text(stringResource(R.string.pack_delete_message, formatPackSize(pack.bytes))) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        withContext(Dispatchers.IO) { app.modelStore.delete(pack) }
                        releaseModels()
                        refreshPacks()
                        Toast.makeText(context, Strings.t(R.string.pack_deleted), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(stringResource(R.string.pack_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.core_cancel)) } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f))
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun formatMb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)

// The PackageInfoFlags overload only exists on API 33+, so older devices take the int overload.
@Suppress("DEPRECATION")
private fun versionName(context: Context): String =
    runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            pm.getPackageInfo(context.packageName, 0)
        }
        info.versionName
    }.getOrNull() ?: "?"
