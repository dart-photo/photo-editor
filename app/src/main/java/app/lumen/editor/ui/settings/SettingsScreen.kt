package app.lumen.editor.ui.settings

import android.content.Context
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
import androidx.compose.ui.unit.dp
import app.lumen.editor.LumenApp
import app.lumen.editor.data.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val EDITOR_SIZES = listOf("Gốc" to Int.MAX_VALUE, "4096" to 4096, "2048" to 2048, "1080" to 1080)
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

    suspend fun refreshStorage() {
        withContext(Dispatchers.IO) {
            draftBytes = app.drafts.storageBytes()
            lutCount = app.luts.list().size
            presetCount = app.presets.list().size
        }
    }
    LaunchedEffect(Unit) { refreshStorage() }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF121214)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Quay lại") }
            Text("Cài đặt", style = MaterialTheme.typography.titleLarge, color = Color.White)
        }

        Section("Lưu ảnh")
        Label("Định dạng mặc định")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportFormat.entries.forEach { f ->
                FilterChip(selected = f == settings.exportFormat, onClick = { update(settings.copy(exportFormat = f)) }, label = { Text(f.label) })
            }
        }
        if (settings.exportFormat.lossy) {
            Label("Chất lượng ${quality.roundToInt()}")
            Slider(
                value = quality,
                onValueChange = { quality = it },
                onValueChangeFinished = { update(settings.copy(exportQuality = quality.roundToInt())) },
                valueRange = 70f..100f,
            )
        }
        Label("Kích thước ảnh chỉnh (cạnh dài)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EDITOR_SIZES.forEach { (label, side) ->
                FilterChip(selected = side == settings.editorExportSize, onClick = { update(settings.copy(editorExportSize = side)) }, label = { Text(label) })
            }
        }
        Label("Kích thước ảnh ghép (cạnh dài)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            COLLAGE_SIZES.forEach { side ->
                FilterChip(selected = side == settings.collageExportSize, onClick = { update(settings.copy(collageExportSize = side)) }, label = { Text("$side") })
            }
        }

        Section("Bộ nhớ")
        Label("Bản nháp: ${formatMb(draftBytes)}")
        Label("LUT đã nhập: $lutCount · Công thức đã lưu: $presetCount")
        TextButton(onClick = {
            scope.launch {
                val freed = app.drafts.cleanOrphanSources()
                Toast.makeText(context, "Đã giải phóng ${formatMb(freed)}", Toast.LENGTH_SHORT).show()
                refreshStorage()
            }
        }) { Text("Dọn bộ nhớ") }

        Section("Giới thiệu")
        Label("Lumen · phiên bản ${versionName(context)}")
        Label("Hoạt động hoàn toàn offline. Không quảng cáo, không thu thập dữ liệu.")
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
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
