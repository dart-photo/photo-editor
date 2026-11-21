package app.lumen.editor.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material.icons.outlined.Slideshow
import app.lumen.editor.ui.slideshow.SlideshowViewModel
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.collage.MemeLayouts
import app.lumen.editor.ui.collage.CollageViewModel
import app.lumen.editor.data.BatchPlan
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageMode
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.common.photoImportError
import app.lumen.editor.ui.common.rememberPhotoPicker
import app.lumen.editor.ui.editor.toolIcon
import app.lumen.editor.ui.i18n.Strings
import app.lumen.editor.ui.theme.Brand
import app.lumen.editor.ui.theme.LumenLogo
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    store: DraftStore,
    onOpenEditor: (draftId: String, tool: String?) -> Unit,
    onOpenCollage: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenBatch: (List<String>) -> Unit = {},
    onOpenIdPhoto: (String) -> Unit = {},
    onOpenDrafts: () -> Unit = {},
    onOpenSlideshow: (List<String>) -> Unit = {},
    onOpenCamera: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // null until the first read, so "no drafts yet" never flashes while drafts are still loading.
    var drafts by remember { mutableStateOf<List<Draft>?>(null) }
    var damaged by remember { mutableStateOf<List<String>>(emptyList()) }
    // Long-press menu on a recent draft (Duplicate / Delete), and the draft waiting for the delete confirmation.
    var menuFor by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    // Tool chosen from a card or the tool row; the picker result opens the editor straight on it.
    var pendingTool by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Show drafts first; the orphan clean-up scans every source file and is slow.
        drafts = recentDrafts(store.list())
        damaged = store.damaged()
        store.cleanOrphanSources()
    }

    val pickOne = rememberPhotoPicker(1) { uris ->
        val uri = uris.firstOrNull()
        if (uri == null) {
            pendingTool = null
            return@rememberPhotoPicker
        }
        importing = true
        scope.launch {
            try {
                val path = store.importSource(uri)
                val draft = Draft(id = store.newId(), kind = DraftKind.Edit, sources = listOf(path), edit = EditState())
                store.save(draft)
                onOpenEditor(draft.id, pendingTool)
            } catch (e: Exception) {
                Toast.makeText(context, photoImportError(e), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
                pendingTool = null
            }
        }
    }

    val pickMany = rememberPhotoPicker(9) { uris ->
        if (uris.size < 2) {
            if (uris.isNotEmpty()) Toast.makeText(context, Strings.t(R.string.home_pick_collage_range), Toast.LENGTH_SHORT).show()
            return@rememberPhotoPicker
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
                Toast.makeText(context, photoImportError(e), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    val pickBatch = rememberPhotoPicker(BatchPlan.MAX_PHOTOS) { uris ->
        if (uris.isEmpty()) return@rememberPhotoPicker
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
    val pickIdPhoto = rememberPhotoPicker(1) { uris ->
        val uri = uris.firstOrNull()
        if (uri == null) return@rememberPhotoPicker
        importing = true
        scope.launch {
            try {
                onOpenIdPhoto(store.importSource(uri))
            } catch (e: Exception) {
                Toast.makeText(context, photoImportError(e), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    // Meme: one photo is enough; the collage opens in Meme mode with the classic template's default captions.
    val pickMeme = rememberPhotoPicker(9) { uris ->
        if (uris.isEmpty()) return@rememberPhotoPicker
        importing = true
        scope.launch {
            try {
                val paths = memeSources(uris.take(9).map { store.importSource(it) })
                val template = CollageTemplates.forCount(paths.size).first()
                val captions = MemeLayouts.captionsFor(emptyList(), CollageViewModel.MEME_DEFAULTS.getValue(MEME_TEMPLATE).map { Strings.t(it) })
                val collage = CollageState(
                    templateId = template.id, root = template.root, images = paths.map { CellImage(it) },
                    mode = CollageMode.Meme, memeTemplate = MEME_TEMPLATE, memeCaptions = captions,
                )
                val draft = Draft(id = store.newId(), kind = DraftKind.Collage, sources = paths.distinct(), collage = collage)
                store.save(draft)
                onOpenCollage(draft.id)
            } catch (e: Exception) {
                Toast.makeText(context, photoImportError(e), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    // Screenshot stitch (13 E2): vertical strip, no gaps; the collage measures and trims the shots when it opens.
    val pickShots = rememberPhotoPicker(9) { uris ->
        if (uris.size < 2) {
            if (uris.isNotEmpty()) Toast.makeText(context, Strings.t(R.string.home_pick_collage_range), Toast.LENGTH_SHORT).show()
            return@rememberPhotoPicker
        }
        importing = true
        scope.launch {
            try {
                val paths = uris.take(9).map { store.importSource(it) }
                val template = CollageTemplates.forCount(paths.size).first()
                val collage = CollageState(
                    templateId = template.id, root = template.root, images = paths.map { CellImage(it) },
                    mode = CollageMode.StitchVertical, spacing = 0f, shotTrim = true,
                )
                val draft = Draft(id = store.newId(), kind = DraftKind.Collage, sources = paths, collage = collage)
                store.save(draft)
                onOpenCollage(draft.id)
            } catch (e: Exception) {
                Toast.makeText(context, photoImportError(e), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    // Slideshow (13 E4): photos are copied in like batch sources (the orphan clean-up removes them later).
    val pickSlides = rememberPhotoPicker(SlideshowViewModel.MAX_PHOTOS) { uris ->
        if (uris.size < SlideshowViewModel.MIN_PHOTOS) {
            if (uris.isNotEmpty()) Toast.makeText(context, Strings.t(R.string.slide_pick_range), Toast.LENGTH_SHORT).show()
            return@rememberPhotoPicker
        }
        importing = true
        scope.launch {
            try {
                val paths = uris.take(SlideshowViewModel.MAX_PHOTOS).mapNotNull { runCatching { store.importSource(it) }.getOrNull() }
                if (paths.size < SlideshowViewModel.MIN_PHOTOS) Toast.makeText(context, Strings.t(R.string.home_import_none), Toast.LENGTH_LONG).show()
                else onOpenSlideshow(paths)
            } finally {
                importing = false
            }
        }
    }

    val run: (HomeAction) -> Unit = { action ->
        when (action) {
            is HomeAction.EditorTool -> {
                pendingTool = action.tool
                pickOne.launch()
            }
            HomeAction.Collage -> pickMany.launch()
            HomeAction.Batch -> pickBatch.launch()
            HomeAction.IdPhoto -> pickIdPhoto.launch()
            HomeAction.Meme -> pickMeme.launch()
            HomeAction.Screenshots -> pickShots.launch()
            HomeAction.Slideshow -> pickSlides.launch()
            HomeAction.Camera -> onOpenCamera()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar(onOpenSettings)
        // Keeps the bar's height so the layout does not jump while a photo is copied in.
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        // Equal-weight cards in one row; IntrinsicSize.Min gives them the height of the tallest (wrapped) text.
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).height(IntrinsicSize.Min),
        ) {
            HOME_HEROES.forEachIndexed { i, hero ->
                HeroCard(hero, i, enabled = !importing, modifier = Modifier.weight(1f).fillMaxHeight()) { run(hero.action) }
            }
        }

        SectionTitle(stringResource(R.string.home_tools), Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            items(HOME_TOOL_ROW, key = { it.id }) { entry ->
                ToolButton(entry, enabled = !importing) { run(entry.action) }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 20.dp),
        ) {
            SectionTitle(stringResource(R.string.home_recent_title), Modifier.weight(1f))
            val seeAllDesc = stringResource(R.string.home_see_all_desc)
            // Always shown: the Drafts screen also holds the storage line and "free up space".
            TextButton(onClick = onOpenDrafts, modifier = Modifier.semantics { contentDescription = seeAllDesc }) {
                Text(stringResource(R.string.home_see_all))
            }
        }
        val recent = drafts
        if (recent == null) {
            // Still loading: keep the row's height so the page does not jump.
            Spacer(Modifier.height(104.dp))
        } else if (recent.isEmpty()) {
            Text(
                stringResource(R.string.home_no_recent),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(recent, key = { it.id }) { d ->
                    androidx.compose.foundation.layout.Box {
                        DraftThumb(store, d, modifier = Modifier.size(104.dp), onLongClick = { menuFor = d.id }) {
                            if (d.kind == DraftKind.Edit) onOpenEditor(d.id, null) else onOpenCollage(d.id)
                        }
                        androidx.compose.material3.DropdownMenu(expanded = menuFor == d.id, onDismissRequest = { menuFor = null }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.home_duplicate)) },
                                onClick = {
                                    menuFor = null
                                    scope.launch {
                                        if (store.duplicate(d.id) == null) {
                                            Toast.makeText(context, Strings.t(R.string.home_duplicate_failed), Toast.LENGTH_SHORT).show()
                                        }
                                        drafts = recentDrafts(store.list())
                                    }
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.home_delete), color = MaterialTheme.colorScheme.error) },
                                onClick = { menuFor = null; pendingDelete = d.id },
                            )
                        }
                    }
                }
            }
        }
        if (damaged.isNotEmpty()) {
            DamagedWarning(
                damaged.size,
                onDelete = {
                    scope.launch {
                        store.deleteDamaged()
                        damaged = store.damaged()
                        store.cleanOrphanSources()
                    }
                },
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp),
            )
        }
        pendingDelete?.let { id ->
            DeleteDraftsDialog(
                1,
                onConfirm = {
                    pendingDelete = null
                    scope.launch {
                        store.deleteAll(listOf(id))
                        drafts = recentDrafts(store.list())
                    }
                },
                onDismiss = { pendingDelete = null },
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TopBar(onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
        LumenLogo(36.dp, Modifier.padding(end = 10.dp))
        // Wordmark in the logo's blade gradient; it keeps its own width so the gradient spans just the word.
        Text("Lumen", style = MaterialTheme.typography.headlineSmall.copy(brush = Brand.gradient, fontWeight = FontWeight.Bold))
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.home_settings), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.semantics { heading() },
    )
}

/** Large card: each one takes a different theme tint (primary, secondary, tertiary). */
@Composable
private fun HeroCard(entry: HomeEntry, index: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (container, onContainer, accent) = when (index) {
        0 -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary)
        1 -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, scheme.tertiary)
        else -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.secondary)
    }
    val subtitle = when (entry.id) {
        "edit" -> R.string.home_edit_photo_sub
        "beauty" -> R.string.home_beauty_sub
        else -> R.string.home_collage_sub
    }
    // Subtle diagonal fade from the tint towards the page surface.
    val brush = Brush.linearGradient(listOf(container, lerp(container, scheme.surface, 0.45f)))
    Column(
        modifier
            .heightIn(min = 128.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(brush)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
    ) {
        Box(Modifier.size(40.dp).background(accent.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(heroIcon(entry.id), contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
        Text(stringResource(entry.labelRes), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = onContainer)
        Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall, color = onContainer)
    }
}

/** Round icon with its label underneath; the whole column (≥ 72 × 80 dp) is the touch target. */
@Composable
private fun ToolButton(entry: HomeEntry, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(entry.labelRes)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = stringResource(R.string.home_open_tool, label), onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            Icon(entryIcon(entry.id), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

private fun heroIcon(id: String): ImageVector = when (id) {
    "edit" -> Icons.Outlined.AddPhotoAlternate
    "beauty" -> Icons.Outlined.AutoAwesome
    else -> Icons.Outlined.AutoAwesomeMosaic
}

/** Screen entries get their own icons; editor tools share the editor's tool bar icons. */
private fun entryIcon(id: String): ImageVector = when (id) {
    "camera" -> Icons.Outlined.PhotoCamera
    "montage" -> Icons.Outlined.Wallpaper
    "idphoto" -> Icons.Outlined.Badge
    "batch" -> Icons.Outlined.DynamicFeed
    "meme" -> Icons.Outlined.EmojiEmotions
    "screenshots" -> Icons.Outlined.ViewDay
    "slideshow" -> Icons.Outlined.Slideshow
    else -> toolIcon(id)
}

/** Editor entry for Home "Ghép tách nền": the cutout tool, starting with "Thêm ảnh tách nền". */
const val MONTAGE_TOOL = "Montage"

/** Template a Home meme starts on (top / bottom captions). */
private const val MEME_TEMPLATE = "meme_classic"
