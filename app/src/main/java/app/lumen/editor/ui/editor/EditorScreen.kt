package app.lumen.editor.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.editor.LumenApp
import app.lumen.editor.data.EditClipboard
import app.lumen.editor.data.ExportOptions
import app.lumen.editor.model.EditState
import app.lumen.editor.model.CloneStroke
import app.lumen.editor.model.Stroke
import app.lumen.editor.model.WarpStroke
import app.lumen.editor.data.ImageIO
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.FrameRenderer
import app.lumen.editor.model.MagnifierLayer
import app.lumen.editor.engine.LayerRenderer
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.engine.ai.Upscaler
import app.lumen.editor.ui.editor.tools.AdjustPanel
import app.lumen.editor.ui.editor.tools.ColorPanel
import app.lumen.editor.ui.editor.tools.CropPanel
import app.lumen.editor.ui.common.HintBanner
import app.lumen.editor.ui.editor.tools.BokehOverlay
import app.lumen.editor.ui.editor.tools.BokehPanel
import app.lumen.editor.ui.editor.tools.CloneOverlay
import app.lumen.editor.ui.editor.tools.BodyOverlay
import app.lumen.editor.ui.editor.tools.BodyPanel
import app.lumen.editor.ui.editor.tools.FaceOverlay
import app.lumen.editor.ui.editor.tools.FacePanel
import app.lumen.editor.ui.editor.tools.HairOverlay
import app.lumen.editor.ui.editor.tools.HairPanel
import app.lumen.editor.ui.editor.tools.MakeupOverlay
import app.lumen.editor.ui.editor.tools.MakeupPanel
import app.lumen.editor.ui.editor.tools.MakeupUi
import app.lumen.editor.ui.editor.tools.ClonePanel
import app.lumen.editor.ui.editor.tools.CurvesPanel
import app.lumen.editor.ui.editor.tools.EffectPanel
import app.lumen.editor.ui.editor.tools.FramePanel
import app.lumen.editor.ui.editor.tools.FilterPanel
import app.lumen.editor.ui.editor.tools.LayerOverlay
import app.lumen.editor.ui.editor.tools.LayersPanel
import app.lumen.editor.ui.editor.tools.LocalOverlay
import app.lumen.editor.ui.editor.tools.LiquifyOverlay
import app.lumen.editor.ui.editor.tools.LiquifyPanel
import app.lumen.editor.ui.editor.tools.LocalPanel
import app.lumen.editor.ui.editor.tools.MosaicOverlay
import app.lumen.editor.ui.editor.tools.MosaicPanel
import app.lumen.editor.ui.editor.tools.PaintOverlay
import app.lumen.editor.ui.editor.tools.PaintPanel
import app.lumen.editor.ui.editor.tools.ReshapeOverlay
import app.lumen.editor.ui.editor.tools.ReshapePanel
import app.lumen.editor.ui.editor.tools.SelectivePanel
import app.lumen.editor.ui.editor.tools.LensPanel
import app.lumen.editor.ui.editor.tools.LightOverlay
import app.lumen.editor.ui.editor.tools.LightPanel
import app.lumen.editor.ui.editor.tools.StretchOverlay
import app.lumen.editor.ui.editor.tools.StretchPanel
import app.lumen.editor.ui.editor.tools.RegionOverlay
import app.lumen.editor.ui.editor.tools.RegionPanel
import app.lumen.editor.ui.editor.tools.CutoutOverlay
import app.lumen.editor.ui.editor.tools.CutoutPanel
import app.lumen.editor.ui.editor.tools.RemoveOverlay
import app.lumen.editor.ui.editor.tools.RemovePanel
import app.lumen.editor.ui.editor.tools.FaceRestorePanel
import app.lumen.editor.ui.common.ExportDialog
import app.lumen.editor.ui.common.SizeOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.core.graphics.scale
import kotlinx.coroutines.launch
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource

private enum class Tool(@StringRes val labelRes: Int) {
    Preset(R.string.preset_tool),
    // Portrait tools come right after the basics: they are the app's main features (Xingtu-style "Chân dung").
    Crop(R.string.core_tool_crop), Adjust(R.string.core_tool_adjust), Filter(R.string.core_tool_filter),
    Face(R.string.core_tool_face), Makeup(R.string.core_tool_makeup), Hair(R.string.core_tool_hair), Body(R.string.core_tool_body), FaceRestore(R.string.fr_tool),
    Cutout(R.string.core_tool_cutout), Bokeh(R.string.core_tool_bokeh), Remove(R.string.rm_tool),
    Curves(R.string.core_tool_curves), Color(R.string.core_tool_color), Selective(R.string.core_tool_selective), Local(R.string.core_tool_local),
    Layers(R.string.core_tool_layers), Paint(R.string.core_tool_paint), Mosaic(R.string.core_tool_mosaic), Effect(R.string.core_tool_effect), Frame(R.string.core_tool_frame),
    Liquify(R.string.core_tool_liquify), Reshape(R.string.core_tool_reshape), Clone(R.string.core_tool_clone),
    LightFx(R.string.core_tool_lightfx), Lens(R.string.core_tool_lens), Stretch(R.string.core_tool_stretch), Region(R.string.core_tool_region),
    Text(R.string.tx_tool), OldPhoto(R.string.op_tool), Sky(R.string.skyr_tool),
}

/** Tools whose preview can be zoomed (pinch, two-finger pan, + / −): the editing tools, not the colour / whole-photo ones. */
private val ZOOM_TOOLS = setOf(
    Tool.Face, Tool.Makeup, Tool.Hair, Tool.Body, Tool.FaceRestore, Tool.Cutout, Tool.Bokeh, Tool.Remove, Tool.Text, Tool.Clone,
    Tool.Local, Tool.Region, Tool.Sky, Tool.Layers, Tool.Paint, Tool.Mosaic, Tool.Liquify, Tool.Reshape, Tool.Stretch, Tool.LightFx,
)

/** Tool bar groups (two rows: groups, then the tools of the selected group). */
private enum class ToolGroup(@StringRes val labelRes: Int, val tools: List<Tool>) {
    Presets(R.string.preset_group_preset, listOf(Tool.Preset)),
    Portrait(R.string.preset_group_portrait, listOf(Tool.Face, Tool.Makeup, Tool.Hair, Tool.Body, Tool.FaceRestore)),
    Adjust(R.string.preset_group_adjust, listOf(Tool.Crop, Tool.Adjust, Tool.Curves, Tool.Color, Tool.Selective, Tool.Local, Tool.OldPhoto)),
    Filters(R.string.preset_group_filter, listOf(Tool.Filter, Tool.Sky, Tool.Effect, Tool.LightFx, Tool.Lens, Tool.Frame, Tool.Region)),
    Background(R.string.preset_group_background, listOf(Tool.Cutout, Tool.Bokeh, Tool.Remove, Tool.Text, Tool.Clone)),
    Draw(R.string.preset_group_draw, listOf(Tool.Layers, Tool.Paint, Tool.Mosaic)),
    Reshape(R.string.preset_group_reshape, listOf(Tool.Liquify, Tool.Reshape, Tool.Stretch));

    companion object {
        fun of(tool: Tool): ToolGroup = entries.first { tool in it.tools }
    }
}

private const val THUMB_SIDE = 360
private const val COMPOSITE_SIDE = 1440

private val EXPORT_SIZES = listOf(SizeOption("", Int.MAX_VALUE, R.string.core_size_original), SizeOption("4096", 4096), SizeOption("2048", 2048), SizeOption("1080", 1080))

@Composable
fun EditorScreen(vm: EditorViewModel, onClose: () -> Unit, initialTool: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Short confirmations such as "model installed": a Toast goes away by itself (vm.error stays on the canvas).
    androidx.compose.runtime.LaunchedEffect(vm) { vm.toasts.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    val previewView = remember { PreviewView(context) }
    val montage = initialTool == app.lumen.editor.ui.home.MONTAGE_TOOL
    var tool by remember { mutableStateOf(if (montage) Tool.Cutout else Tool.entries.firstOrNull { it.name == initialTool } ?: Tool.Adjust) }
    var brush by remember { mutableStateOf(Stroke()) }
    var mosaicBrush by remember { mutableStateOf(Stroke(width = 0.05f)) }
    var warpBrush by remember { mutableStateOf(WarpStroke()) }
    var cloneBrush by remember { mutableStateOf(CloneStroke()) }
    var removeBrush by remember { mutableStateOf(Stroke(width = 0.05f)) }
    // Pending (not yet removed) strokes of the remove tool, in source uv.
    var removeStrokes by remember { mutableStateOf<List<Stroke>>(emptyList()) }
    // Remove tool: taps select with MobileSAM instead of painting; subtract = those taps shrink the selection.
    var removeTapMode by remember { mutableStateOf(false) }
    var removeSubtract by remember { mutableStateOf(false) }
    // Text tool: "Sửa chữ" shows the found lines for a tap. Body tool: tattoo brush strokes (source uv), pending.
    var textEditing by remember { mutableStateOf(false) }
    var bodyTattoo by remember { mutableStateOf(false) }
    var tattooBrush by remember { mutableStateOf(Stroke(width = 0.04f)) }
    var tattooStrokes by remember { mutableStateOf<List<Stroke>>(emptyList()) }
    var reshapeSelected by remember { mutableStateOf<Int?>(null) }
    // "rays", "leak" or "spot:<index>"; null = nothing picked.
    var lightTarget by remember { mutableStateOf<String?>(null) }
    var regionSelected by remember { mutableStateOf<Int?>(null) }
    var regionBrush by remember { mutableStateOf(Stroke(width = 0.06f)) }
    var skyBrush by remember { mutableStateOf(Stroke(brush = "solid", width = 0.05f)) }
    var cutoutBrush by remember { mutableStateOf(Stroke(width = 0.05f)) }
    // null = tap to focus; a stroke = paint keep-sharp / force-blur areas.
    var bokehBrush by remember { mutableStateOf<Stroke?>(null) }
    // null = no brush (hold to compare); a stroke = paint add-hair ("solid") / remove-hair ("eraser") areas.
    var hairBrush by remember { mutableStateOf<Stroke?>(null) }
    var faceSelected by remember { mutableStateOf(0) }
    // Shared by the makeup panel and overlay: group, pen, selected mole, eyedropper.
    var makeupUi by remember { mutableStateOf(MakeupUi()) }
    var menuOpen by remember { mutableStateOf(false) }
    var comparing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var askExport by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var localSelected by remember { mutableStateOf<Int?>(null) }
    var layerSelected by remember { mutableStateOf<String?>(null) }
    // Cut-out tool, pasted pictures: null = cut this photo, "move" = drag / pinch the picture, "erase" = eraser brush.
    var pastedMode by remember { mutableStateOf<String?>(null) }
    var eraseWidth by remember { mutableStateOf(0.06f) }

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
    // In the face restore tool, holding the photo shows it without the restoration.
    val shown = when {
        tool == Tool.FaceRestore && comparing -> vm.previewBeforeRestore ?: preview
        // Old photo: holding shows the photo before colourising.
        tool == Tool.OldPhoto && comparing -> vm.uncoloredPreview ?: preview
        else -> preview
    }
    // Leaving a tool drops its pending screen state (found text lines, tattoo strokes).
    LaunchedEffect(tool) {
        // A message belongs to the tool that raised it; it must not follow the user to other tools.
        vm.clearError()
        // Each tool starts fitted; colour tools never zoom.
        EditorZoom.state = app.lumen.editor.engine.ViewZoom.State()
        if (tool != Tool.Text) { textEditing = false; vm.clearTextLines() }
        if (tool != Tool.Body) { bodyTattoo = false; tattooStrokes = emptyList() }
        if (tool != Tool.Cutout) pastedMode = null
    }
    LaunchedEffect(shown) { shown?.let(previewView::setImage) }
    LaunchedEffect(previewView) { androidx.compose.runtime.snapshotFlow { EditorZoom.state }.collect(previewView::setViewZoom) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { EditorZoom.state = app.lumen.editor.engine.ViewZoom.State() } }

    // "Nền: Ảnh": the render leaves the background transparent; the chosen photo goes underneath.
    fun underlayBackground(rendered: Bitmap, s: EditState): Bitmap {
        if (!app.lumen.editor.engine.BackgroundPlate.active(s.cutout, vm.cutoutMask != null)) return rendered
        val plate = vm.backgroundPlate() ?: return rendered
        return app.lumen.editor.engine.BackgroundPlate.underlay(rendered, plate, s.cutout).also { if (it !== rendered) rendered.recycle() }
    }

    // Bầu trời (thay trời): built-in skies decoded once per editor.
    val skyPlates = remember { HashMap<String, Bitmap?>() }
    fun skyPlate(source: String): Bitmap? = skyPlates.getOrPut(source) {
        if (source.startsWith("builtin:")) {
            runCatching { context.assets.open("skies/${source.removePrefix("builtin:")}.jpg").use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull()
        } else {
            vm.layerBitmap(source)
        }
    }

    // Sky replacement: the sky photo through the photo's global look, the sky mask through its geometry, then the
    // automatic colour match on the CPU (SkyComposite). Same steps for preview, thumbnail and export.
    suspend fun replaceSky(rendered: Bitmap, s: EditState): Bitmap {
        if (!s.sky.active) return rendered
        val source = s.sky.source ?: return rendered
        val plate = skyPlate(source) ?: return rendered
        val maskBmp = vm.skyMaskBitmap(s) ?: return rendered
        val oldSky = vm.oldSkyProfile(s) ?: return rendered
        val side = maxOf(rendered.width, rendered.height)
        val styled = previewView.renderOther(plate, app.lumen.editor.engine.SkyPasses.plateState(s), side, keepBodyWarp = false)
        val alpha = previewView.renderOther(maskBmp, app.lumen.editor.engine.SkyPasses.geometryState(s), side, keepBodyWarp = true)
        val out = withContext(Dispatchers.Default) { app.lumen.editor.engine.SkyComposite.compose(rendered, styled, alpha, s.sky, oldSky) }
        styled.recycle()
        alpha.recycle()
        rendered.recycle()
        return out
    }

    /** Overlay layers are drawn on the rendered bitmap so preview and export agree. */
    // Blend modes need the photo underneath, which the overlay surface does not have. Once the
    // state settles, show a real composite instead so the preview matches the saved file.
    var composite by remember { mutableStateOf<Triple<EditState, Boolean, Bitmap>?>(null) }
    // Last rendered output under the layers, kept so the live overlay can draw magnifiers while a layer is dragged.
    var lensPhoto by remember { mutableStateOf<Bitmap?>(null) }
    // The frame is only previewed on its own tab; elsewhere the overlays need the bare image.
    val framed = tool == Tool.Frame && state.frame.active
    val photoBackground = app.lumen.editor.engine.BackgroundPlate.active(state.cutout, vm.cutoutMask != null)
    val hasLens = state.layers.any { it is MagnifierLayer }
    // Magnifiers enlarge the rendered photo, which only the composite has (13 D4).
    val needsComposite = framed || photoBackground || hasLens || state.sky.active || state.layers.any { it.blend != "normal" }
    LaunchedEffect(state, needsComposite, framed, preview) {
        if (!needsComposite || preview == null) { composite = null; return@LaunchedEffect }
        delay(150)
        val snapshot = state
        val rendered = runCatching { previewView.render(null, COMPOSITE_SIDE) }.getOrNull() ?: return@LaunchedEffect
        val bmp = underlayBackground(runCatching { replaceSky(rendered, snapshot) }.getOrElse { rendered }, snapshot)
        lensPhoto = if (snapshot.layers.any { it is MagnifierLayer }) bmp.copy(Bitmap.Config.ARGB_8888, false) else null
        LayerRenderer.draw(Canvas(bmp), bmp.width.toFloat(), bmp.height.toFloat(), snapshot.layers, vm.subjectMatte, bmp) { vm.layerBitmap(it) }
        composite = Triple(snapshot, framed, if (framed) FrameRenderer.apply(bmp, snapshot.frame) else bmp)
    }
    val compositeBitmap = composite?.takeIf { it.first === state && it.second == framed && tool != Tool.Crop && !comparing }?.third

    suspend fun withLayers(rendered: Bitmap): Bitmap {
        val bitmap = underlayBackground(replaceSky(rendered, state), state)
        if (state.layers.isNotEmpty()) {
            LayerRenderer.draw(Canvas(bitmap), bitmap.width.toFloat(), bitmap.height.toFloat(), state.layers, vm.subjectMatte, bitmap) { vm.layerBitmap(it) }
        }
        // The frame goes last so layers sit on the photo, not on the canvas border.
        return FrameRenderer.apply(bitmap, state.frame)
    }

    fun close() {
        if (busy) return
        if (preview == null) { onClose(); return }
        busy = true
        scope.launch {
            runCatching { vm.saveThumbnail(withLayers(previewView.render(null, THUMB_SIDE))) }
            busy = false
            onClose()
        }
    }

    // Super-resolution export: progress shown in a dialog, cancellable (the work can take minutes on a large photo).
    var exportStatus by remember { mutableStateOf<app.lumen.editor.engine.ExportStatus?>(null) }
    var exportJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun export(options: ExportOptions) {
        if (busy || preview == null) return
        busy = true
        exportJob = scope.launch {
            try {
                val full = vm.loadFullRes(previewView.renderer.maxTextureSize.coerceAtMost(8192))
                val out = if (options.upscale > 1) {
                    // The upscaled result is capped (Upscaler.MAX_OUTPUT_SIDE), so render no larger than that / factor.
                    val side = minOf(options.maxSide, Upscaler.MAX_OUTPUT_SIDE / options.upscale)
                    val small = withLayers(previewView.render(full, side))
                    // The work is known now: one model pass per tile. The dialog shows percent and time left from it.
                    val progress = app.lumen.editor.engine.ExportProgress(Upscaler.tileCount(small.width, small.height))
                    exportStatus = progress.status()
                    val upscaled = vm.upscale(small, options.upscale) {
                        progress.tileDone()
                        exportStatus = progress.status()
                    }.also { if (it !== small) small.recycle() }
                    progress.saving()
                    exportStatus = progress.status()
                    upscaled
                } else {
                    withLayers(previewView.render(full, options.maxSide))
                }
                val name = "lumen_${System.currentTimeMillis()}"
                if (options.width > 0 && options.height > 0) {
                    // Exact size (13 E3): stretch only when the ratio was unlocked; quality search and DPI happen while encoding.
                    val sized = if (out.width == options.width && out.height == options.height) out else out.scale(options.width, options.height)
                    val bytes = withContext(Dispatchers.Default) { ImageIO.encodeForExport(sized, options) }
                    ImageIO.saveBytesToGallery(context, bytes, name, options.format.mime, options.format.extension)
                    Toast.makeText(context, Strings.t(R.string.size_saved, sized.width, sized.height, (bytes.size + 1023) / 1024), Toast.LENGTH_SHORT).show()
                    vm.saveThumbnail(withLayers(previewView.render(null, THUMB_SIDE)))
                    return@launch
                }
                ImageIO.saveToGallery(context, out, name, options.format, options.quality)
                vm.saveThumbnail(withLayers(previewView.render(null, THUMB_SIDE)))
                Toast.makeText(context, Strings.t(R.string.core_saved, out.width, out.height), Toast.LENGTH_SHORT).show()
            } catch (e: kotlinx.coroutines.CancellationException) {
                Toast.makeText(context, Strings.t(R.string.sr_cancelled), Toast.LENGTH_SHORT).show()
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, Strings.t(R.string.core_save_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
            } finally {
                busy = false
                exportStatus = null
                exportJob = null
            }
        }
    }

    exportStatus?.let { s ->
        app.lumen.editor.ui.common.ExportProgressDialog(s, onCancel = { exportJob?.cancel() })
    }

    val doneLabel = stringResource(R.string.core_done)
    val undoLabel = stringResource(R.string.core_undo)
    val redoLabel = stringResource(R.string.core_redo)
    val moreLabel = stringResource(R.string.core_more)

    // Demo pictures for looks, effects and presets, rendered from the bundled sample photo.
    val demoSource = remember { android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.demo_macaw) }
    val demoThumbs = remember(previewView, demoSource) { DemoThumbs(previewView, demoSource) }
    androidx.compose.runtime.CompositionLocalProvider(LocalDemoThumbs provides demoThumbs) {
    // Exclude system edge-back gesture when drawing with a brush or interacting inside a zoomed region.
    val drawToolActive = tool == Tool.Paint || tool == Tool.Mosaic || tool == Tool.Liquify || tool == Tool.Clone ||
        tool == Tool.Remove || tool == Tool.Cutout || tool == Tool.Bokeh || tool == Tool.Hair ||
        tool == Tool.Region || tool == Tool.Sky || (tool == Tool.Body && bodyTattoo) || tool == Tool.Makeup
    val excludeBackGesture = drawToolActive || !EditorZoom.state.isIdentity
    var previewWindowBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = ::close, modifier = Modifier.semantics { contentDescription = doneLabel }) { Text("‹ $doneLabel") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::undo, enabled = vm.canUndo, modifier = Modifier.semantics { contentDescription = undoLabel }) { Text("↶", style = MaterialTheme.typography.headlineSmall) }
            TextButton(onClick = vm::redo, enabled = vm.canRedo, modifier = Modifier.semantics { contentDescription = redoLabel }) { Text("↷", style = MaterialTheme.typography.headlineSmall) }
            Box {
                TextButton(onClick = { menuOpen = true }, modifier = Modifier.semantics { contentDescription = moreLabel }) { Text("⋯", style = MaterialTheme.typography.headlineSmall) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.core_copy_edits)) }, onClick = { EditClipboard.copy(state); menuOpen = false })
                    DropdownMenuItem(text = { Text(stringResource(R.string.core_paste_edits)) }, enabled = EditClipboard.hasContent, onClick = { vm.applyStep { EditClipboard.paste(it) }; menuOpen = false })
                }
            }
            TextButton(onClick = { askExport = true }, enabled = !busy && preview != null) { Text(stringResource(R.string.core_save_photo)) }
        }

        val clearArgb = MaterialTheme.colorScheme.background.toArgb()
        val zoomable = tool in ZOOM_TOOLS && preview != null
        var previewSize by remember { mutableStateOf(0f to 0f) }
        // Where two fingers already mean something (moving / pinching a layer), the canvas zoom yields.
        val twoFingerOwned = (tool == Tool.Layers && layerSelected != null) || (tool == Tool.Cutout && pastedMode == "move")
        val currentZoomable by androidx.compose.runtime.rememberUpdatedState(zoomable && !twoFingerOwned)
        val currentPreview by androidx.compose.runtime.rememberUpdatedState(preview)
        val currentCrop by androidx.compose.runtime.rememberUpdatedState(state.crop)
        Box(
            Modifier.weight(1f).fillMaxWidth()
                // Zoomed overlays (layers, brushes) must not spill over the panels around the preview.
                .clipToBounds()
                .then(if (excludeBackGesture) Modifier.systemGestureExclusion() else Modifier)
                .onGloballyPositioned { previewWindowBounds = it.boundsInWindow() }
                .onSizeChanged { previewSize = it.width.toFloat() to it.height.toFloat() }
                .pointerInput(Unit) {
                // Seen before the overlays (Initial pass): two fingers zoom and pan the view; brush overlays cancel a
                // stroke when a second finger lands, so nothing is painted by the pinch.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val photo = currentPreview
                        if (currentZoomable && photo != null && event.changes.count { it.pressed } >= 2) {
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val fit = previewFit(w, h, photo.width, photo.height, currentCrop, fullCanvas = false)
                            val c = event.calculateCentroid(useCurrent = false)
                            val pan = event.calculatePan()
                            EditorZoom.state = app.lumen.editor.engine.ViewZoom.pinch(fit, w, h, EditorZoom.state, c.x, c.y, event.calculateZoom(), pan.x, pan.y)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { previewView },
                update = { v ->
                    v.setCutoutMask(vm.cutoutMask, visible = tool == Tool.Cutout)
                    v.setBokehField(vm.bokehField, visible = tool == Tool.Bokeh && bokehBrush != null)
                    v.setFlashField(vm.flashField)
                    v.setSkyMasks(vm.skyMasks)
                    v.setFaceRender(vm.faceRender)
                    v.setMakeupRender(vm.makeupRender)
                    v.setClearColor(clearArgb)
                    v.setBodyWarp(vm.bodyWarp)
                    v.setHairWarp(vm.hairWarp)
                    v.setHairField(vm.hairField, visible = tool == Tool.Hair && hairBrush != null && hairBrush?.brush != "grow")
                    v.setState(if (comparing) state.original() else state, showFullCanvas = tool == Tool.Crop)
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (tool != Tool.Crop && tool != Tool.Local && tool != Tool.Layers && !(tool == Tool.Sky && state.sky.active) && tool != Tool.Paint && tool != Tool.Mosaic && tool != Tool.Liquify && tool != Tool.Reshape && tool != Tool.Clone && tool != Tool.Remove &&
                tool != Tool.LightFx && tool != Tool.Stretch && tool != Tool.Region && tool != Tool.Cutout && tool != Tool.Bokeh && tool != Tool.Face && tool != Tool.Makeup && tool != Tool.Hair && tool != Tool.Body &&
                !(tool == Tool.Text && textEditing) && !picking
            ) {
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
            if (preview != null) {
                // Layer positions are relative to the cropped image, so hide them in the full-canvas crop view.
                if (compositeBitmap != null && EditorZoom.state.isIdentity) Image(compositeBitmap.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))  // opaque: a framed image has another aspect than the GL view behind it
                if (tool != Tool.Crop) LayerOverlay(state, vm, preview, interactive = tool == Tool.Layers || (tool == Tool.Cutout && pastedMode == "move"), hideLayers = compositeBitmap != null && EditorZoom.state.isIdentity, photo = lensPhoto.takeIf { hasLens }, selected = layerSelected, onSelect = { layerSelected = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Paint) PaintOverlay(state, vm, preview, brush, Modifier.fillMaxSize())
                if (tool == Tool.Mosaic) MosaicOverlay(state, vm, preview, mosaicBrush, Modifier.fillMaxSize())
                if (tool == Tool.Liquify) LiquifyOverlay(state, vm, preview, warpBrush, Modifier.fillMaxSize())
                if (tool == Tool.Reshape) ReshapeOverlay(state, vm, preview, reshapeSelected, onSelect = { reshapeSelected = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.LightFx) LightOverlay(state, vm, preview, lightTarget, onTarget = { lightTarget = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Stretch) StretchOverlay(state, vm, preview, Modifier.fillMaxSize())
                if (tool == Tool.Cutout && pastedMode == "erase") app.lumen.editor.ui.editor.tools.PictureEraseOverlay(state, vm, preview, layerSelected, eraseWidth, Modifier.fillMaxSize())
                if (tool == Tool.Cutout && pastedMode == null) CutoutOverlay(state, vm, preview, cutoutBrush, Modifier.fillMaxSize(), onLongPress = {
                    scope.launch {
                        app.lumen.editor.ui.editor.tools.CutoutActions.copySubject(context, vm)?.let {
                            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                })
                if (tool == Tool.Bokeh) BokehOverlay(state, vm, preview, bokehBrush, Modifier.fillMaxSize())
                if (tool == Tool.Face) FaceOverlay(state, vm, preview, faceSelected, onSelect = { faceSelected = it }, onCompare = { comparing = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Hair) HairOverlay(state, vm, preview, hairBrush, onCompare = { comparing = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Body && !bodyTattoo) BodyOverlay(state, vm, preview, onCompare = { comparing = it }, modifier = Modifier.fillMaxSize())
                // Tattoo brush (13 B13): the remove tool's painting overlay, with its own pending strokes.
                if (tool == Tool.Body && bodyTattoo) RemoveOverlay(
                    state, vm, preview, tattooBrush, tattooStrokes, onStrokes = { tattooStrokes = it }, onCompare = { comparing = it },
                    tapMode = false, subtract = false, modifier = Modifier.fillMaxSize(),
                )
                if (tool == Tool.Text && textEditing) app.lumen.editor.ui.editor.tools.TextOverlay(state, vm, preview, onCompare = { comparing = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Makeup) MakeupOverlay(state, vm, preview, makeupUi, onUi = { makeupUi = it }, selected = faceSelected, onSelect = { faceSelected = it }, onCompare = { comparing = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Sky) app.lumen.editor.ui.editor.tools.SkyOverlay(state, vm, preview, skyBrush, onCompare = { comparing = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Region) RegionOverlay(state, vm, preview, regionSelected, onSelect = { regionSelected = it }, brush = regionBrush, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Remove) RemoveOverlay(
                    state, vm, preview, removeBrush, removeStrokes, onStrokes = { removeStrokes = it }, onCompare = { comparing = it },
                    tapMode = removeTapMode, subtract = removeSubtract, modifier = Modifier.fillMaxSize(),
                )
                if (tool == Tool.Clone) CloneOverlay(state, vm, preview, cloneBrush, onBrush = { cloneBrush = it }, modifier = Modifier.fillMaxSize())
                if (tool == Tool.Local || (tool == Tool.Selective && picking)) {
                    LocalOverlay(state, vm, preview, picking, onPicked = { picking = false }, selected = localSelected, onSelect = { localSelected = it }, modifier = Modifier.fillMaxSize())
                }
            }
            if (preview == null || busy) CircularProgressIndicator()
            if (zoomable) app.lumen.editor.ui.common.ZoomButtons(
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                zoomed = !EditorZoom.state.isIdentity,
                onStep = { factor ->
                    val photo = preview ?: return@ZoomButtons
                    val (w, h) = previewSize
                    if (w <= 0f || h <= 0f) return@ZoomButtons
                    val fit = previewFit(w, h, photo.width, photo.height, state.crop, fullCanvas = false)
                    EditorZoom.state = app.lumen.editor.engine.ViewZoom.step(fit, w, h, EditorZoom.state, factor)
                },
                onReset = { EditorZoom.state = app.lumen.editor.engine.ViewZoom.State() },
            )
        }

        when (tool) {
            Tool.Adjust -> HintBanner("compare", stringResource(R.string.core_hint_compare))
            Tool.Curves -> HintBanner("curve-points", stringResource(R.string.core_hint_curves))
            else -> Unit
        }
        if (tool == Tool.Adjust || tool == Tool.Curves) HistogramStrip(previewView, state, Modifier.fillMaxWidth().padding(horizontal = 16.dp))

        when (tool) {
            Tool.Crop -> CropPanel(state, preview?.let { Geometry.canvasSize(it.width, it.height, state.crop) }, vm)
            Tool.Adjust -> AdjustPanel(state, vm)
            Tool.Curves -> CurvesPanel(state, vm)
            Tool.Color -> ColorPanel(state, vm)
            Tool.Selective -> SelectivePanel(state, vm, onPick = { picking = it })
            Tool.Local -> LocalPanel(state, vm, localSelected, onSelect = { localSelected = it })
            Tool.Filter -> FilterPanel(state, vm, onEditRegion = { i -> regionSelected = i; regionBrush = regionBrush.copy(brush = "solid"); tool = Tool.Region })
            Tool.Layers -> LayersPanel(state, vm, layerSelected, onSelect = { layerSelected = it })
            Tool.Paint -> PaintPanel(state, vm, brush, onBrush = { brush = it })
            Tool.Mosaic -> MosaicPanel(state, vm, mosaicBrush, onBrush = { mosaicBrush = it })
            Tool.Effect -> EffectPanel(state, vm)
            Tool.Frame -> FramePanel(state, vm)
            Tool.Liquify -> LiquifyPanel(state, vm, warpBrush, onBrush = { warpBrush = it })
            Tool.Reshape -> ReshapePanel(state, vm, reshapeSelected, onSelect = { reshapeSelected = it })
            Tool.Clone -> ClonePanel(state, vm, cloneBrush, onBrush = { cloneBrush = it })
            Tool.FaceRestore -> FaceRestorePanel(state, vm)
            Tool.Preset -> app.lumen.editor.ui.editor.tools.PresetPanel(state, vm)
            Tool.Remove -> RemovePanel(
                vm, removeBrush, onBrush = { removeBrush = it }, strokes = removeStrokes, onStrokes = { removeStrokes = it },
                tapMode = removeTapMode, onTapMode = { removeTapMode = it }, subtract = removeSubtract, onSubtract = { removeSubtract = it },
            )
            Tool.LightFx -> LightPanel(state, vm, lightTarget, onTarget = { lightTarget = it })
            Tool.Lens -> LensPanel(state, vm)
            Tool.Stretch -> StretchPanel(state, vm)
            Tool.Cutout -> CutoutPanel(
                state, vm, cutoutBrush, onBrush = { cutoutBrush = it }, autoAddPicture = montage,
                pasted = app.lumen.editor.ui.editor.tools.PastedPictures(
                    mode = pastedMode, eraseWidth = eraseWidth, selected = layerSelected,
                    onMode = { pastedMode = it }, onEraseWidth = { eraseWidth = it }, onSelect = { layerSelected = it },
                ),
            )
            Tool.Bokeh -> BokehPanel(state, vm, bokehBrush, onBrush = { bokehBrush = it })
            Tool.Face -> FacePanel(state, vm, faceSelected, onSelect = { faceSelected = it })
            Tool.Hair -> HairPanel(state, vm, hairBrush, onBrush = { hairBrush = it })
            Tool.Body -> BodyPanel(
                state, vm, preview?.width ?: 0, preview?.height ?: 0,
                tattoo = bodyTattoo, onTattoo = { bodyTattoo = it }, tattooBrush = tattooBrush, onTattooBrush = { tattooBrush = it },
                tattooStrokes = tattooStrokes, onTattooStrokes = { tattooStrokes = it },
            )
            Tool.Text -> app.lumen.editor.ui.editor.tools.TextPanel(vm, textEditing, onEditing = { textEditing = it })
            Tool.OldPhoto -> app.lumen.editor.ui.editor.tools.OldPhotoPanel(state, vm)
            Tool.Makeup -> MakeupPanel(state, vm, makeupUi, onUi = { makeupUi = it }, selected = faceSelected, onSelect = { faceSelected = it })
            Tool.Sky -> app.lumen.editor.ui.editor.tools.SkyPanel(state, vm, skyBrush, onBrush = { skyBrush = it })
            Tool.Region -> RegionPanel(state, vm, regionSelected, onSelect = { regionSelected = it }, brush = regionBrush, onBrush = { regionBrush = it })
        }

        // Two rows: the tools of the current group, then the groups (picking a group opens its first tool).
        val toolGroup = ToolGroup.of(tool)
        if (toolGroup.tools.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                toolGroup.tools.forEach { t -> IconToolTab(toolIcon(t.name), stringResource(t.labelRes), t == tool, Modifier.padding(horizontal = 12.dp)) { tool = t } }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolGroup.entries.forEach { g ->
                FilterChip(
                    selected = g == toolGroup,
                    onClick = { if (g != toolGroup) tool = g.tools.first() },
                    label = { Text(stringResource(g.labelRes)) },
                    leadingIcon = { androidx.compose.material3.Icon(toolGroupIcon(g.name), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
        // Messages sit below the menu, never over the photo (they hid the face being edited).
        vm.error?.let { EditorNotice(it, onDismiss = vm::clearError) }
    }
    // Predictive back with cancel-by-drag-back and edge arrow indicator, ignoring swipes inside active draw/zoom bounds.
    app.lumen.editor.ui.common.PredictiveBackOverlay(
        enabled = true,
        blockRegion = if (excludeBackGesture) previewWindowBounds else null,
        onBack = ::close,
    )
    }
    }

    vm.missingPack?.let { pack ->
        val progress = vm.downloads?.progress?.collectAsState()?.value?.get(pack.id)
        app.lumen.editor.ui.common.ModelPackDialog(
            pack,
            progress = progress,
            onDownload = vm::downloadMissingPack,
            onCancel = vm::cancelPackDownload,
            onDismiss = { vm.dismissMissingPack() },
        )
    }

    if (askExport) {
        val settings = remember { (context.applicationContext as LumenApp).settings.load() }
        // The exact-size section needs the output ratio (crop, frame); a small render gives it.
        val aspect by androidx.compose.runtime.produceState<Float?>(null) {
            value = runCatching { withLayers(previewView.render(null, 256)).let { it.width.toFloat() / it.height } }.getOrNull()
        }
        ExportDialog(EXPORT_SIZES, ExportOptions(settings.exportFormat, settings.exportQuality, settings.editorExportSize), onDismiss = { askExport = false }, allowUpscale = true, customAspect = aspect) { options ->
            askExport = false
            export(options)
        }
    }
}

/** How long an editor message stays before it goes away by itself. */
internal const val EDITOR_NOTICE_MS = 8_000L

/** A message under the editor's menu: closes with ✕, on a tool change, or after [EDITOR_NOTICE_MS]. */
@Composable
private fun EditorNotice(text: String, onDismiss: () -> Unit) {
    LaunchedEffect(text) {
        kotlinx.coroutines.delay(EDITOR_NOTICE_MS)
        onDismiss()
    }
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.padding(start = 14.dp)) {
            Text(
                text,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            )
            val closeLabel = stringResource(R.string.core_close)
            androidx.compose.material3.IconButton(onClick = onDismiss, modifier = Modifier.semantics { contentDescription = closeLabel }) {
                Text("✕", color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}


