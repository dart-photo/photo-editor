package app.lumen.editor.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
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
import app.lumen.editor.LumenApp
import app.lumen.editor.data.ExportFormat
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
        Label(stringResource(R.string.home_settings_version, versionName(context)))
        Label(stringResource(R.string.home_settings_offline))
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
