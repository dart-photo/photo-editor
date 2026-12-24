package app.lumen.editor.ui.editor.tools

import android.widget.Toast
import app.lumen.editor.ui.common.photoImportError
import app.lumen.editor.ui.common.rememberPhotoPicker
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import android.net.Uri
import app.lumen.editor.data.StickerLibrary
import app.lumen.editor.data.WatermarkStore
import app.lumen.editor.model.Watermark
import app.lumen.editor.engine.LayerMask
import app.lumen.editor.engine.LayerMath
import app.lumen.editor.engine.MagnifierMath
import app.lumen.editor.engine.ShapeMath
import app.lumen.editor.engine.StickerPack
import app.lumen.editor.engine.TextStyles
import app.lumen.editor.model.EditState
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.ShapeLayer
import app.lumen.editor.model.Layer
import app.lumen.editor.model.MagnifierLayer
import app.lumen.editor.model.TextLayer
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

private val SHAPE_NAMES = listOf(
    "rect" to R.string.tb_rect, "ellipse" to R.string.tb_ellipse, "star" to R.string.tb_star, "heart" to R.string.tb_heart, "arrow" to R.string.tb_arrow, "line" to R.string.tb_line,
)

private val BLEND_NAMES = listOf(
    "normal" to R.string.tb_blend_normal, "multiply" to R.string.tb_blend_multiply, "screen" to R.string.tb_blend_screen, "overlay" to R.string.tb_blend_overlay,
    "softlight" to R.string.tb_blend_softlight, "darken" to R.string.tb_blend_darken, "lighten" to R.string.tb_blend_lighten,
)

private val MASK_NAMES = listOf(
    "none" to R.string.tb_none, "circle" to R.string.tb_circle, "rect" to R.string.tb_rect, "heart" to R.string.tb_heart, "star" to R.string.tb_star,
)

private val BUBBLE_NAMES = listOf(
    "none" to R.string.tb_none, "round" to R.string.tb_bubble_round, "oval" to R.string.tb_bubble_oval, "rect" to R.string.tb_bubble_rect,
    "cloud" to R.string.tb_bubble_cloud, "shout" to R.string.tb_bubble_shout, "thought" to R.string.tb_bubble_thought, "callout" to R.string.tb_bubble_callout,
)

private val TEXT_BG_STYLES = listOf(
    "rounded" to R.string.tb_text_bg_rounded,
    "pill" to R.string.tb_text_bg_pill,
    "rect" to R.string.tb_text_bg_rect,
    "outline" to R.string.tb_text_bg_outline,
    "strip" to R.string.tb_text_bg_strip,
)

private val TEXT_COLORS =listOf(
    0xFFFFFFFFL, 0xFF000000L, 0xFFE53935L, 0xFFFB8C00L, 0xFFFDD835L, 0xFF43A047L, 0xFF1E88E5L, 0xFFD81B60L,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LayersPanel(state: EditState, vm: EditorViewModel, selected: String?, onSelect: (String?) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = rememberPhotoPicker { uris ->
        val uri = uris.firstOrNull()
        // Copied into the draft right away: the URI is a temporary grant.
        if (uri != null) scope.launch {
            try {
                onSelect(vm.addImageLayer(uri))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, photoImportError(e), Toast.LENGTH_LONG).show()
            }
        }
    }
    val layer = state.layers.firstOrNull { it.id == selected }
    val defaultText = stringResource(R.string.tb_layers_default_text)
    var shapeRow by remember { mutableStateOf(false) }
    var typoRow by remember { mutableStateOf(false) }
    var stickerRow by remember { mutableStateOf(false) }
    val library = remember { StickerLibrary(File(context.filesDir, CutoutActions.STICKER_DIR)) }
    var mine by remember { mutableStateOf<List<File>>(emptyList()) }
    var toDelete by remember { mutableStateOf<File?>(null) }
    // Read on open (and after a delete), off the main thread: the folder can hold many PNGs.
    LaunchedEffect(Unit) { mine = withContext(Dispatchers.IO) { library.list() } }
    // "Watermark của tôi" (13 D5): saved watermarks, inserted with one tap.
    val wmStore = remember { WatermarkStore(File(context.filesDir, WatermarkStore.DIR)) }
    var marks by remember { mutableStateOf<List<Watermark>>(emptyList()) }
    var wmRow by remember { mutableStateOf(false) }
    var wmDialog by remember { mutableStateOf(false) }
    var wmDelete by remember { mutableStateOf<Watermark?>(null) }
    var qrDialog by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { marks = withContext(Dispatchers.IO) { wmStore.list() } }
    fun insertMark(w: Watermark) = scope.launch {
        val logo = withContext(Dispatchers.IO) { wmStore.logoFile(w) }
        vm.insertWatermark(w, logo)
        onSelect(null)
    }

    fun edit(l: Layer) = vm.update { s -> s.copy(layers = LayerMath.replace(s.layers, LayerMath.clamp(l))) }
    fun step(l: Layer) = vm.applyStep { s -> s.copy(layers = LayerMath.replace(s.layers, LayerMath.clamp(l))) }

    toDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.tb_layers_delete_sticker)) },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        withContext(Dispatchers.IO) { library.delete(f) }
                        mine = withContext(Dispatchers.IO) { library.list() }
                    }
                }) { Text(stringResource(R.string.tb_delete)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.tb_cancel)) } },
        )
    }

    if (wmDialog) {
        WatermarkDialog(wmStore, onDismiss = { wmDialog = false }) { w ->
            wmDialog = false
            scope.launch { marks = withContext(Dispatchers.IO) { wmStore.list() } }
            insertMark(w)
        }
    }
    if (qrDialog) {
        QrDialog(onDismiss = { qrDialog = false }) { bmp ->
            qrDialog = false
            scope.launch {
                // Through a temporary PNG so the code is copied into the draft like any picked image.
                val tmp = withContext(Dispatchers.IO) {
                    File(context.cacheDir, "qr-${UUID.randomUUID()}.png").also { f -> f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
                }
                onSelect(vm.addImageLayer(Uri.fromFile(tmp)))
                withContext(Dispatchers.IO) { tmp.delete() }
            }
        }
    }
    wmDelete?.let { w ->
        AlertDialog(
            onDismissRequest = { wmDelete = null },
            title = { Text(stringResource(R.string.tb_wm_delete)) },
            confirmButton = {
                TextButton(onClick = {
                    wmDelete = null
                    scope.launch {
                        withContext(Dispatchers.IO) { wmStore.delete(w.id) }
                        marks = withContext(Dispatchers.IO) { wmStore.list() }
                    }
                }) { Text(stringResource(R.string.tb_delete)) }
            },
            dismissButton = { TextButton(onClick = { wmDelete = null }) { Text(stringResource(R.string.tb_cancel)) } },
        )
    }

    // Capped and scrollable so the controls never squeeze the preview down to a thumbnail.
    Column(
        Modifier.fillMaxWidth().heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Scrolls sideways: four add buttons do not fit a phone width, and a squeezed button wraps letter by letter.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val t = TextLayer(id = UUID.randomUUID().toString(), text = defaultText)
                vm.applyStep { it.copy(layers = it.layers + t) }
                onSelect(t.id)
            }) { Text(stringResource(R.string.tb_layers_add_text)) }
            OutlinedButton(onClick = {
                picker.launch()
            }) { Text(stringResource(R.string.tb_layers_add_image)) }
            OutlinedButton(onClick = { typoRow = !typoRow }) { Text(stringResource(R.string.typo_title)) }
            OutlinedButton(onClick = { shapeRow = !shapeRow }) { Text(stringResource(R.string.tb_layers_add_shape)) }
            OutlinedButton(onClick = { stickerRow = !stickerRow }) { Text(stringResource(R.string.tb_layers_sticker)) }
            OutlinedButton(onClick = {
                val m = MagnifierMath.create(UUID.randomUUID().toString(), 0.35f, 0.6f)
                vm.applyStep { it.copy(layers = it.layers + m) }
                onSelect(m.id)
            }) { Text(stringResource(R.string.tb_layers_magnifier)) }
            OutlinedButton(onClick = { wmRow = !wmRow }) { Text(stringResource(R.string.tb_wm_title)) }
            OutlinedButton(onClick = { qrDialog = true }) { Text(stringResource(R.string.tb_qr)) }
        }
        if (wmRow) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { wmDialog = true }) { Text(stringResource(R.string.tb_wm_add)) }
                marks.forEach { w ->
                    Box(
                        Modifier.heightIn(min = 40.dp).border(1.dp, Color.Gray, MaterialTheme.shapes.small)
                            .combinedClickable(onClick = { insertMark(w) }, onLongClick = { wmDelete = w })
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(w.text.ifBlank { stringResource(R.string.tb_wm_logo) }, maxLines = 1)
                    }
                }
            }
            if (marks.isEmpty()) Text(stringResource(R.string.tb_wm_empty), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (stickerRow) {
            // Scrolling chip row stands in for a grid so the capped panel height holds.
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StickerPack.all.forEach { st ->
                    FilterChip(selected = false, onClick = {
                        val sh = ShapeLayer(id = UUID.randomUUID().toString(), shape = "sticker:${st.id}", fill = 0xFFFFD54F, strokeColor = 0xFF000000, strokeWidth = 0.004f)
                        vm.applyStep { it.copy(layers = it.layers + sh) }
                        onSelect(sh.id)
                        stickerRow = false
                    }, label = { Text(st.name) }) // i18n: core Names
                }
            }
        }
        if (typoRow) {
            // Typography layouts: several designed text layers in one step; each name is set in the layout's own font.
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                app.lumen.editor.engine.TypographyLayouts.ALL.forEach { l ->
                    val family = remember(l.id) { androidx.compose.ui.text.font.FontFamily(app.lumen.editor.engine.FontTypefaces.get(l.sampleFont)) }
                    OutlinedButton(onClick = {
                        val added = l.build(l.texts.map { app.lumen.editor.ui.i18n.Strings.t(it) }) { UUID.randomUUID().toString() }
                        vm.applyStep { it.copy(layers = it.layers + added) }
                        onSelect(added.first().id)
                        typoRow = false
                    }) { Text(stringResource(l.nameRes), fontFamily = family) }
                }
            }
        }
        if (shapeRow) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SHAPE_NAMES.forEach { (id, name) ->
                    FilterChip(selected = false, onClick = {
                        val sh = ShapeLayer(id = UUID.randomUUID().toString(), shape = id, aspect = if (id == "line") 5f else 1f)
                        vm.applyStep { it.copy(layers = it.layers + sh) }
                        onSelect(sh.id)
                        shapeRow = false
                    }, label = { Text(stringResource(name)) })
                }
            }
        }

        if (mine.isNotEmpty()) {
            Text(stringResource(R.string.tb_layers_my_stickers), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                mine.forEach { file ->
                    val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file.path) {
                        value = withContext(Dispatchers.IO) { decodeThumb(file) }
                    }
                    Box(
                        Modifier.size(56.dp).border(1.dp, Color.Gray, MaterialTheme.shapes.small)
                            .combinedClickable(
                                onClick = { scope.launch { onSelect(vm.addImageLayer(Uri.fromFile(file))) } },
                                onLongClick = { toDelete = file },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        thumb?.let { Image(it, contentDescription = stringResource(R.string.tb_layers_my_stickers), contentScale = ContentScale.Fit, modifier = Modifier.size(52.dp)) }
                    }
                }
            }
        }

        // Stack order first, so it is visible without scrolling past the layer's own controls.
        if (layer != null) LayerMath.stackPosition(state.layers, layer.id)?.let { pos ->
            app.lumen.editor.ui.common.StackOrderRow(
                pos,
                onRaise = { vm.applyStep { s -> s.copy(layers = LayerMath.raise(s.layers, layer.id)) } },
                onLower = { vm.applyStep { s -> s.copy(layers = LayerMath.lower(s.layers, layer.id)) } },
            )
        }
        when (layer) {
            null -> Text(
                if (state.layers.isEmpty()) stringResource(R.string.tb_layers_empty) else stringResource(R.string.tb_layers_tap_to_edit),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            is TextLayer -> TextControls(layer, ::edit, ::step, vm)
            is ImageLayer -> {
                LabeledSlider(stringResource(R.string.tb_size), layer.scale, 0.05f..3f, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.4f)
                LabeledSlider(stringResource(R.string.tb_opacity), layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
                Row(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedButton(onClick = { step(layer.copy(flipH = !layer.flipH)) }) { Text(stringResource(R.string.tb_layers_flip)) }
                }
                PictureToneControls(layer, vm)
                // Sticker outline (13 D3) along the image's alpha edge.
                LabeledSlider(stringResource(R.string.tb_layers_sticker_outline), layer.outlineWidth, 0f..LayerMath.MAX_OUTLINE, { edit(layer.copy(outlineWidth = it)) }, vm::commit, reset = 0f)
                if (layer.outlineWidth > 0f) {
                    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.tb_layers_sticker_outline_color), style = MaterialTheme.typography.bodySmall)
                        TEXT_COLORS.forEach { c ->
                            Row(
                                Modifier.size(32.dp).background(Color(c), CircleShape)
                                    .border(if (layer.outlineColor == c) 3.dp else 1.dp, if (layer.outlineColor == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                    .clickable { step(layer.copy(outlineColor = c)) },
                            ) {}
                        }
                    }
                }
            }
            // Paint layers are never selected here.
            is PaintLayer -> Unit
            is ShapeLayer -> ShapeControls(layer, ::edit, ::step, vm)
            is MagnifierLayer -> {
                Text(stringResource(R.string.tb_magnifier_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
                LabeledSlider(stringResource(R.string.tb_size), layer.scale, LayerMath.MIN_LENS..LayerMath.MAX_LENS, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.16f)
                LabeledSlider(stringResource(R.string.tb_magnifier_zoom), layer.zoom, LayerMath.MIN_ZOOM..LayerMath.MAX_ZOOM, { edit(layer.copy(zoom = it)) }, vm::commit, reset = 2f)
                LabeledSlider(stringResource(R.string.tb_opacity), layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
                ColorRow(stringResource(R.string.tb_magnifier_border), layer.borderColor) { step(layer.copy(borderColor = it)) }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tb_magnifier_connector), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = layer.connector, onCheckedChange = { step(layer.copy(connector = it)) })
                }
            }
        }

        // Every layer type can be blended, except freehand paint (never selected here) and the magnifier (plain photo).
        if (layer != null && layer !is PaintLayer && layer !is MagnifierLayer) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tb_layers_blend), style = MaterialTheme.typography.bodySmall)
                BLEND_NAMES.forEach { (id, name) ->
                    FilterChip(selected = ShapeMath.blendOrNormal(layer.blend) == id, onClick = {
                        step(when (layer) {
                            is TextLayer -> layer.copy(blend = id)
                            is ImageLayer -> layer.copy(blend = id)
                            is ShapeLayer -> layer.copy(blend = id)
                            is PaintLayer, is MagnifierLayer -> layer
                        })
                    }, label = { Text(stringResource(name)) })
                }
            }
        }

        // Masks clip text, image and shape layers; freehand paint is never selected here.
        if (layer != null && layer !is PaintLayer && layer !is MagnifierLayer) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tb_layers_mask), style = MaterialTheme.typography.bodySmall)
                MASK_NAMES.forEach { (id, name) ->
                    FilterChip(selected = LayerMask.nameOrNone(layer.mask) == id, onClick = {
                        step(when (layer) {
                            is TextLayer -> layer.copy(mask = id)
                            is ImageLayer -> layer.copy(mask = id)
                            is ShapeLayer -> layer.copy(mask = id)
                            is PaintLayer, is MagnifierLayer -> layer
                        })
                    }, label = { Text(stringResource(name)) })
                }
            }
            if (LayerMask.nameOrNone(layer.mask) != "none") {
                fun withFeather(v: Float): Layer = when (layer) {
                    is TextLayer -> layer.copy(maskFeather = v)
                    is ImageLayer -> layer.copy(maskFeather = v)
                    is ShapeLayer -> layer.copy(maskFeather = v)
                    is PaintLayer, is MagnifierLayer -> layer
                }
                LabeledSlider(stringResource(R.string.tb_layers_mask_feather), layer.maskFeather, 0f..0.5f, { edit(withFeather(it)) }, vm::commit, reset = 0f)
            }
        }

        // "Sau chủ thể" (13 C4): text, image and shape layers can sit behind the cutout subject.
        if (layer != null && layer !is PaintLayer && layer !is MagnifierLayer) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tb_layers_behind), style = MaterialTheme.typography.bodySmall)
                Switch(checked = layer.behindSubject, onCheckedChange = { vm.setBehindSubject(layer.id, it) })
                if (layer.behindSubject && vm.cutoutBusy) Text(stringResource(R.string.tb_layers_behind_busy), style = MaterialTheme.typography.bodySmall)
            }
        }

        if (layer != null) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val id = UUID.randomUUID().toString()
                    val copy = LayerMath.move(
                        when (layer) {
                            is TextLayer -> layer.copy(id = id)
                            is ImageLayer -> layer.copy(id = id)
                            is PaintLayer -> layer.copy(id = id)
                            is ShapeLayer -> layer.copy(id = id)
                            is MagnifierLayer -> layer.copy(id = id)
                        },
                        0.04f, 0.04f,
                    )
                    vm.applyStep { s -> s.copy(layers = s.layers + copy) }
                    onSelect(id)
                }) { Text(stringResource(R.string.tb_layers_duplicate)) }
                OutlinedButton(onClick = {
                    vm.applyStep { s -> s.copy(layers = s.layers.filter { it.id != layer.id }) }
                    onSelect(null)
                }) { Text(stringResource(R.string.tb_delete)) }
            }
        }
    }
}

@Composable
private fun ShapeControls(layer: ShapeLayer, edit: (Layer) -> Unit, step: (Layer) -> Unit, vm: EditorViewModel) {
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_layers_fill), style = MaterialTheme.typography.bodySmall)
        FilterChip(selected = layer.fill == 0L, onClick = { step(layer.copy(fill = 0L)) }, label = { Text(stringResource(R.string.tb_layers_no_fill)) })
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.fill == c) 3.dp else 1.dp, if (layer.fill == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(fill = c)) },
            ) {}
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_layers_fill2), style = MaterialTheme.typography.bodySmall)
        FilterChip(selected = layer.fill2 == 0L, onClick = { step(layer.copy(fill2 = 0L)) }, label = { Text(stringResource(R.string.tb_none)) })
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.fill2 == c) 3.dp else 1.dp, if (layer.fill2 == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(fill2 = c)) },
            ) {}
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_layers_outline_color), style = MaterialTheme.typography.bodySmall)
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.strokeColor == c) 3.dp else 1.dp, if (layer.strokeColor == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(strokeColor = c)) },
            ) {}
        }
    }
    LabeledSlider(stringResource(R.string.tb_outline), layer.strokeWidth, 0f..0.05f, { edit(layer.copy(strokeWidth = it)) }, vm::commit, reset = 0f)
    LabeledSlider(stringResource(R.string.tb_layers_aspect), layer.aspect, 0.2f..5f, { edit(layer.copy(aspect = it)) }, vm::commit, reset = 1f)
    LabeledSlider(stringResource(R.string.tb_size), layer.scale, 0.03f..2f, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.3f)
    LabeledSlider(stringResource(R.string.tb_opacity), layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
}

@Composable
private fun TextControls(layer: TextLayer, edit: (Layer) -> Unit, step: (Layer) -> Unit, vm: EditorViewModel) {
    OutlinedTextField(
        value = layer.text,
        onValueChange = { v -> vm.applyStep { s -> s.copy(layers = LayerMath.replace(s.layers, layer.copy(text = v))) } },
        label = { Text(stringResource(R.string.tb_layers_content)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
    app.lumen.editor.ui.common.FontPicker(layer.font, onPick = { step(layer.copy(font = it)) })
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = layer.bold, onClick = { step(layer.copy(bold = !layer.bold)) }, label = { Text(stringResource(R.string.tb_layers_bold)) })
        FilterChip(selected = layer.italic, onClick = { step(layer.copy(italic = !layer.italic)) }, label = { Text(stringResource(R.string.tb_layers_italic)) })
        listOf(0 to stringResource(R.string.tb_layers_align_left), 1 to stringResource(R.string.tb_layers_align_center), 2 to stringResource(R.string.tb_layers_align_right)).forEach { (a, name) ->
            FilterChip(selected = layer.align == a, onClick = { step(layer.copy(align = a)) }, label = { Text(name) })
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_layers_styles), style = MaterialTheme.typography.bodySmall)
        TextStyles.all.forEach { st ->
            FilterChip(selected = false, onClick = { step(st.apply(layer)) }, label = { Text(st.name) }) // i18n: core Names
        }
    }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (layer.color == c) 3.dp else 1.dp, if (layer.color == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { step(layer.copy(color = c)) },
            ) {}
        }
    }
    // Placed right below text colour so users immediately see background style choices when adding text.
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_layers_text_bg), style = MaterialTheme.typography.bodySmall)
        FilterChip(
            selected = layer.background == 0L,
            onClick = { step(layer.copy(background = 0L)) },
            label = { Text(stringResource(R.string.tb_none)) },
        )
        TEXT_BG_STYLES.forEach { (styleId, nameRes) ->
            FilterChip(
                selected = layer.background != 0L && layer.backgroundStyle == styleId,
                onClick = {
                    val bgColor = if (layer.background != 0L) {
                        layer.background
                    } else {
                        val rgb = layer.color.toInt()
                        val luma = 0.299f * android.graphics.Color.red(rgb) + 0.587f * android.graphics.Color.green(rgb) + 0.114f * android.graphics.Color.blue(rgb)
                        if (luma < 140f) 0xCCFFFFFFL else 0xCC000000L
                    }
                    step(layer.copy(background = bgColor, backgroundStyle = styleId))
                },
                label = { Text(stringResource(nameRes)) },
            )
        }
    }
    if (layer.background != 0L) {
        ColorRow(stringResource(R.string.tb_text_bg_color), layer.background or 0xFF000000L) { c ->
            // Preserve the current alpha byte so picking a new colour does not silently jump opacity to 100%.
            val preserved = (layer.background and 0xFF000000L) or (c and 0xFFFFFFL)
            step(layer.copy(background = preserved))
        }
        LabeledSlider(
            stringResource(R.string.tb_text_bg_alpha),
            layer.backgroundAlpha,
            0f..1f,
            { edit(layer.copy(backgroundAlpha = it)) },
            vm::commit,
            reset = 1f,
        )
    }
    LabeledSlider(stringResource(R.string.tb_layers_text_size), layer.scale, 0.02f..0.5f, { edit(layer.copy(scale = it)) }, vm::commit, reset = 0.08f)
    LabeledSlider(stringResource(R.string.tb_outline), layer.strokeWidth, 0f..0.2f, { edit(layer.copy(strokeWidth = it)) }, vm::commit)
    LabeledSlider(stringResource(R.string.tb_layers_shadow), layer.shadow, 0f..1f, { edit(layer.copy(shadow = it)) }, vm::commit)
    LabeledSlider(stringResource(R.string.tb_text_spacing), layer.letterSpacing, 0f..0.6f, { edit(layer.copy(letterSpacing = it)) }, vm::commit, reset = 0f)
    LabeledSlider(stringResource(R.string.tb_text_line_spacing), layer.lineSpacing, 0.8f..1.6f, { edit(layer.copy(lineSpacing = it)) }, vm::commit, reset = 1f)
    LabeledSlider(stringResource(R.string.tb_opacity), layer.opacity, 0f..1f, { edit(layer.copy(opacity = it)) }, vm::commit, reset = 1f)
    // 13 D2: arc, outer glow and speech-bubble frame.
    LabeledSlider(stringResource(R.string.tb_text_arc), layer.arc, -1f..1f, { edit(layer.copy(arc = it)) }, vm::commit, reset = 0f)
    LabeledSlider(stringResource(R.string.tb_text_glow), layer.glow, 0f..1f, { edit(layer.copy(glow = it)) }, vm::commit, reset = 0f)
    if (layer.glow > 0f) ColorRow(stringResource(R.string.tb_text_glow_color), layer.glowColor) { step(layer.copy(glowColor = it)) }
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_text_bubble), style = MaterialTheme.typography.bodySmall)
        BUBBLE_NAMES.forEach { (id, name) ->
            FilterChip(selected = layer.bubble == id, onClick = { step(layer.copy(bubble = id)) }, label = { Text(stringResource(name)) })
        }
    }
    if (layer.bubble != "none") {
        ColorRow(stringResource(R.string.tb_text_bubble_color), layer.bubbleColor) { step(layer.copy(bubbleColor = it)) }
        ColorRow(stringResource(R.string.tb_layers_outline_color), layer.bubbleStroke, allowNone = true) { step(layer.copy(bubbleStroke = it)) }
        LabeledSlider(stringResource(R.string.tb_text_tail_x), layer.tailX, -3f..3f, { edit(layer.copy(tailX = it)) }, vm::commit, reset = -0.5f)
        LabeledSlider(stringResource(R.string.tb_text_tail_y), layer.tailY, -3f..3f, { edit(layer.copy(tailY = it)) }, vm::commit, reset = 1.6f)
    }
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tb_layers_tile), style = MaterialTheme.typography.bodySmall)
        Switch(checked = layer.tile, onCheckedChange = { step(layer.copy(tile = it)) })
    }
    if (layer.tile) LabeledSlider(stringResource(R.string.tb_layers_gap), layer.tileGap, 0.02f..0.5f, { edit(layer.copy(tileGap = it)) }, vm::commit, reset = 0.15f)
}

/** Label plus colour swatches; [allowNone] adds a "none" chip that picks 0. */
@Composable
private fun ColorRow(label: String, selected: Long, allowNone: Boolean = false, onPick: (Long) -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        if (allowNone) FilterChip(selected = selected == 0L, onClick = { onPick(0L) }, label = { Text(stringResource(R.string.tb_none)) })
        TEXT_COLORS.forEach { c ->
            Row(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (selected == c) 3.dp else 1.dp, if (selected == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            ) {}
        }
    }
}

/** Decodes a sticker PNG at thumbnail size so a long list never holds full-size bitmaps. */
private fun decodeThumb(file: File): androidx.compose.ui.graphics.ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 128) sample *= 2
    val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return bmp.asImageBitmap()
}
