package app.lumen.editor.ui.home

import android.graphics.BitmapFactory
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import app.lumen.editor.ui.theme.LumenLogo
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    store: DraftStore,
    onOpenEditor: (draftId: String, tool: String?) -> Unit,
    onOpenCollage: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenBatch: (List<String>) -> Unit = {},
    onOpenIdPhoto: (String) -> Unit = {},
) {
    val context = LocalContext.current
    // Spoken form of a draft's last-edit time for TalkBack, in the chosen language.
    val draftTimeFormat = SimpleDateFormat(stringResource(R.string.home_draft_time_pattern), LocalConfiguration.current.locales[0])
    val editDraftDesc = stringResource(R.string.home_draft_edit_desc)
    val collageDraftDesc = stringResource(R.string.home_draft_collage_desc)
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
                Toast.makeText(context, Strings.t(R.string.home_import_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
                pendingTool = null
            }
        }
    }

    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris ->
        if (uris.size < 2) {
            if (uris.isNotEmpty()) Toast.makeText(context, Strings.t(R.string.home_pick_collage_range), Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, Strings.t(R.string.home_import_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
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
                    Toast.makeText(context, Strings.t(R.string.home_import_none), Toast.LENGTH_LONG).show()
                } else {
                    onOpenBatch(paths)
                }
            } finally {
                importing = false
            }
        }
    }

    // ID photo (13 E5): the photo is copied in like a draft source (Home's orphan clean-up removes it later) and opened in its own screen.
    val pickIdPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            try {
                onOpenIdPhoto(store.importSource(uri))
            } catch (e: Exception) {
                Toast.makeText(context, Strings.t(R.string.home_import_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LumenLogo(40.dp, Modifier.padding(end = 12.dp))
            // Wordmark in the logo's blade gradient.
            Text(
                "Lumen",
                style = MaterialTheme.typography.headlineMedium.copy(brush = app.lumen.editor.ui.theme.Brand.gradient, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            )
            // The wordmark keeps its own width so the gradient spans just the word.
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.home_settings)) }
        }
        Text(stringResource(R.string.home_tagline), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)) {
            Button(enabled = !importing, onClick = { pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text(stringResource(R.string.home_edit_photo))
            }
            // Photo montage: pick the background photo first; the editor then asks for the photo to cut out.
            Button(enabled = !importing, onClick = {
                pendingTool = MONTAGE_TOOL
                pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                Text(stringResource(R.string.mont_home))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState())) {
            OutlinedButton(enabled = !importing, onClick = { pickMany.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text(stringResource(R.string.home_collage))
            }
            OutlinedButton(
                enabled = !importing,
                onClick = { pickBatch.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            ) { Text(stringResource(R.string.home_batch)) }
            OutlinedButton(
                enabled = !importing,
                onClick = { pickIdPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            ) { Text(stringResource(R.string.id_home)) }
        }
        Text(stringResource(R.string.home_tools), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        // Tool ids match the editor's Tool enum names.
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(max = 232.dp).padding(vertical = 8.dp),
        ) {
            items(HOME_TOOLS, key = { it.first }) { (tool, labelRes) ->
                val label = stringResource(labelRes)
                val openLabel = stringResource(R.string.home_open_tool, label)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = !importing, role = Role.Button, onClickLabel = openLabel) {
                            pendingTool = tool
                            pickOne.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(app.lumen.editor.ui.editor.toolIcon(tool), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
        if (selected.isEmpty()) {
            Text(stringResource(R.string.home_drafts_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.home_drafts, drafts.size, drafts.size, formatMb(storageBytes)),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    scope.launch {
                        val freed = store.cleanOrphanSources()
                        Toast.makeText(context, Strings.t(R.string.home_freed, formatMb(freed)), Toast.LENGTH_SHORT).show()
                        refresh++
                    }
                }) { Text(stringResource(R.string.home_clean_storage)) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.home_selected_count, selected.size), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
                if (selected.size == 1) {
                    TextButton(onClick = {
                        val id = selected.first()
                        scope.launch {
                            if (store.duplicate(id) == null) {
                                Toast.makeText(context, Strings.t(R.string.home_duplicate_failed), Toast.LENGTH_SHORT).show()
                            }
                            selected = emptySet()
                            refresh++
                        }
                    }) { Text(stringResource(R.string.home_duplicate)) }
                }
                TextButton(onClick = { pendingDelete = selected }) { Text(stringResource(R.string.home_delete)) }
                TextButton(onClick = { selected = emptySet() }) { Text(stringResource(R.string.home_cancel)) }
            }
        }
        if (damaged.isNotEmpty()) {
            Text(
                stringResource(R.string.home_damaged, damaged.size),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (drafts.isEmpty()) {
            Text(stringResource(R.string.home_no_drafts), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f), modifier = Modifier.padding(top = 8.dp))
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
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .semantics {
                            val kindLabel = if (d.kind == DraftKind.Edit) editDraftDesc else collageDraftDesc
                            contentDescription = Strings.t(R.string.home_draft_desc, kindLabel, draftTimeFormat.format(Date(d.updatedAt)))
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
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        stringResource(if (d.kind == DraftKind.Edit) R.string.home_badge_edit else R.string.home_badge_collage),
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
            title = { Text(stringResource(R.string.home_delete_title)) },
            text = { Text(stringResource(R.string.home_delete_message, ids.size)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        store.deleteAll(ids)
                        pendingDelete = null
                        selected = emptySet()
                        refresh++
                    }
                }) { Text(stringResource(R.string.home_delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.home_cancel)) } },
        )
    }
}

private fun formatMb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)

/** Editor entry for Home "Ghép tách nền": the cutout tool, starting with "Thêm ảnh tách nền". */
const val MONTAGE_TOOL = "Montage"

private val HOME_TOOLS: List<Pair<String, Int>> = listOf(
    // Portrait tools first: face retouch, makeup, hair and body are the main features.
    "Face" to R.string.home_tool_face, "Makeup" to R.string.home_tool_makeup, "Hair" to R.string.home_tool_hair, "Body" to R.string.home_tool_body,
    "Crop" to R.string.home_tool_crop, "Adjust" to R.string.home_tool_adjust, "Filter" to R.string.home_tool_filter, "Color" to R.string.home_tool_color,
    "Local" to R.string.home_tool_local, "Layers" to R.string.home_tool_layers, "Paint" to R.string.home_tool_paint, "Curves" to R.string.home_tool_curves,
)
