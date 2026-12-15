package app.lumen.editor.ui.home

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lumen.editor.R
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.collage.MemeLayouts
import app.lumen.editor.data.BatchPlan
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageMode
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.collage.CollageViewModel
import app.lumen.editor.ui.common.photoImportError
import app.lumen.editor.ui.common.rememberPhotoPicker
import app.lumen.editor.ui.editor.toolIcon
import app.lumen.editor.ui.i18n.Strings
import app.lumen.editor.ui.slideshow.SlideshowViewModel
import app.lumen.editor.ui.theme.Brand
import app.lumen.editor.ui.theme.LumenLogo
import app.lumen.editor.ui.theme.brandButtonColors
import app.lumen.editor.ui.theme.brandGradient
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.launch

/*
 * Home, "photo first": the person's latest draft is the hero (a print on a lightbox), the other recent drafts sit
 * under it as a contact sheet, tools are text chips grouped by intent, and the one primary action ("Open photo") is
 * docked at the bottom within thumb reach. Deliberately not the big-entry-cards-plus-round-icon-grid home of Meitu and
 * Xingtu.
 */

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

    val openDraft: (Draft) -> Unit = { d -> if (d.kind == DraftKind.Edit) onOpenEditor(d.id, null) else onOpenCollage(d.id) }
    // Long-press menu on a draft (Duplicate / Delete), anchored to the draft it belongs to.
    val draftMenu: @Composable (Draft) -> Unit = { d ->
        DropdownMenu(expanded = menuFor == d.id, onDismissRequest = { menuFor = null }) {
            DropdownMenuItem(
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
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_delete), color = MaterialTheme.colorScheme.error) },
                onClick = { menuFor = null; pendingDelete = d.id },
            )
        }
    }

    val recent = drafts
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                // Room for the docked "Open photo" button, so the last group scrolls clear of it.
                .padding(bottom = OPEN_BAR_CLEARANCE),
        ) {
            TopBar(onOpenSettings)
            // Keeps the bar's height so the layout does not jump while a photo is copied in.
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            val heroModifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp)
            when {
                // Still loading: keep the card's height so the page does not jump.
                recent == null -> Spacer(heroModifier.height(HERO_HEIGHT))
                recent.isEmpty() -> StartCard(enabled = !importing, modifier = heroModifier) { run(HOME_OPEN_PHOTO) }
                else -> Box(heroModifier) {
                    val latest = recent.first()
                    ContinueCard(store, latest, onLongClick = { menuFor = latest.id }) { openDraft(latest) }
                    draftMenu(latest)
                }
            }

            if (!recent.isNullOrEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp)) {
                    SectionTitle(stringResource(R.string.home_recent_title), Modifier.weight(1f))
                    val seeAllDesc = stringResource(R.string.home_see_all_desc)
                    // Always shown: the Drafts screen also holds the storage line and "free up space".
                    TextButton(onClick = onOpenDrafts, modifier = Modifier.semantics { contentDescription = seeAllDesc }) {
                        Text(stringResource(R.string.home_see_all))
                    }
                }
                ContactSheet(recent.drop(1).take(CONTACT_SHEET_SIZE), Modifier.padding(horizontal = 16.dp)) { d ->
                    DraftThumb(store, d, modifier = Modifier.fillMaxWidth().aspectRatio(1f), onLongClick = { menuFor = d.id }) { openDraft(d) }
                    draftMenu(d)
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

            HOME_GROUPS.forEach { group ->
                GroupTitle(stringResource(group.titleRes), Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 2.dp))
                ToolChips(group.entries, enabled = !importing, modifier = Modifier.padding(horizontal = 16.dp)) { run(it.action) }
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
        }
        OpenPhotoBar(enabled = !importing, modifier = Modifier.align(Alignment.BottomCenter)) { run(HOME_OPEN_PHOTO) }
    }
}

@Composable
private fun TopBar(onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
        LumenLogo(36.dp, Modifier.padding(end = 10.dp))
        // Wordmark in the brand gradient; it keeps its own width so the gradient spans just the word.
        Text("Dart PhotoEditor", style = MaterialTheme.typography.headlineSmall.copy(brush = brandGradient(), fontWeight = FontWeight.Bold))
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

/** Small spaced capitals above each tool group, like the labels on a contact sheet. */
@Composable
private fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(LocalConfiguration.current.locales[0]),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * The latest draft as the hero: the same picture blurred and darkened fills the card, the sharp thumbnail sits on it
 * like a print on a lightbox. The thumbnail is 360 px, so it is never stretched across the full width.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueCard(store: DraftStore, draft: Draft, onLongClick: () -> Unit, onClick: () -> Unit) {
    val thumb = rememberDraftThumbnail(store, draft)
    val timeFormat = SimpleDateFormat(stringResource(R.string.home_draft_time_pattern), LocalConfiguration.current.locales[0])
    val time = timeFormat.format(Date(draft.updatedAt))
    val kind = stringResource(if (draft.kind == DraftKind.Edit) R.string.home_draft_edit_desc else R.string.home_draft_collage_desc)
    val description = stringResource(R.string.home_continue_desc, kind, time)
    Box(
        Modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .clip(RoundedCornerShape(28.dp))
            .background(Brand.ForestNight)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(28.dp)) }
        // Darker towards the text so white type stays readable over any picture (at least 0.7 black under the text).
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Black.copy(alpha = 0.72f)))))
        Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.3f))) {
                thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(
                    stringResource(R.string.home_continue).uppercase(LocalConfiguration.current.locales[0]),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
                    color = Color.White.copy(alpha = 0.85f),
                )
                Text(kind, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White, modifier = Modifier.padding(top = 2.dp))
                Text(time, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Brand.Orange)
                        .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    Text(stringResource(R.string.home_continue_action), style = MaterialTheme.typography.labelLarge, color = Brand.Forest)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = Brand.Forest, modifier = Modifier.padding(start = 4.dp).size(18.dp))
                }
            }
        }
    }
}

/** No drafts yet: the hero slot invites the first photo instead. */
@Composable
private fun StartCard(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .clip(RoundedCornerShape(28.dp))
            .background(scheme.surfaceContainerHigh)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(20.dp),
    ) {
        LumenLogo(72.dp)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(stringResource(R.string.home_start_title), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = scheme.onSurface)
            Text(stringResource(R.string.home_tagline), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** The recent drafts after the latest, three to a row, square like frames on a contact sheet. */
@Composable
private fun ContactSheet(drafts: List<Draft>, modifier: Modifier = Modifier, cell: @Composable (Draft) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        drafts.chunked(CONTACT_SHEET_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { d -> Box(Modifier.weight(1f)) { cell(d) } }
                repeat(CONTACT_SHEET_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A group's tools as wrapping text chips (each keeps the 48 dp touch height Material gives chips). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolChips(entries: List<HomeEntry>, enabled: Boolean, modifier: Modifier = Modifier, onClick: (HomeEntry) -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { entry ->
            AssistChip(
                onClick = { onClick(entry) },
                enabled = enabled,
                label = { Text(stringResource(entry.labelRes)) },
                leadingIcon = {
                    Icon(entryIcon(entry.id), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(AssistChipDefaults.IconSize))
                },
                shape = RoundedCornerShape(50),
            )
        }
    }
}

/** The one primary action, docked at the bottom; the page fades out under it instead of being cut off. */
@Composable
private fun OpenPhotoBar(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background.copy(alpha = 0.94f), background)))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp),
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            colors = brandButtonColors(),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.home_open_photo), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}

/** Screen entries get their own icons; editor tools share the editor's tool bar icons. */
private fun entryIcon(id: String): ImageVector = when (id) {
    "beauty" -> Icons.Outlined.AutoAwesome
    "layout" -> Icons.Outlined.AutoAwesomeMosaic
    "camera" -> Icons.Outlined.PhotoCamera
    "montage" -> Icons.Outlined.Wallpaper
    "idphoto" -> Icons.Outlined.Badge
    "batch" -> Icons.Outlined.DynamicFeed
    "meme" -> Icons.Outlined.EmojiEmotions
    "screenshots" -> Icons.Outlined.ViewDay
    "slideshow" -> Icons.Outlined.Slideshow
    else -> toolIcon(id)
}

private val HERO_HEIGHT = 168.dp

/** Docked bar height (56 dp button + 32 dp padding) plus a little air. */
private val OPEN_BAR_CLEARANCE = 104.dp

private const val CONTACT_SHEET_COLUMNS = 3

/** Two rows under the hero; the rest are on the Drafts screen. */
private const val CONTACT_SHEET_SIZE = 6

/** Editor entry for Home "Ghép tách nền": the cutout tool, starting with "Thêm ảnh tách nền". */
const val MONTAGE_TOOL = "Montage"

/** Template a Home meme starts on (top / bottom captions). */
private const val MEME_TEMPLATE = "meme_classic"
