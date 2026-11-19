package app.lumen.editor.ui.editor

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.editor.data.ExportOptions
import app.lumen.editor.data.ImageIO
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.ui.common.ExportDialog
import app.lumen.editor.ui.common.SizeOption
import kotlinx.coroutines.launch

private enum class Tool(val label: String) { Crop("Cắt"), Adjust("Chỉnh"), Curves("Đường cong"), Hsl("Màu"), Filter("Bộ lọc") }

private const val THUMB_SIDE = 360

private val EXPORT_SIZES = listOf(SizeOption("Gốc", Int.MAX_VALUE), SizeOption("4096", 4096), SizeOption("2048", 2048), SizeOption("1080", 1080))

@Composable
fun EditorScreen(vm: EditorViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewView = remember { PreviewView(context) }
    var tool by remember { mutableStateOf(Tool.Adjust) }
    var comparing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var askExport by remember { mutableStateOf(false) }

    val state = vm.state
    val preview = vm.preview

    // GLSurfaceView must follow the host lifecycle.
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
    LaunchedEffect(preview) { preview?.let(previewView::setImage) }

    fun close() {
        if (busy) return
        if (preview == null) { onClose(); return }
        busy = true
        scope.launch {
            runCatching { vm.saveThumbnail(previewView.render(null, THUMB_SIDE)) }
            busy = false
            onClose()
        }
    }

    fun export(options: ExportOptions) {
        if (busy || preview == null) return
        busy = true
        scope.launch {
            try {
                val full = vm.loadFullRes(previewView.renderer.maxTextureSize.coerceAtMost(8192))
                val out = previewView.render(full, options.maxSide)
                ImageIO.saveToGallery(context, out, "lumen_${System.currentTimeMillis()}", options.format, options.quality)
                vm.saveThumbnail(previewView.render(null, THUMB_SIDE))
                Toast.makeText(context, "Đã lưu vào Ảnh › Lumen (${out.width}×${out.height})", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Lưu thất bại: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    BackHandler { close() }

    Column(Modifier.fillMaxSize().background(Color(0xFF121214)).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::close) { Text("‹ Xong") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::undo, enabled = vm.canUndo) { Text("↶", style = MaterialTheme.typography.headlineSmall) }
            TextButton(onClick = vm::redo, enabled = vm.canRedo) { Text("↷", style = MaterialTheme.typography.headlineSmall) }
            TextButton(onClick = { askExport = true }, enabled = !busy && preview != null) { Text("Lưu ảnh") }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { previewView },
                update = { v -> v.setState(if (comparing) state.original() else state, showFullCanvas = tool == Tool.Crop) },
                modifier = Modifier.fillMaxSize(),
            )
            if (tool != Tool.Crop) {
                // Press and hold to compare with the original.
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            comparing = true
                            tryAwaitRelease()
                            comparing = false
                        })
                    },
                )
            }
            if (tool == Tool.Crop && preview != null) {
                CropOverlay(
                    crop = state.crop,
                    canvas = Geometry.canvasSize(preview.width, preview.height, state.crop),
                    onChange = { c -> vm.update { it.copy(crop = c) } },
                    onCommit = vm::commit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (preview == null || busy) CircularProgressIndicator()
            vm.error?.let { Text(it, color = Color.White) }
        }

        when (tool) {
            Tool.Crop -> CropPanel(state, preview?.let { Geometry.canvasSize(it.width, it.height, state.crop) }, vm)
            Tool.Adjust -> AdjustPanel(state, vm)
            Tool.Curves -> CurvesPanel(state, vm)
            Tool.Hsl -> HslPanel(state, vm)
            Tool.Filter -> FilterPanel(state, vm)
        }

        Row(Modifier.fillMaxWidth()) {
            Tool.entries.forEach { t -> ToolTab(t.label, t == tool, Modifier.weight(1f)) { tool = t } }
        }
    }

    if (askExport) {
        ExportDialog(EXPORT_SIZES, defaultSize = 0, onDismiss = { askExport = false }) { options ->
            askExport = false
            export(options)
        }
    }
}
