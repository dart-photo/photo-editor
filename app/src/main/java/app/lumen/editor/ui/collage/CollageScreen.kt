package app.lumen.editor.ui.collage

import android.widget.Toast
import androidx.activity.compose.BackHandler
import app.lumen.editor.ui.common.rememberPhotoPicker
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.LumenApp
import app.lumen.editor.collage.CollageBackground
import app.lumen.editor.collage.CollageLayout
import app.lumen.editor.data.CollageTemplate
import app.lumen.editor.data.ExportOptions
import app.lumen.editor.ui.common.ExportDialog
import app.lumen.editor.ui.common.SizeOption
import app.lumen.editor.collage.CollageRenderer
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.collage.Divider
import app.lumen.editor.collage.FreeLayout
import app.lumen.editor.collage.PolyLayouts
import app.lumen.editor.model.PolyLayout
import app.lumen.editor.ui.common.HintBanner
import androidx.compose.ui.graphics.asComposePath
import app.lumen.editor.model.Axis
import app.lumen.editor.model.CollageMode
import app.lumen.editor.model.CollageState
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.MutableState
import app.lumen.editor.ui.editor.LabeledSlider
import app.lumen.editor.collage.MemeAlign
import app.lumen.editor.collage.MemeLayout
import app.lumen.editor.collage.MemeLayouts
import app.lumen.editor.model.MemeCaption
import app.lumen.editor.collage.MemeStyle
import app.lumen.editor.collage.PosterTemplates
import app.lumen.editor.model.PosterShape
import app.lumen.editor.model.PosterTemplate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import kotlin.math.hypot

private enum class CollageTool(val label: Int) { Layout(R.string.collage_tool_layout), Ratio(R.string.collage_tool_ratio), Border(R.string.collage_tool_border), Photo(R.string.collage_tool_photo) }

private val MODES = listOf(CollageMode.Grid to R.string.collage_mode_grid, CollageMode.StitchVertical to R.string.collage_mode_stitch_v, CollageMode.StitchHorizontal to R.string.collage_mode_stitch_h, CollageMode.Free to R.string.collage_mode_free, CollageMode.Meme to R.string.meme_mode, CollageMode.Poster to R.string.poster_mode)
private val RATIOS = listOf(1 to 1, 4 to 5, 3 to 4, 9 to 16, 16 to 9, 3 to 2)
private val EXPORT_SIZES = listOf(SizeOption("2000", 2000), SizeOption("3000", 3000), SizeOption("4000", 4000), SizeOption("6000", 6000))
private val BACKGROUND_KINDS = listOf("color" to R.string.collage_bg_color, "gradient" to R.string.collage_bg_gradient, "blur" to R.string.collage_bg_blur)
private val BACKGROUNDS = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF5EFE6, 0xFF2B2B2B, 0xFFE8D5C4, 0xFFC9D6DF)

@Composable
fun CollageScreen(vm: CollageViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf(CollageTool.Layout) }
    var busy by remember { mutableStateOf(false) }
    var askExport by remember { mutableStateOf(false) }
    var suggested by remember { mutableStateOf(false) }
    var mine by remember { mutableStateOf(false) }
    val dragTarget = remember { mutableStateOf<Int?>(null) }
    val state = vm.state
    val stitch = state != null && (state.mode == CollageMode.StitchVertical || state.mode == CollageMode.StitchHorizontal)
    val free = state != null && state.mode == CollageMode.Free
    val meme = state != null && state.mode == CollageMode.Meme
    val poster = state != null && state.mode == CollageMode.Poster
    var editCaption by remember { mutableStateOf<Int?>(null) }
    // Meme and poster templates set their own gaps and colours (posters their ratio too), so those tabs do not apply.
    val hiddenTools = when { stitch -> setOf(CollageTool.Ratio); meme -> setOf(CollageTool.Border); poster -> setOf(CollageTool.Ratio, CollageTool.Border); else -> emptySet() }
    val activeTool = if (tool in hiddenTools) CollageTool.Layout else tool

    val replacePicker = rememberPhotoPicker { uris ->
        val uri = uris.firstOrNull()
        val slot = vm.selected
        if (uri != null && slot != null) {
            vm.replace(slot, uri) { Toast.makeText(context, Strings.t(R.string.photo_source_unreadable), Toast.LENGTH_LONG).show() }
        }
    }

    fun close() {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { vm.saveThumbnail() }
            busy = false
            onClose()
        }
    }

    fun export(options: ExportOptions) {
        if (busy || state == null) return
        busy = true
        scope.launch {
            try {
                val out = vm.export(context, options)
                Toast.makeText(context, Strings.t(R.string.collage_saved, out.width, out.height), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, Strings.t(R.string.collage_save_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    BackHandler { close() }
    val doneCd = stringResource(R.string.collage_done_cd)
    val undoCd = stringResource(R.string.collage_undo)
    val redoCd = stringResource(R.string.collage_redo)

    if (askExport) {
        val settings = remember { (context.applicationContext as LumenApp).settings.load() }
        ExportDialog(EXPORT_SIZES, ExportOptions(settings.exportFormat, settings.exportQuality, settings.collageExportSize), onDismiss = { askExport = false }) { options ->
            askExport = false
            export(options)
        }
    }

    editCaption?.let { i ->
        if (state != null && meme && i in CollageRenderer.memeLayout(state, state.aspect, 1f).boxes.indices) {
            val style = CollageRenderer.memeLayout(state, state.aspect, 1f).boxes[i].style
            CaptionDialog(stringResource(R.string.meme_edit_title), state.memeCaptions.getOrNull(i) ?: MemeCaption(), style, { f -> vm.updateCaption(i, f) }) { vm.commit(); editCaption = null }
        }
        val p = state?.poster
        if (state != null && poster && p != null && i in p.texts.indices) {
            CaptionDialog(stringResource(R.string.poster_edit_title), state.posterCaptions.getOrNull(i) ?: MemeCaption(p.texts[i].text), PosterTemplates.style(p.texts[i]), { f -> vm.updatePosterCaption(i, f) }) { vm.commit(); editCaption = null }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::close, modifier = Modifier.semantics { contentDescription = doneCd }) { Text(stringResource(R.string.collage_done)) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::undo, enabled = vm.canUndo, modifier = Modifier.semantics { contentDescription = undoCd }) { Text("↶", style = MaterialTheme.typography.headlineSmall) }
            TextButton(onClick = vm::redo, enabled = vm.canRedo, modifier = Modifier.semantics { contentDescription = redoCd }) { Text("↷", style = MaterialTheme.typography.headlineSmall) }
            TextButton(onClick = { askExport = true }, enabled = !busy && state != null) { Text(stringResource(R.string.collage_save)) }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            if (state == null) {
                CircularProgressIndicator()
            } else {
                when (state.mode) {
                    // Two fingers already move and scale photos inside cells, so the frame zooms with its buttons only.
                    CollageMode.Grid, CollageMode.Free, CollageMode.Meme, CollageMode.Poster -> app.lumen.editor.ui.common.ZoomFrame(state.aspect, Modifier.fillMaxSize(), pinch = false) {
                        CollageCanvas(state, vm, dragTarget, Modifier.fillMaxSize()) { box -> vm.selected = null; editCaption = box }
                    }
                    // The strip is as long as it needs to be; the preview scrolls along it.
                    CollageMode.StitchVertical -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        CollageCanvas(state, vm, dragTarget, Modifier.fillMaxWidth().aspectRatio(CollageRenderer.stitchAspect(state, vm.bitmaps)))
                    }
                    CollageMode.StitchHorizontal -> Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                        CollageCanvas(state, vm, dragTarget, Modifier.fillMaxHeight().aspectRatio(CollageRenderer.stitchAspect(state, vm.bitmaps)))
                    }
                }
                if (busy) CircularProgressIndicator()
            }
        }

        if (state != null) {
            if (state.mode == CollageMode.Grid) HintBanner("collage-divider", stringResource(R.string.collage_hint_divider), Modifier.padding(horizontal = 16.dp))
            if (state.mode == CollageMode.Free) vm.selected?.takeIf { it in state.images.indices }?.let { i ->
                app.lumen.editor.ui.common.StackOrderRow(
                    (state.images.size - i) to state.images.size,
                    onRaise = { vm.raiseFree(i) },
                    onLower = { vm.lowerFree(i) },
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                when (activeTool) {
                    CollageTool.Layout -> Column(Modifier.heightIn(max = 270.dp).verticalScroll(rememberScrollState())) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                            items(MODES) { (mode, label) ->
                                FilterChip(selected = state.mode == mode, onClick = { vm.setMode(mode) }, label = { Text(stringResource(label)) })
                            }
                            if (state.mode == CollageMode.Grid) {
                                item { OutlinedButton(onClick = { suggested = !suggested }) { Text(stringResource(if (suggested) R.string.collage_suggest_on else R.string.collage_suggest)) } }
                            }
                            if (free) item { OutlinedButton(onClick = vm::rearrangeFree) { Text(stringResource(R.string.collage_rearrange)) } }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                            item { FilterChip(selected = !mine, onClick = { mine = false }, label = { Text(stringResource(R.string.collage_templates_builtin)) }) }
                            item { FilterChip(selected = mine, onClick = { mine = true }, label = { Text(stringResource(R.string.collage_templates_mine)) }) }
                        }
                        if (state.mode == CollageMode.StitchVertical && !mine) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.shot_trim), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
                                    Text(stringResource(R.string.shot_trim_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                                }
                                if (vm.analysing) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 8.dp), strokeWidth = 2.dp)
                                Switch(checked = state.shotTrim, enabled = !vm.analysing, onCheckedChange = vm::setShotTrim)
                            }
                        }
                        if (poster) {
                            Spacer(Modifier.size(8.dp))
                            PosterPicker(state, vm, mine)
                            Text(
                                stringResource(R.string.poster_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), modifier = Modifier.padding(16.dp, 8.dp),
                            )
                        } else if (mine) {
                            MyTemplates(state, vm)
                        } else if (state.mode == CollageMode.Grid) {
                            Spacer(Modifier.size(8.dp))
                            LayoutPicker(state, vm, suggested)
                        } else if (meme) {
                            Spacer(Modifier.size(8.dp))
                            MemePicker(state, vm)
                            Text(
                                stringResource(R.string.meme_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), modifier = Modifier.padding(16.dp, 8.dp),
                            )
                        }
                    }
                    CollageTool.Ratio -> LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                        items(RATIOS) { (w, h) ->
                            FilterChip(
                                selected = state.aspectW == w && state.aspectH == h,
                                onClick = { vm.applyStep { it.copy(aspectW = w, aspectH = h) } },
                                label = { Text("$w:$h") },
                            )
                        }
                    }
                    CollageTool.Border -> Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        if (free) {
                            LabeledSlider(stringResource(R.string.collage_free_border), state.freeBorder / 0.05f, 0f..1f,
                                onChange = { v -> vm.update { it.copy(freeBorder = v * 0.05f) } }, onCommit = vm::commit)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
                                Text(stringResource(R.string.collage_shadow), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                                Switch(checked = state.freeShadow, onCheckedChange = { on -> vm.applyStep { it.copy(freeShadow = on) } })
                            }
                        } else {
                            LabeledSlider(stringResource(R.string.collage_spacing), state.spacing / 0.05f, 0f..1f,
                                onChange = { v -> vm.update { it.copy(spacing = v * 0.05f) } }, onCommit = vm::commit)
                            LabeledSlider(stringResource(R.string.collage_corner), state.cornerRadius / 0.08f, 0f..1f,
                                onChange = { v -> vm.update { it.copy(cornerRadius = v * 0.08f) } }, onCommit = vm::commit)
                        }
                        if (state.mode == CollageMode.StitchVertical) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
                                Text(stringResource(R.string.collage_subtitle_style), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                                Switch(checked = state.subtitleBand > 0f, onCheckedChange = { on -> vm.applyStep { it.copy(subtitleBand = if (on) 0.2f else 0f) } })
                            }
                            if (state.subtitleBand > 0f) {
                                LabeledSlider(stringResource(R.string.collage_band_height), (state.subtitleBand - 0.08f) / 0.42f, 0f..1f,
                                    onChange = { v -> vm.update { it.copy(subtitleBand = 0.08f + v * 0.42f) } }, onCommit = vm::commit)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
                            items(BACKGROUND_KINDS) { (kind, label) ->
                                FilterChip(
                                    selected = state.backgroundKind == kind,
                                    onClick = { vm.applyStep { it.copy(backgroundKind = kind, blurSlot = if (kind == "blur") (vm.selected ?: 0) else it.blurSlot) } },
                                    label = { Text(stringResource(label)) },
                                )
                            }
                        }
                        when (state.backgroundKind) {
                            "gradient" -> {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp, 8.dp)) {
                                    items(CollageBackground.GRADIENTS.size) { i ->
                                        val (c1, c2) = CollageBackground.GRADIENTS[i]
                                        val on = state.background == c1 && state.background2 == c2
                                        Box(
                                            Modifier.size(28.dp).background(Brush.linearGradient(listOf(Color(c1), Color(c2))), CircleShape)
                                                .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                                .clickable { vm.applyStep { it.copy(background = c1, background2 = c2) } },
                                        )
                                    }
                                }
                                LabeledSlider(stringResource(R.string.collage_angle), (state.gradientAngle.coerceIn(0f, 360f)) / 360f, 0f..1f,
                                    onChange = { v -> vm.update { it.copy(gradientAngle = v * 360f) } }, onCommit = vm::commit)
                            }
                            "blur" -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp, 8.dp)) {
                                Text(stringResource(R.string.collage_use_cell_photo, state.blurSlot + 1), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                                OutlinedButton(
                                    enabled = vm.selected != null && vm.selected != state.blurSlot,
                                    onClick = { vm.selected?.let { slot -> vm.applyStep { it.copy(blurSlot = slot) } } },
                                ) { Text(stringResource(R.string.collage_use_selected)) }
                            }
                            else -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp, 8.dp)) {
                                BACKGROUNDS.forEach { c ->
                                    Box(
                                        Modifier.size(28.dp).background(Color(c), CircleShape)
                                            .border(if (state.background == c) 2.dp else 1.dp, if (state.background == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                            .clickable { vm.applyStep { it.copy(background = c) } },
                                    )
                                }
                            }
                            }
                        }
                    }
                    CollageTool.Photo -> Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(
                            if (vm.selected == null) stringResource(R.string.collage_photo_hint)
                            else stringResource(R.string.collage_cell_selected, vm.selected!! + 1),
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedButton(
                                enabled = vm.selected != null,
                                onClick = { replacePicker.launch() },
                            ) { Text(stringResource(R.string.collage_replace)) }
                            OutlinedButton(enabled = vm.selected != null, onClick = { vm.selected?.let(vm::rotateSlot) }) { Text(stringResource(R.string.collage_rotate)) }
                            OutlinedButton(enabled = vm.selected != null, onClick = { vm.selected?.let(vm::flipSlot) }) { Text(stringResource(R.string.collage_flip)) }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            // The ratio is decided by the photos in stitch modes, so that tab goes away (and borders in meme mode).
            CollageTool.entries.filter { it !in hiddenTools }.forEach { t ->
                Text(
                    stringResource(t.label),
                    color = if (t == activeTool) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { role = Role.Tab; selected = t == activeTool }
                        .clickable { tool = t }
                        .wrapContentHeight(Alignment.CenterVertically)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                )
            }
        }
    }
}

/**
 * Preview + gestures. One gesture handler decides on touch-down: near a divider handle →
 * resize cells; otherwise → select the cell under the finger and pan/zoom its photo.
 */
@Composable
private fun CollageCanvas(state: CollageState, vm: CollageViewModel, dragTarget: MutableState<Int?>, modifier: Modifier, onCaptionTap: (Int) -> Unit = {}) {
    val current by rememberUpdatedState(state)
    val handleRadius = with(LocalDensity.current) { 10.dp.toPx() }
    val hitRadius = with(LocalDensity.current) { 28.dp.toPx() }
    val accent = app.lumen.editor.ui.theme.Brand.Overlay

    Canvas(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val s = current
                val grid = s.mode == CollageMode.Grid
                if (s.mode == CollageMode.Free) {
                    // Tap selects a photo (its stack place stays; "Nổi lên / Chìm xuống" change it); one finger drags it, two fingers scale and turn it.
                    val aspects = s.images.indices.map { CollageRenderer.aspectOf(s, vm.bitmaps, it) }
                    val hit = FreeLayout.hitTest(s.images, aspects, down.position.x / w, down.position.y / h, w / h)
                    if (hit == null) { vm.selected = null; return@awaitEachGesture }
                    val index = hit
                    vm.selected = index
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val turn = event.calculateRotation()
                        if (zoom != 1f || pan != Offset.Zero || turn != 0f) {
                            vm.transformFree(index, pan.x / w, pan.y / h, zoom, turn)
                            moved = true
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    if (moved) vm.commit()
                    return@awaitEachGesture
                }
                if (s.mode == CollageMode.Meme || s.mode == CollageMode.Poster) {
                    val box = if (s.mode == CollageMode.Meme) MemeLayouts.boxAt(CollageRenderer.memeLayout(s, w, h), down.position.x / w, down.position.y / h)
                    else s.poster?.let { PosterTemplates.textAt(it, down.position.x / w, down.position.y / h) }
                    if (box != null) {
                        // Only a tap edits a caption, so a stray drag over the text does nothing.
                        var moved = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                            if (!change.pressed) break
                        }
                        if (!moved) onCaptionTap(box)
                        return@awaitEachGesture
                    }
                }
                val poly = if (grid) s.poly else null
                if (poly != null) {
                    val hi = poly.handles.indices.minByOrNull { polyHandleDistance(poly, it, down.position, w, h) }
                        ?.takeIf { polyHandleDistance(poly, it, down.position, w, h) < hitRadius }
                    if (hi != null) {
                        var moved = false
                        drag(down.id) { change ->
                            val d = change.position - change.previousPosition
                            vm.movePolyHandle(hi, d.x / w, d.y / h)
                            moved = true
                            change.consume()
                        }
                        if (moved) vm.commit()
                        return@awaitEachGesture
                    }
                }
                val layout = CollageLayout.compute(s.root)
                // Polygon layouts keep a placeholder tree, so its dividers must not be grabbed.
                val divider = if (!grid || poly != null) null else layout.dividers.minByOrNull { distanceToHandle(it, down.position, w, h) }
                    ?.takeIf { distanceToHandle(it, down.position, w, h) < hitRadius }

                if (divider != null) {
                    var moved = false
                    drag(down.id) { change ->
                        val d = change.position - change.previousPosition
                        val delta = if (divider.axis == Axis.Row) d.x / w else d.y / h
                        // Re-resolve the divider from the latest tree so repeated moves accumulate.
                        val live = CollageLayout.compute(vm.state?.root ?: return@drag).dividers
                            .firstOrNull { it.path == divider.path && it.index == divider.index } ?: return@drag
                        vm.moveDivider(live, delta)
                        moved = true
                        change.consume()
                    }
                    if (moved) vm.commit()
                    return@awaitEachGesture
                }

                val rects = CollageRenderer.slotRects(s, vm.bitmaps, w, h)
                val slot = CollageRenderer.slotAt(s, vm.bitmaps, w, h, down.position.x, down.position.y)
                vm.selected = slot
                if (slot == null) return@awaitEachGesture
                // Meme cells may repeat a photo, so prefer the cell actually under the finger.
                val rect = rects.lastOrNull { it.first == slot && it.second.contains(down.position.x, down.position.y) }?.second ?: rects.first { it.first == slot }.second

                // Holding a cell for the long-press timeout (~400 ms) turns the gesture into drag-to-swap.
                val held = awaitLongPressOrCancellation(down.id)
                if (held != null) {
                    var target: Int? = null
                    drag(down.id) { change ->
                        target = CollageRenderer.slotAt(s, vm.bitmaps, w, h, change.position.x, change.position.y, exclude = slot)
                        dragTarget.value = target
                        change.consume()
                    }
                    dragTarget.value = null
                    target?.let { vm.swap(slot, it); vm.selected = it }
                    return@awaitEachGesture
                }
                // Stitched cells show the whole photo; leave other drags to the scrolling preview.
                if (!grid && s.mode != CollageMode.Meme && s.mode != CollageMode.Poster) return@awaitEachGesture
                var moved = false
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.none { it.pressed }) break
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (zoom != 1f || pan != Offset.Zero) {
                        vm.transformSlot(slot, pan.x, pan.y, zoom, rect.width(), rect.height())
                        moved = true
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
                if (moved) vm.commit()
            }
        },
    ) {
        drawIntoCanvas { CollageRenderer.draw(it.nativeCanvas, size.width, size.height, state, vm.bitmaps, vm.selected) }
        // Preview-only dashed outline, so people can see where the editable captions are.
        val boxes = when (state.mode) {
            CollageMode.Meme -> CollageRenderer.memeBoxes(state, size.width, size.height)
            CollageMode.Poster -> CollageRenderer.posterBoxes(state, size.width, size.height)
            else -> emptyList()
        }
        boxes.forEach { r ->
            drawRect(
                accent.copy(alpha = 0.7f), Offset(r.left, r.top), androidx.compose.ui.geometry.Size(r.width(), r.height()),
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
            )
        }
        dragTarget.value?.let { t ->
            CollageRenderer.polyCells(state, size.width, size.height)?.firstOrNull { it.first == t }?.second?.let { p ->
                drawPath(CollageRenderer.polyPath(p, 0f).asComposePath(), accent, style = Stroke(4.dp.toPx()))
            } ?: CollageRenderer.slotRects(state, vm.bitmaps, size.width, size.height).firstOrNull { it.first == t }?.second?.let { r ->
                drawRect(accent, Offset(r.left, r.top), androidx.compose.ui.geometry.Size(r.width(), r.height()), style = Stroke(4.dp.toPx()))
            }
        }
        val polyLayout = if (state.mode == CollageMode.Grid) state.poly else null
        if (polyLayout != null) polyLayout.handles.indices.forEach { hi ->
            val pos = PolyLayouts.handlePosition(polyLayout, hi) ?: return@forEach
            val c = Offset(pos[0] * size.width, pos[1] * size.height)
            drawCircle(Color.White, handleRadius, c)
            drawCircle(accent, handleRadius, c, style = Stroke(2.dp.toPx()))
        } else if (state.mode == CollageMode.Grid) CollageLayout.compute(state.root).dividers.forEach { d ->
            val c = Offset((d.x0 + d.x1) / 2f * size.width, (d.y0 + d.y1) / 2f * size.height)
            drawCircle(Color.White, handleRadius, c)
            drawCircle(accent, handleRadius, c, style = Stroke(2.dp.toPx()))
        }
    }
}

private fun polyHandleDistance(poly: PolyLayout, handle: Int, p: Offset, w: Float, h: Float): Float {
    val pos = PolyLayouts.handlePosition(poly, handle) ?: return Float.MAX_VALUE
    return hypot(pos[0] * w - p.x, pos[1] * h - p.y)
}

private fun distanceToHandle(d: Divider, p: Offset, w: Float, h: Float): Float {
    val cx = (d.x0 + d.x1) / 2f * w
    val cy = (d.y0 + d.y1) / 2f * h
    return hypot(cx - p.x, cy - p.y)
}

@Composable
private fun LayoutPicker(state: CollageState, vm: CollageViewModel, suggested: Boolean) {
    val cellFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
    val templates = remember(state.images.size, suggested, vm.bitmaps, state.aspectW, state.aspectH) {
        if (suggested) vm.suggestedTemplates() else CollageTemplates.forCount(state.images.size)
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        items(templates) { t ->
            val selected = t.id == state.templateId
            Canvas(
                Modifier.size(56.dp)
                    .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Gray)
                    .clickable { vm.setTemplate(t) }
                    .padding(4.dp),
            ) {
                val gap = 2.dp.toPx()
                val poly = t.poly
                if (poly != null) {
                    poly.cells.indices.forEach { i ->
                        val p = PolyLayouts.cellPolygon(poly, i, 1f, gap / size.minDimension)
                        if (p.size >= 6) drawPath(CollageRenderer.polyPath(FloatArray(p.size) { k -> p[k] * size.width }, 0f).asComposePath(), cellFill)
                    }
                    return@Canvas
                }
                CollageLayout.compute(t.root).cells.forEach { c ->
                    drawRect(
                        cellFill,
                        topLeft = Offset(c.left * size.width + gap / 2, c.top * size.height + gap / 2),
                        size = androidx.compose.ui.geometry.Size(c.width * size.width - gap, c.height * size.height - gap),
                    )
                }
            }
        }
    }
}

/** "Mẫu của tôi": save the current layout, tap to apply, long-press to delete. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MyTemplates(state: CollageState, vm: CollageViewModel) {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as LumenApp).collageTemplates }
    val count = state.images.size
    var version by remember { mutableStateOf(0) }
    var askName by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<CollageTemplate?>(null) }
    val cellFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
    val templates = remember(count, version) { store.list(count) }

    if (askName) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text(stringResource(R.string.collage_save_layout)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.collage_template_name)) }) },
            confirmButton = {
                TextButton(onClick = {
                    askName = false
                    val saved = runCatching { store.save(name, vm.state ?: state) }.isSuccess
                    if (saved) version++ else Toast.makeText(context, Strings.t(R.string.collage_template_save_failed), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.collage_save_layout_confirm)) }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text(stringResource(R.string.collage_cancel)) } },
        )
    }
    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.collage_delete_template, t.name)) },
            confirmButton = { TextButton(onClick = { store.delete(t.id); toDelete = null; version++ }) { Text(stringResource(R.string.collage_delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.collage_cancel)) } },
        )
    }

    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        // Saved templates only store a split tree, so polygon layouts cannot be kept there yet.
        if (state.poly != null) {
            Text(stringResource(R.string.collage_poly_unsaved), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        } else {
            OutlinedButton(onClick = { askName = true }) { Text(stringResource(R.string.collage_save_layout)) }
        }
        Spacer(Modifier.size(8.dp))
        if (templates.isEmpty()) {
            Text(stringResource(R.string.collage_no_templates, count), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(templates, key = { it.id }) { t ->
                    Column(
                        Modifier.combinedClickable(
                            onClick = { vm.applyStep { cur -> store.apply(t, cur) }; vm.ensureShotCrops() },
                            onLongClick = { toDelete = t },
                        ).width(72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.size(56.dp).border(1.dp, Color.Gray).padding(4.dp)) {
                            val gap = 2.dp.toPx()
                            CollageLayout.compute(t.style.root).cells.forEach { c ->
                                drawRect(
                                    cellFill,
                                    topLeft = Offset(c.left * size.width + gap / 2, c.top * size.height + gap / 2),
                                    size = androidx.compose.ui.geometry.Size(c.width * size.width - gap, c.height * size.height - gap),
                                )
                            }
                        }
                        Text(t.name, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), maxLines = 1, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private val MEME_LABELS = mapOf(
    "meme_classic" to R.string.meme_tpl_classic, "meme_caption" to R.string.meme_tpl_caption, "meme_poster" to R.string.meme_tpl_poster,
    "meme_choice" to R.string.meme_tpl_choice, "meme_compare" to R.string.meme_tpl_compare, "meme_four" to R.string.meme_tpl_four,
    "meme_buttons" to R.string.meme_tpl_buttons, "meme_levels" to R.string.meme_tpl_levels, "meme_labels" to R.string.meme_tpl_labels,
    "meme_post" to R.string.meme_tpl_post, "meme_vs" to R.string.meme_tpl_vs, "meme_strip" to R.string.meme_tpl_strip,
    "meme_nobody" to R.string.meme_tpl_nobody, "meme_chart" to R.string.meme_tpl_chart,
)

/** Caption colours offered besides the template's own ("Mặc định"). */
private val MEME_COLORS = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFFEB3B, 0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFF80AB)
private const val MEME_MAX_TEXT = 200

@Composable
private fun MemePicker(state: CollageState, vm: CollageViewModel) {
    val photoFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    // Thumbnails follow the canvas ratio, because some templates (compare) change with it.
    val thumbW = if (state.aspect >= 1f) 48f else 48f * state.aspect
    val thumbH = if (state.aspect >= 1f) 48f / state.aspect else 48f
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        items(MemeLayouts.IDS, key = { it }) { id ->
            val on = id == state.memeTemplate
            val layout = remember(id, state.aspectW, state.aspectH) { MemeLayouts.compute(id, state.aspect) }
            Column(
                Modifier.width(80.dp).semantics { role = Role.Button; selected = on }.clickable { vm.setMemeTemplate(id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(56.dp).border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.size(thumbW.dp, thumbH.dp)) { drawMemeThumb(layout, photoFill) }
                }
                Text(
                    stringResource(MEME_LABELS.getValue(id)), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                )
            }
        }
    }
}

/** Template sketch: real background and shapes, grey photo cells, a bar in each caption's colour. */
private fun DrawScope.drawMemeThumb(layout: MemeLayout, photoFill: Color) {
    val w = size.width
    val h = size.height
    val side = size.minDimension
    drawRect(Color(layout.background))
    fun shape(shape: app.lumen.editor.collage.MemeShape) {
        val tl = Offset(shape.rect.left * w, shape.rect.top * h)
        val sz = androidx.compose.ui.geometry.Size(shape.rect.width * w, shape.rect.height * h)
        val corner = CornerRadius(shape.corner * side)
        if (shape.fill != 0L) drawRoundRect(Color(shape.fill), tl, sz, corner)
        if (shape.stroke != 0L) drawRoundRect(Color(shape.stroke), tl, sz, corner, style = Stroke(maxOf(1f, shape.strokeWidth * side)))
    }
    layout.shapes.filterNot { it.onTop }.forEach(::shape)
    layout.photos.forEach { r -> drawRect(photoFill, Offset(r.left * w, r.top * h), androidx.compose.ui.geometry.Size(r.width * w, r.height * h)) }
    layout.shapes.filter { it.onTop }.forEach(::shape)
    layout.boxes.forEach { box ->
        val r = box.rect
        val barH = minOf(r.height * h * 0.45f, side * 0.09f)
        val top = r.top * h + (r.height * h - barH) * box.style.vAlign
        val barW = r.width * w * 0.8f
        val left = if (box.style.align == MemeAlign.Center) r.centerX * w - barW / 2f else r.left * w
        if (box.style.outline) drawRect(Color.Black, Offset(left - 1f, top - 1f), androidx.compose.ui.geometry.Size(barW + 2f, barH + 2f))
        drawRect(Color(box.style.color), Offset(left, top), androidx.compose.ui.geometry.Size(barW, barH))
    }
}

/** Edits one caption live on the preview; [onDone] commits the whole edit as one undo step. */
@Composable
private fun CaptionDialog(title: String, caption: MemeCaption, style: MemeStyle, onUpdate: ((MemeCaption) -> MemeCaption) -> Unit, onDone: () -> Unit) {
    val look = MemeLayouts.resolve(caption, style)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = caption.text,
                    onValueChange = { v -> onUpdate { it.copy(text = v.take(MEME_MAX_TEXT)) } },
                    label = { Text(stringResource(R.string.meme_text)) },
                    minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                LabeledSlider(stringResource(R.string.meme_size), caption.scale, 0.4f..1.6f,
                    onChange = { v -> onUpdate { it.copy(scale = v) } }, onCommit = {}, reset = 1f)
                Text(stringResource(R.string.meme_color), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.padding(top = 8.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(selected = caption.color == null, onClick = { onUpdate { it.copy(color = null) } }, label = { Text(stringResource(R.string.meme_color_default)) })
                    MEME_COLORS.forEachIndexed { i, c ->
                        val on = caption.color == c
                        val cd = stringResource(R.string.meme_color_cd, i + 1)
                        Box(
                            Modifier.size(28.dp).background(Color(c), CircleShape)
                                .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                .semantics { contentDescription = cd; role = Role.RadioButton; selected = on }
                                .clickable { onUpdate { it.copy(color = c) } },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.meme_outline), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                    Switch(checked = look.outline, onCheckedChange = { on -> onUpdate { it.copy(outline = on) } })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.meme_done)) } },
    )
}

/** Poster templates: built-in designs, or "Mẫu của tôi" with a save button; long-press a saved one to delete it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterPicker(state: CollageState, vm: CollageViewModel, mine: Boolean) {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as LumenApp).posterTemplates }
    var version by remember { mutableIntStateOf(0) }
    var askName by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<PosterTemplate?>(null) }
    val saved = remember(version) { store.list() }
    val photoFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)

    if (askName) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = false },
            title = { Text(stringResource(R.string.poster_save_mine)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.collage_template_name)) }) },
            confirmButton = {
                TextButton(onClick = {
                    askName = false
                    val ok = runCatching { store.save(name, vm.state ?: state) }.getOrNull() != null
                    if (ok) version++ else Toast.makeText(context, Strings.t(R.string.collage_template_save_failed), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.collage_save_layout_confirm)) }
            },
            dismissButton = { TextButton(onClick = { askName = false }) { Text(stringResource(R.string.collage_cancel)) } },
        )
    }
    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.collage_delete_template, t.name)) },
            confirmButton = { TextButton(onClick = { store.delete(t.id); toDelete = null; version++ }) { Text(stringResource(R.string.collage_delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.collage_cancel)) } },
        )
    }

    if (mine) {
        OutlinedButton(onClick = { askName = true }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.poster_save_mine)) }
        if (saved.isEmpty()) {
            Text(stringResource(R.string.poster_no_mine), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f), modifier = Modifier.padding(16.dp, 8.dp))
            return
        }
    }
    val list = if (mine) saved else PosterTemplates.BUILT_IN
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        items(list, key = { it.id }) { t ->
            val on = t.id == state.poster?.id
            val label = if (mine) t.name.ifBlank { "—" } else stringResource(POSTER_LABELS.getValue(t.id))
            Column(
                Modifier.width(80.dp).semantics { role = Role.Button; selected = on }
                    .combinedClickable(onClick = { vm.setPosterTemplate(t) }, onLongClick = { if (mine) toDelete = t }),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(56.dp).border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray),
                    contentAlignment = Alignment.Center,
                ) {
                    val a = t.aspectW.toFloat() / t.aspectH
                    Canvas(Modifier.size((if (a >= 1f) 48f else 48f * a).dp, (if (a >= 1f) 48f / a else 48f).dp)) { drawPosterThumb(t, photoFill) }
                }
                Text(
                    label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                )
            }
        }
    }
}

private val POSTER_LABELS = mapOf(
    "poster_travel" to R.string.poster_tpl_poster_travel, "poster_birthday" to R.string.poster_tpl_poster_birthday,
    "poster_sale" to R.string.poster_tpl_poster_sale, "poster_quote" to R.string.poster_tpl_poster_quote,
    "poster_wedding" to R.string.poster_tpl_poster_wedding, "poster_story" to R.string.poster_tpl_poster_story,
    "poster_event" to R.string.poster_tpl_poster_event, "poster_minimal" to R.string.poster_tpl_poster_minimal,
    "poster_menu" to R.string.poster_tpl_poster_menu, "poster_magazine" to R.string.poster_tpl_poster_magazine,
)

/** Poster sketch: real background and shapes, grey photo cells, a bar in each text's colour. */
private fun DrawScope.drawPosterThumb(t: PosterTemplate, photoFill: Color) {
    val w = size.width
    val h = size.height
    val side = size.minDimension
    if (t.background2 != 0L) drawRect(Brush.verticalGradient(listOf(Color(t.background), Color(t.background2)))) else drawRect(Color(t.background))
    fun shape(s: PosterShape) {
        val tl = Offset(s.rect.l * w, s.rect.t * h)
        val sz = androidx.compose.ui.geometry.Size((s.rect.r - s.rect.l) * w, (s.rect.b - s.rect.t) * h)
        when (s.kind) {
            "ellipse" -> {
                if (s.fill != 0L) drawOval(Color(s.fill), tl, sz)
                if (s.stroke != 0L) drawOval(Color(s.stroke), tl, sz, style = Stroke(maxOf(1f, s.strokeWidth * side)))
            }
            "line" -> drawLine(Color(s.stroke), tl, Offset(s.rect.r * w, s.rect.b * h), maxOf(1f, s.strokeWidth * side))
            else -> {
                if (s.fill != 0L) drawRoundRect(Color(s.fill), tl, sz, CornerRadius(s.corner * side))
                if (s.stroke != 0L) drawRoundRect(Color(s.stroke), tl, sz, CornerRadius(s.corner * side), style = Stroke(maxOf(1f, s.strokeWidth * side)))
            }
        }
    }
    t.shapes.forEach(::shape)
    t.cells.forEach { c ->
        val tl = Offset(c.rect.l * w, c.rect.t * h)
        val sz = androidx.compose.ui.geometry.Size((c.rect.r - c.rect.l) * w, (c.rect.b - c.rect.t) * h)
        if (c.mask == "ellipse") drawOval(photoFill, tl, sz) else drawRoundRect(photoFill, tl, sz, CornerRadius(if (c.mask == "rect") 0f else c.corner * side + if (c.mask == "arch") sz.width / 2f else 0f))
    }
    t.overShapes.forEach(::shape)
    t.texts.forEach { x ->
        val rh = (x.rect.b - x.rect.t) * h
        val barH = minOf(rh * 0.45f, x.size * side * 0.8f).coerceAtLeast(1f)
        val top = x.rect.t * h + (rh - barH) * x.vAlign
        val barW = (x.rect.r - x.rect.l) * w * 0.7f
        val left = if (x.align == "left") x.rect.l * w else (x.rect.l + x.rect.r) / 2f * w - barW / 2f
        drawRect(Color(x.color), Offset(left, top), androidx.compose.ui.geometry.Size(barW, barH))
    }
}
