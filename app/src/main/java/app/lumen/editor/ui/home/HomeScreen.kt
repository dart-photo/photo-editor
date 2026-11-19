package app.lumen.editor.ui.home

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.unit.dp
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.EditState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(store: DraftStore, onOpenEditor: (String) -> Unit, onOpenCollage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var drafts by remember { mutableStateOf<List<Draft>>(emptyList()) }
    var toDelete by remember { mutableStateOf<Draft?>(null) }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) { drafts = store.list() }

    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            try {
                val path = store.importSource(uri)
                val draft = Draft(id = store.newId(), kind = DraftKind.Edit, sources = listOf(path), edit = EditState())
                store.save(draft)
                onOpenEditor(draft.id)
            } catch (e: Exception) {
                Toast.makeText(context, "Không nhập được ảnh: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                importing = false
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

    Column(Modifier.fillMaxSize().background(Color(0xFF121214)).safeDrawingPadding().padding(16.dp)) {
        Text("Lumen", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Text("Chỉnh và ghép ảnh — hoạt động hoàn toàn offline", color = Color.White.copy(alpha = 0.6f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 16.dp)) {
            Button(enabled = !importing, onClick = { pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Chỉnh ảnh")
            }
            Button(enabled = !importing, onClick = { pickMany.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Ghép ảnh")
            }
        }
        Text("Bản nháp", style = MaterialTheme.typography.titleMedium, color = Color.White)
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
                        .combinedClickable(
                            onClick = { if (d.kind == DraftKind.Edit) onOpenEditor(d.id) else onOpenCollage(d.id) },
                            onLongClick = { toDelete = d },
                        ),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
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

    toDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Xoá bản nháp?") },
            text = { Text("Bản nháp và bản sao ảnh trong app sẽ bị xoá. Ảnh gốc trong thư viện và ảnh đã lưu không bị ảnh hưởng.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        store.delete(d)
                        toDelete = null
                        refresh++
                    }
                }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Huỷ") } },
        )
    }
}
