package app.lumen.editor.ui.home

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.data.BatchPlan
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.EditState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Spoken form of a draft's last-edit time for TalkBack.
private val draftTimeFormat = SimpleDateFormat("HH:mm 'ngày' dd/MM/yyyy", Locale.forLanguageTag("vi"))

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    store: DraftStore,
    onOpenEditor: (draftId: String, tool: String?) -> Unit,
    onOpenCollage: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenBatch: (List<String>) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var drafts by remember { mutableStateOf<List<Draft>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingDelete by remember { mutableStateOf<Set<String>?>(null) }
    var storageBytes by remember { mutableStateOf(0L) }
    var damaged by remember { mutableStateOf<List<String>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }
    // Tool chosen from the grid; the picker result opens the editor straight on it.
    var pendingTool by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { store.cleanOrphanSources() }
    LaunchedEffect(refresh) {
        drafts = store.list()
        damaged = store.damaged()
        storageBytes = store.storageBytes()
    }

    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) {
            pendingTool = null
            return@rememberLauncherForActivityResult
        }
        importing = true
        scope.launch {
            try {
                val path = store.importSource(uri)
                val draft = Draft(id = store.newId(), kind = DraftKind.Edit, sources = listOf(path), edit = EditState())
                store.save(draft)
                onOpenEditor(draft.id, pendingTool)
            } catch (e: Exception) {
                Toast.makeText(context, "Không nhập được ảnh: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                importing = false
                pendingTool = null
            }
        }
    }

    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        if (uris.size < 2) {
            if (uris.isNotEmpty()) Toast.makeText(context, "Chọn từ 2 đến 9 ảnh để ghép", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        importing = true
        scope.launch {
            try {
                val paths = uris.take(9).map { store.importSource(it) }
                val template = CollageTemplates.forCount(paths.size).first()
                val collage = CollageState(templateId = template.id, root = template.root, images = paths.map { CellImage(it) })
                val draft = Draft(id = store.newId(), kind = DraftKind.Collage, sources = paths, collage = collage)
                store.save(draft)
                onOpenCollage(draft.id)
            } catch (e: Exception) {
                Toast.makeText(context, "Không nhập được ảnh: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    val pickBatch = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(BatchPlan.MAX_PHOTOS)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            try {
                // A photo that cannot be copied is skipped; the rest still run.
                val paths = uris.take(BatchPlan.MAX_PHOTOS).mapNotNull { runCatching { store.importSource(it) }.getOrNull() }
                if (paths.isEmpty()) {
                    Toast.makeText(context, "Không nhập được ảnh nào", Toast.LENGTH_LONG).show()
                } else {
                    onOpenBatch(paths)
                }
            } finally {
                importing = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF121214)).safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lumen", style = MaterialTheme.typography.headlineMedium, color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text("Cài đặt") }
        }
        Text("Chỉnh và ghép ảnh — hoạt động hoàn toàn offline", color = Color.White.copy(alpha = 0.6f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 16.dp)) {
            Button(enabled = !importing, onClick = { pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Chỉnh ảnh")
            }
            Button(enabled = !importing, onClick = { pickMany.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Ghép ảnh")
            }
        }
        Button(
            enabled = !importing,
            onClick = { pickBatch.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.padding(bottom = 8.dp),
        ) { Text("Sửa hàng loạt") }
        Text("Công cụ", style = MaterialTheme.typography.titleMedium, color = Color.White)
        // Tool ids match the editor's Tool enum names.
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(max = 140.dp).padding(vertical = 8.dp),
        ) {
            items(HOME_TOOLS, key = { it.first }) { (tool, label) ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .background(Color(0xFF26262A))
                        .clickable(enabled = !importing, role = Role.Button, onClickLabel = "Mở công cụ $label") {
                            pendingTool = tool
                            pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium) }
            }
        }
        if (selected.isEmpty()) {
            Text("Bản nháp", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${drafts.size} bản nháp · ${formatMb(storageBytes)}",
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    scope.launch {
                        val freed = store.cleanOrphanSources()
                        Toast.makeText(context, "Đã giải phóng ${formatMb(freed)}", Toast.LENGTH_SHORT).show()
                        refresh++
                    }
                }) { Text("Dọn bộ nhớ") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Đã chọn ${selected.size}", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                if (selected.size == 1) {
                    TextButton(onClick = {
                        val id = selected.first()
                        scope.launch {
                            if (store.duplicate(id) == null) {
                                Toast.makeText(context, "Không nhân bản được bản nháp", Toast.LENGTH_SHORT).show()
                            }
                            selected = emptySet()
                            refresh++
                        }
                    }) { Text("Nhân bản") }
                }
                TextButton(onClick = { pendingDelete = selected }) { Text("Xoá") }
                TextButton(onClick = { selected = emptySet() }) { Text("Huỷ") }
            }
        }
        if (damaged.isNotEmpty()) {
            Text(
                "${damaged.size} bản nháp bị hỏng và đã được giữ lại dưới dạng tệp .bad.",
                color = Color(0xFFFFB74D),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (drafts.isEmpty()) {
            Text("Chưa có bản nháp. Mọi thay đổi được tự lưu.", color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(top = 8.dp))
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            items(drafts, key = { it.id }) { d ->
                val thumb by produceState<ImageBitmap?>(null, d.id, d.updatedAt) {
                    value = withContext(Dispatchers.IO) {
                        store.thumbnailFile(d.id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(Color(0xFF26262A))
                        .semantics {
                            val kindLabel = if (d.kind == DraftKind.Edit) "Nháp chỉnh ảnh" else "Nháp ghép ảnh"
                            contentDescription = "$kindLabel, sửa lúc ${draftTimeFormat.format(Date(d.updatedAt))}"
                            this.selected = d.id in selected
                        }
                        .combinedClickable(
                            onClick = {
                                when {
                                    selected.isNotEmpty() -> selected = if (d.id in selected) selected - d.id else selected + d.id
                                    d.kind == DraftKind.Edit -> onOpenEditor(d.id, null)
                                    else -> onOpenCollage(d.id)
                                }
                            },
                            onLongClick = { selected = selected + d.id },
                        ),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    if (d.id in selected) {
                        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.25f)))
                        Text(
                            "✓",
                            color = Color.White,
                            modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        if (d.kind == DraftKind.Edit) "Chỉnh" else "Ghép",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f)).padding(4.dp),
                    )
                }
            }
        }
    }

    pendingDelete?.let { ids ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Xoá bản nháp?") },
            text = { Text("Xoá ${ids.size} bản nháp? Ảnh gốc trong thư viện và ảnh đã lưu không bị ảnh hưởng.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        store.deleteAll(ids)
                        pendingDelete = null
                        selected = emptySet()
                        refresh++
                    }
                }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Huỷ") } },
        )
    }
}

private fun formatMb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)

private val HOME_TOOLS = listOf(
    "Crop" to "Cắt", "Adjust" to "Chỉnh", "Filter" to "Bộ lọc", "Color" to "Màu",
    "Local" to "Cục bộ", "Layers" to "Chữ & ảnh", "Paint" to "Vẽ", "Curves" to "Đường cong",
)
