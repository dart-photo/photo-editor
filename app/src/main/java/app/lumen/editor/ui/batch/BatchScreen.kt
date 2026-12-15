package app.lumen.editor.ui.batch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.editor.LumenApp
import app.lumen.editor.data.BatchPlan
import app.lumen.editor.data.EditClipboard
import app.lumen.editor.data.ExportOptions
import app.lumen.editor.data.ImageIO
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.ui.theme.brandButtonColors

private const val THUMB_SIDE = 256

/** Applies one recipe to many photos and saves them all to the gallery. */
@Composable
fun BatchScreen(vm: BatchViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    // A real (if tiny) size is needed, otherwise the GL surface is never created.
    val previewView = remember { PreviewView(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> previewView.onResume()
                Lifecycle.Event.ON_PAUSE -> previewView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val items = vm.items
    val (done, failed, _) = BatchPlan.summary(items)
    val total = items.size

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text(stringResource(if (vm.finished) R.string.batch_done else R.string.batch_back)) }
            Text(stringResource(R.string.batch_title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
            AndroidView(factory = { previewView }, modifier = Modifier.size(1.dp))
        }
        Text(pluralStringResource(R.plurals.batch_photos, total, total), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))

        Text(stringResource(R.string.batch_recipe), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = vm.useClipboard,
                enabled = EditClipboard.hasContent && !vm.running,
                onClick = vm::chooseClipboard,
                label = { Text(stringResource(R.string.batch_clipboard)) },
            )
            vm.presetList.forEach { p ->
                FilterChip(
                    selected = !vm.useClipboard && vm.selectedPreset == p.id,
                    enabled = !vm.running,
                    onClick = { vm.choosePreset(p.id) },
                    label = { Text(p.name) },
                )
            }
        }
        Row(Modifier.padding(bottom = 4.dp)) {
            FilterChip(
                selected = vm.matchFirst,
                enabled = !vm.running && !vm.finished,
                onClick = vm::toggleMatchFirst,
                label = { Text(stringResource(R.string.batch_match_first)) },
            )
        }
        // "Tách nền" (13 C5): cut every photo out, transparent PNG or on a plain colour.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.batch_cutout), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyMedium)
            BatchPlan.CUTOUT_CHOICES.forEach { choice ->
                FilterChip(
                    selected = vm.cutout == choice,
                    enabled = !vm.running && !vm.finished,
                    onClick = { vm.chooseCutout(choice) },
                    label = {
                        Text(stringResource(when (choice) {
                            "white" -> R.string.batch_cutout_white
                            "grey" -> R.string.batch_cutout_grey
                            else -> R.string.batch_cutout_clear
                        }))
                    },
                )
            }
        }
        // "Watermark" (13 D5): stamp one saved watermark on every photo.
        if (vm.markList.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.batch_watermark), color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyMedium)
                vm.markList.forEach { m ->
                    FilterChip(
                        selected = vm.selectedMark == m.id,
                        enabled = !vm.running && !vm.finished,
                        onClick = { vm.chooseMark(m.id) },
                        label = { Text(m.text.ifBlank { stringResource(R.string.tb_wm_logo) }, maxLines = 1) },
                    )
                }
            }
        }
        if (!EditClipboard.hasContent && vm.presetList.isEmpty()) {
            Text(stringResource(R.string.batch_no_recipe), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        val settings = remember { (context.applicationContext as LumenApp).settings.load() }
        Button(
            colors = brandButtonColors(),
            enabled = vm.canStart,
            onClick = { vm.start(context, previewView, ExportOptions(settings.exportFormat, settings.exportQuality, settings.editorExportSize)) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        ) { Text(stringResource(R.string.batch_apply_all)) }

        if (vm.running || vm.finished) {
            val handled = done + failed
            LinearProgressIndicator(progress = { if (total == 0) 0f else handled.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            Text(
                if (vm.finished) stringResource(R.string.batch_result, done, failed) else stringResource(R.string.batch_progress, done, total),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            // Keyed by index: the same photo can be picked twice, so paths are not unique.
            itemsIndexed(items, key = { index, _ -> index }) { _, item ->
                val thumb by produceState<ImageBitmap?>(null, item.path) {
                    value = runCatching { ImageIO.decode(item.path, THUMB_SIDE).asImageBitmap() }.getOrNull()
                }
                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    val (mark, tint) = when (item.status) {
                        "done" -> "✓" to Color(0xFF43A047)
                        "failed" -> "!" to Color(0xFFE53935)
                        else -> "…" to Color.Black.copy(alpha = 0.5f)
                    }
                    Text(
                        mark,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).background(tint).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
