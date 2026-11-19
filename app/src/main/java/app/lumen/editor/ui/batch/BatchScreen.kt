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

    Column(Modifier.fillMaxSize().background(Color(0xFF121214)).safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text(if (vm.finished) "‹ Xong" else "‹ Quay lại") }
            Text("Sửa hàng loạt", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f))
            AndroidView(factory = { previewView }, modifier = Modifier.size(1.dp))
        }
        Text("$total ảnh", color = Color.White.copy(alpha = 0.6f))

        Text("Công thức", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = vm.useClipboard,
                enabled = EditClipboard.hasContent && !vm.running,
                onClick = vm::chooseClipboard,
                label = { Text("Chỉnh sửa đã sao chép") },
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
        if (!EditClipboard.hasContent && vm.presetList.isEmpty()) {
            Text("Chưa có công thức. Hãy sao chép chỉnh sửa trong trình chỉnh ảnh hoặc lưu một công thức.", color = Color(0xFFFFB74D), style = MaterialTheme.typography.bodySmall)
        }

        val settings = remember { (context.applicationContext as LumenApp).settings.load() }
        Button(
            enabled = vm.canStart,
            onClick = { vm.start(context, previewView, ExportOptions(settings.exportFormat, settings.exportQuality, settings.editorExportSize)) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        ) { Text("Áp dụng và lưu tất cả") }

        if (vm.running || vm.finished) {
            val handled = done + failed
            LinearProgressIndicator(progress = { if (total == 0) 0f else handled.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            Text(
                if (vm.finished) "Đã lưu $done ảnh, lỗi $failed ảnh" else "Đã lưu $done/$total",
                color = Color.White,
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
                Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF26262A))) {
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
