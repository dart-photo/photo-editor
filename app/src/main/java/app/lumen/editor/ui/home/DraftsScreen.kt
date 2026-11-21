package app.lumen.editor.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.launch

/** All drafts in a grid: long-press to multi-select, then duplicate (one) or delete; storage line and clean-up. */
@Composable
fun DraftsScreen(
    store: DraftStore,
    onOpenEditor: (draftId: String, tool: String?) -> Unit,
    onOpenCollage: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var drafts by remember { mutableStateOf<List<Draft>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingDelete by remember { mutableStateOf<Set<String>?>(null) }
    var storageBytes by remember { mutableLongStateOf(0L) }
    var damaged by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(refresh) {
        drafts = store.list()
        damaged = store.damaged()
        storageBytes = store.storageBytes()
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(horizontal = 16.dp)) {
        if (selected.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.home_drafts_back))
                }
                Text(
                    stringResource(R.string.home_drafts_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.home_drafts, drafts.size, drafts.size, formatMb(storageBytes)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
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
            // Selection mode replaces the title bar, as before on Home.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    stringResource(R.string.home_selected_count, selected.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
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
        if (damaged.isNotEmpty()) DamagedWarning(damaged.size, onDelete = { scope.launch { store.deleteDamaged(); refresh++ } })
        if (drafts.isEmpty()) {
            Text(stringResource(R.string.home_no_drafts), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(110.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            items(drafts, key = { it.id }) { d ->
                DraftThumb(
                    store = store,
                    draft = d,
                    selected = d.id in selected,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    onLongClick = { selected = selected + d.id },
                    onClick = {
                        when {
                            selected.isNotEmpty() -> selected = if (d.id in selected) selected - d.id else selected + d.id
                            d.kind == DraftKind.Edit -> onOpenEditor(d.id, null)
                            else -> onOpenCollage(d.id)
                        }
                    },
                )
            }
        }
    }

    pendingDelete?.let { ids ->
        DeleteDraftsDialog(
            ids.size,
            onConfirm = {
                scope.launch {
                    store.deleteAll(ids)
                    pendingDelete = null
                    selected = emptySet()
                    refresh++
                }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/** Broken drafts (.json.bad) are kept, not shown; this says how many and offers to delete them (after a confirmation). */
@Composable
internal fun DamagedWarning(count: Int, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    var confirm by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Text(
            stringResource(R.string.home_damaged, count),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.home_delete), color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.home_damaged_delete_title)) },
            text = { Text(stringResource(R.string.home_damaged_delete_message, count)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; onDelete() }) {
                    Text(stringResource(R.string.home_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.home_cancel)) } },
        )
    }
}

/** Confirmation before deleting [count] drafts; shared by Home's long-press menu and the Drafts screen. */
@Composable
internal fun DeleteDraftsDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_delete_title)) },
        text = { Text(stringResource(R.string.home_delete_message, count)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.home_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_cancel)) } },
    )
}

internal fun formatMb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576.0)
