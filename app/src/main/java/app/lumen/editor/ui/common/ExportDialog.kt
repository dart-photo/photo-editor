package app.lumen.editor.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.data.ExportFormat
import app.lumen.editor.data.ExportOptions
import kotlin.math.roundToInt
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** One selectable output size: [maxSide] is the long side in pixels. */
data class SizeOption(val label: String, val maxSide: Int, @StringRes val labelRes: Int? = null)

/** Asks for format, size and quality before saving. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportDialog(
    sizes: List<SizeOption>,
    defaults: ExportOptions,
    onDismiss: () -> Unit,
    allowUpscale: Boolean = false,
    onExport: (ExportOptions) -> Unit,
) {
    var upscale by remember { mutableIntStateOf(1) }
    var format by remember { mutableStateOf(defaults.format) }
    // An unknown default size falls back to the first option.
    var sizeIndex by remember { mutableIntStateOf(sizes.indexOfFirst { it.maxSide == defaults.maxSide }.coerceAtLeast(0)) }
    var quality by remember { mutableFloatStateOf(defaults.quality.toFloat().coerceIn(70f, 100f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.core_export_title)) },
        text = {
            Column {
                Text(stringResource(R.string.core_export_format), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportFormat.entries.forEach { f ->
                        FilterChip(selected = f == format, onClick = { format = f }, label = { Text(f.label) })
                    }
                }
                Text(stringResource(R.string.core_export_size), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
                // Wraps: four size chips do not fit one line in English ("Original").
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sizes.forEachIndexed { i, s ->
                        FilterChip(selected = i == sizeIndex, onClick = { sizeIndex = i }, label = { Text(s.labelRes?.let { stringResource(it) } ?: s.label) })
                    }
                }
                if (allowUpscale) {
                    Text(stringResource(R.string.sr_title), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to R.string.sr_off, 2 to R.string.sr_x2, 4 to R.string.sr_x4).forEach { (f, label) ->
                            FilterChip(selected = upscale == f, onClick = { upscale = f }, label = { Text(stringResource(label)) })
                        }
                    }
                    if (upscale > 1) {
                        Text(stringResource(R.string.sr_hint), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (format.lossy) {
                    Text(stringResource(R.string.core_export_quality, quality.roundToInt()), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
                    Slider(value = quality, onValueChange = { quality = it }, valueRange = 70f..100f)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onExport(ExportOptions(format, quality.roundToInt(), sizes[sizeIndex].maxSide, upscale)) }) { Text(stringResource(R.string.core_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.core_cancel)) } },
    )
}
