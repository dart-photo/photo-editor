package app.lumen.editor.ui.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.editor.R
import androidx.compose.ui.graphics.drawscope.Stroke
import app.lumen.editor.engine.ai.LivePoseTracker
import app.lumen.editor.camera.PoseCoach
import app.lumen.editor.engine.FaceRender
import app.lumen.editor.camera.FaceFxDraw
import app.lumen.editor.camera.FaceFx
import app.lumen.editor.data.Presets
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.LocalDemoThumbs
import app.lumen.editor.ui.editor.RequestDemos
import app.lumen.editor.ui.editor.DemoTile
import app.lumen.editor.ui.editor.DemoThumbs
import app.lumen.editor.camera.CameraLooks
import app.lumen.editor.camera.CameraRatio
import app.lumen.editor.camera.FaceStickers
import app.lumen.editor.data.BuiltinPresets
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.engine.Effects
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.engine.ai.LiveFaceTracker
import app.lumen.editor.ui.common.formatPackSize
import app.lumen.editor.ui.editor.tools.builtinPresetNameRes
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.max
import app.lumen.editor.ui.theme.DarkColors
import app.lumen.editor.ui.theme.brandButtonColors

/**
 * Camera (10 §10.3): frames from CameraX go through the editor's develop shader, so the chosen look (preset, filter,
 * fun effect) and live skin smoothing / brightening show as you frame; face stickers from the downloadable pack follow
 * the faces live. The shutter (now or after a timer) takes a full-resolution photo that opens in the editor with
 * everything editable; the 4-shot booth bakes four photos and opens them as a collage.
 */
@Composable
fun CameraScreen(vm: CameraViewModel, onClose: () -> Unit, onCaptured: (String) -> Unit, onBooth: (String) -> Unit = {}) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        asked = true
    }
    // Ask once on entry; after a refusal the screen explains and offers to ask again or open Settings.
    LaunchedEffect(Unit) { if (!granted) request.launch(Manifest.permission.CAMERA) }

    // The camera is always drawn on black, so its controls use the dark scheme in both app themes (the light scheme's
    // olive text is unreadable on black).
    MaterialTheme(colorScheme = DarkColors) {
        CompositionLocalProvider(LocalContentColor provides DarkColors.onBackground) {
            Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                if (granted) {
                    CameraContent(vm, onClose, onCaptured, onBooth)
                } else if (asked) {
                    PermissionNeeded(
                        onAsk = { request.launch(Manifest.permission.CAMERA) },
                        onSettings = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        },
                        onClose = onClose,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionNeeded(onAsk: () -> Unit, onSettings: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.cam_permission_title), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.size(12.dp))
        Text(stringResource(R.string.cam_permission_body), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(20.dp))
        Button(colors = brandButtonColors(), onClick = onAsk) { Text(stringResource(R.string.cam_allow)) }
        TextButton(onClick = onSettings) { Text(stringResource(R.string.cam_settings)) }
        TextButton(onClick = onClose) { Text(stringResource(R.string.cam_close)) }
    }
}

private enum class CamTab(val label: Int) { Beauty(R.string.cam_tab_beauty), Preset(R.string.cam_tab_preset), Filter(R.string.cam_tab_filter), Fun(R.string.cam_tab_fun), Sticker(R.string.cam_tab_sticker) }

@Composable
private fun CameraContent(vm: CameraViewModel, onClose: () -> Unit, onCaptured: (String) -> Unit, onBooth: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val preview = remember { PreviewView(context).apply { setClearColor(0xFF000000.toInt()) } }
    val demoSource = remember { android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.demo_macaw) }
    val demoThumbs = remember(preview, demoSource) { DemoThumbs(preview, demoSource) }
    val look = vm.look
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var canFlip by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(CamTab.Preset) }
    // Last frame size (upright) and the faces found in it (landmark uv), for the live sticker overlay.
    var frameSize by remember { mutableStateOf(0 to 0) }
    var faces by remember { mutableStateOf<List<FloatArray>>(emptyList()) }
    val stickerOn by rememberUpdatedState(look.stickerId != null && vm.stickersInstalled)
    val faceFx by rememberUpdatedState(look.faceFx)
    val coachActive by rememberUpdatedState(vm.coach)
    val coachOn by rememberUpdatedState(vm.coach && vm.poseReady)
    val poseTracker = remember { vm.modelStore?.let { LivePoseTracker(context, it) } }
    // The tracked body (33 × (u, v, visibility) in frame uv) for the pose tips.
    var pose by remember { mutableStateOf<FloatArray?>(null) }
    var compMetrics by remember { mutableStateOf<app.lumen.editor.camera.CompositionAnalyzer.FrameMetrics?>(null) }
    var lastCompMs by remember { mutableStateOf(0L) }
    val tracker = remember { LiveFaceTracker(context) }

    val frameAspect = if (frameSize.second > 0) frameSize.first.toFloat() / frameSize.second else 0.75f
    val previewState = CameraLooks.previewState(look, frameAspect)
    LaunchedEffect(previewState) { preview.setState(previewState, showFullCanvas = false) }
    LaunchedEffect(look.smooth, look.bright) {
        val (smooth, bright) = CameraLooks.live(look)
        preview.setLiveBeauty(smooth, bright)
    }

    // (Re)bind when the camera side changes; frames are rotated upright by CameraX and drawn as the editor would.
    DisposableEffect(owner, look.front) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get().also { provider = it }
                val hasFront = p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                val hasBack = p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                canFlip = hasFront && hasBack
                // Only one camera (or none of the kind asked for): use the one there is.
                if (look.front && !hasFront && hasBack || !look.front && !hasBack && hasFront) {
                    vm.flip()
                    return@addListener
                }
                val selector = if (look.front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setOutputImageRotationEnabled(true)
                    .build()
                // A new bitmap per frame: the GL thread may still be uploading the previous one, so none is recycled here.
                analysis.setAnalyzer(analysisExecutor) { frame ->
                    frame.use {
                        val bmp = it.toBitmap()
                        val nowMs = it.imageInfo.timestamp / 1_000_000L
                        val tracked = if (stickerOn || faceFx != FaceFx.NONE || coachActive) trackFaces(tracker, bmp, nowMs) else emptyList()
                        // Em bé / Già đi: this frame's faces reshaped by the editor's face warp, before the frame is shown.
                        val prims = FaceFx.prims(faceFx, tracked, bmp.width.toFloat() / bmp.height)
                        preview.renderer.faceRender = if (prims.isEmpty()) null else FaceRender(1, 1, NO_MASK, NO_MASK, NO_MASK, prims)
                        preview.setImage(bmp)
                        if (frameSize != bmp.width to bmp.height) frameSize = bmp.width to bmp.height
                        faces = tracked
                        pose = if (coachOn) poseTracker?.let { t -> trackPose(t, bmp, nowMs) } else null
                        if (coachActive && (nowMs - lastCompMs >= 150L || compMetrics == null)) {
                            lastCompMs = nowMs
                            compMetrics = runCatching { app.lumen.editor.camera.CompositionAnalyzer.analyzeFrame(bmp) }.getOrNull()
                        } else if (!coachActive && compMetrics != null) {
                            compMetrics = null
                        }
                    }
                }
                val still = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                p.unbindAll()
                p.bindToLifecycle(owner, selector, analysis, still)
                capture = still
            } catch (e: Exception) {
                vm.showError(Strings.t(R.string.cam_no_camera, e.message ?: e.javaClass.simpleName))
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            provider?.unbindAll()
            capture = null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            // The tracker belongs to the analysis thread: close it there, after the last frame.
            analysisExecutor.execute { tracker.close(); poseTracker?.close() }
            analysisExecutor.shutdown()
        }
    }

    fun shoot() {
        val still = capture ?: return
        scope.launch {
            val shots = if (vm.booth) CameraViewModel.BOOTH_SHOTS - vm.boothShots.size else 1
            repeat(shots) {
                val wait = if (vm.booth && vm.timer == 0) 3 else vm.timer
                for (n in wait downTo 1) { vm.countdown = n; delay(1000) }
                vm.countdown = null
                val photo = takeUpright(context, still) ?: run { vm.showError(Strings.t(R.string.cam_capture_failed, "?")); return@launch }
                if (vm.booth) {
                    // Booth photos are baked now (colour, effect, beauty, ratio, mirror) by the same GL view.
                    val baked = runCatching { preview.render(photo, BOOTH_SIDE) }.getOrNull()
                    photo.recycle()
                    val mutable = baked?.let { if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true).also { _ -> it.recycle() } }
                    if (mutable != null) vm.onBoothShot(mutable, onBooth)
                    while (vm.saving) delay(50)
                } else {
                    vm.onCaptured(photo, onCaptured)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("‹ " + stringResource(R.string.cam_close), color = Color.White) }
            Spacer(Modifier.weight(1f))
            TopChip(stringResource(R.string.cam_coach), selected = vm.coach, onClick = vm::toggleCoach)
            TopChip(ratioLabel(look.ratio)) { vm.nextRatio() }
            TopChip(if (vm.timer == 0) "⏱ " + stringResource(R.string.cam_timer_off) else "⏱ ${vm.timer}s") { vm.nextTimer() }
            TopChip(stringResource(R.string.cam_booth), selected = vm.booth) { vm.toggleBooth() }
            if (canFlip) TopChip("⟲") { vm.flip() }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
            if (vm.coach) CompositionOverlay(vm, if (coachOn) pose else null, faces, compMetrics, frameSize, previewState.crop, Modifier.fillMaxSize())
            if (look.faceFx != FaceFx.NONE && faces.isNotEmpty()) FaceFxOverlay(look.faceFx, faces, frameSize, previewState.crop, Modifier.fillMaxSize())
            if (look.stickerId != null && faces.isNotEmpty()) StickerOverlay(vm, look.stickerId, faces, frameSize, previewState.crop, Modifier.fillMaxSize())
            vm.countdown?.let { Text("$it", color = Color.White, fontSize = 96.sp, style = MaterialTheme.typography.displayLarge) }
            if (vm.booth) Text(
                stringResource(R.string.cam_booth_progress, vm.boothShots.size, CameraViewModel.BOOTH_SHOTS),
                color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
            if (vm.saving) CircularProgressIndicator()
        }
        vm.error?.let {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::clearError) { Text("✕", color = Color.White) }
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 8.dp)) {
            items(CamTab.entries) { t ->
                TextButton(onClick = { tab = t }) {
                    Text(stringResource(t.label), color = if (t == tab) Color.White else Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalDemoThumbs provides demoThumbs) {
        Box(Modifier.fillMaxWidth().height(when (tab) { CamTab.Fun -> 196.dp; CamTab.Preset, CamTab.Filter -> 160.dp; else -> 112.dp })) {
            when (tab) {
                CamTab.Beauty -> Column {
                    BeautySlider(stringResource(R.string.cam_smooth), look.smooth, vm::setSmooth)
                    BeautySlider(stringResource(R.string.cam_bright), look.bright, vm::setBright)
                }
                // Each choice shows the sample parrot photo with it applied, as in the editor.
                // Built-in presets, then the user's own ("Của tôi"); a strength slider for the chosen one.
                CamTab.Preset -> Column {
                    DemoRow(
                        listOf<Pair<String?, EditState>>(null to EditState()) + (BuiltinPresets.ALL + vm.myPresets).map { it.id to Presets.apply(it.copy(face = null), EditState()) },
                        "cam_preset:", look.presetId, vm::setPreset,
                    ) { id ->
                        when {
                            id == null -> stringResource(R.string.cam_none)
                            id.startsWith(Presets.BUILTIN_PREFIX) -> stringResource(builtinPresetNameRes(id))
                            else -> vm.myPresets.firstOrNull { it.id == id }?.name.orEmpty()
                        }
                    }
                    if (look.presetId != null) BeautySlider(stringResource(R.string.cam_strength), look.presetStrength, vm::setPresetStrength)
                }
                // Built-in looks, then the user's imported filters; a strength slider for the chosen one.
                CamTab.Filter -> Column {
                    DemoRow(
                        (Looks.all.map { it.id } + vm.userLuts.map { it.id }).map { it to EditState(filter = FilterState(it, 1f)) }, "look:", look.filterId, { vm.setFilter(it ?: "none") },
                    ) { id -> vm.userLuts.firstOrNull { it.id == id }?.name ?: stringResource(Looks.byId(id!!).nameRes) }
                    if (look.filterId != "none") BeautySlider(stringResource(R.string.cam_strength), look.filterStrength, vm::setFilterStrength)
                }
                CamTab.Fun -> Column {
                    // Em bé / Già đi: a face effect on top of any colour effect.
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp)) {
                        items(FaceFx.ALL) { fx ->
                            FilterChip(
                                selected = look.faceFx == fx, onClick = { vm.setFaceFx(fx) },
                                label = { Text(stringResource(when (fx) { FaceFx.BABY -> R.string.cam_fx_baby; FaceFx.OLD -> R.string.cam_fx_old; else -> R.string.cam_fx_face_none }), color = if (look.faceFx == fx) Color.Black else Color.White) },
                            )
                        }
                    }
                    DemoRow(
                        Effects.all.map { it.id to EditState(effect = EffectState(it.id)) }, "fx:", look.effectId, { vm.setEffect(it ?: "none") },
                    ) { id -> stringResource(Effects.byId(id!!).nameRes) }
                    Effects.byId(look.effectId).amountLabelRes?.let { label -> BeautySlider(stringResource(label), look.effectAmount, vm::setEffectAmount) }
                }
                CamTab.Sticker -> StickerTab(vm, look.stickerId)
            }
        }
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            val shutterLabel = stringResource(R.string.cam_shutter)
            Box(
                Modifier.size(72.dp).border(4.dp, Color.White, CircleShape).padding(6.dp)
                    .background(if (vm.booth) Color(0xFFFF6E9C) else Color.White, CircleShape)
                    .semantics { role = Role.Button; contentDescription = shutterLabel }
                    .clickable(enabled = capture != null && !vm.saving && vm.countdown == null) { shoot() },
            )
        }
    }
}

private const val BOOTH_SIDE = 1600
private const val TRACK_SIDE = 320

/** Faces in [frame] on a ≤ 320 px copy (landmarks are uv, so the size does not change them). */
private fun trackFaces(tracker: LiveFaceTracker, frame: Bitmap, timestampMs: Long): List<FloatArray> = runCatching {
    val s = TRACK_SIDE.toFloat() / max(frame.width, frame.height)
    val small = if (s < 1f) Bitmap.createScaledBitmap(frame, max(1, (frame.width * s).toInt()), max(1, (frame.height * s).toInt()), true) else frame
    try { tracker.detect(small, timestampMs) } finally { if (small !== frame) small.recycle() }
}.getOrDefault(emptyList())

/** Full-resolution photo, turned upright (no EXIF in drafts), or null when the capture failed. */
private suspend fun takeUpright(context: android.content.Context, still: ImageCapture): Bitmap? = suspendCancellableCoroutine { cont ->
    still.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            val out = try { upright(image.toBitmap(), image.imageInfo.rotationDegrees) } catch (e: Exception) { null } finally { image.close() }
            cont.resume(out)
        }

        override fun onError(exception: ImageCaptureException) = cont.resume(null)
    })
}

private fun upright(bitmap: Bitmap, degrees: Int): Bitmap {
    if (degrees % 360 == 0) return bitmap
    val m = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true).also { if (it !== bitmap) bitmap.recycle() }
}

@Composable
private fun ratioLabel(r: CameraRatio): String = when (r) {
    CameraRatio.Classic -> "3:4"
    CameraRatio.Square -> "1:1"
    CameraRatio.Tall -> "9:16"
    CameraRatio.Full -> stringResource(R.string.cam_ratio_full)
}

@Composable
private fun TopChip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(label, color = if (selected) Color(0xFFFF6E9C) else Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** Choices as sample-photo tiles (the bundled parrot with each one applied), white names on the dark camera screen. */
@Composable
private fun DemoRow(items: List<Pair<String?, EditState>>, prefix: String, selected: String?, onPick: (String?) -> Unit, label: @Composable (String?) -> String) {
    RequestDemos(items.map { (id, st) -> prefix + (id ?: "-") to st })
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        items(items, key = { it.first ?: "-" }) { (id, _) ->
            DemoTile(prefix + (id ?: "-"), label(id), selected == id, onClick = { onPick(id) }, labelColor = Color.White)
        }
    }
}

@Composable
private fun BeautySlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(96.dp))
        Slider(value = value, onValueChange = onChange, modifier = Modifier.weight(1f))
        Text("${(value * 100).toInt()}", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(36.dp).padding(start = 8.dp))
    }
}

/** Sticker tab: download the pack once, then pick a sticker (thumbnails) or none. */
@Composable
private fun StickerTab(vm: CameraViewModel, selected: String?) {
    val manifest = vm.stickerManifest
    if (manifest == null) {
        val progress by (vm.downloadProgress ?: kotlinx.coroutines.flow.MutableStateFlow(emptyMap())).collectAsState()
        val p = progress[ModelPacks.STICKERS.id]
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.pack_for_stickers), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.size(8.dp))
            if (p != null) {
                LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                OutlinedButton(onClick = vm::downloadStickers) {
                    Text(stringResource(R.string.cam_sticker_download, formatPackSize(ModelPacks.STICKERS.bytes)), color = Color.White)
                }
            }
        }
        return
    }
    val language = LocalConfiguration.current.locales[0].language
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        item(key = "none") {
            StickerCell(stringResource(R.string.cam_none), null, selected == null) { vm.setSticker(null) }
        }
        items(manifest.stickers, key = { it.id }) { s ->
            StickerCell(s.displayName(language), vm.stickerBitmap(s.thumb), selected == s.id) { vm.setSticker(s.id) }
        }
    }
}

@Composable
private fun StickerCell(name: String, thumb: Bitmap?, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp).semantics { role = Role.Button }.clickable(onClick = onClick)) {
        Box(
            Modifier.size(60.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .border(if (selected) 2.dp else 0.dp, if (selected) Color(0xFFFF6E9C) else Color.Transparent, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(50.dp))
            else Text("∅", color = Color.White)
        }
        Text(name, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center)
    }
}

private val NO_MASK = ByteArray(4)

/** The body on a ≤ 320 px copy (landmarks are uv, so the size does not change them), or null. */
private fun trackPose(tracker: LivePoseTracker, frame: Bitmap, timestampMs: Long): FloatArray? = runCatching {
    val s = TRACK_SIDE.toFloat() / max(frame.width, frame.height)
    val small = if (s < 1f) Bitmap.createScaledBitmap(frame, max(1, (frame.width * s).toInt()), max(1, (frame.height * s).toInt()), true) else frame
    try { tracker.detect(small, timestampMs) } finally { if (small !== frame) small.recycle() }
}.getOrNull()

private val BONES = listOf(11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28)

/**
 * "Gợi ý dáng": rule-of-thirds grid, the tracked body, and the first tips of [PoseCoach] (green when the framing is
 * good); asks for the pose model first when it is not on the device.
 */
@Composable
private fun CoachOverlay(vm: CameraViewModel, pose: FloatArray?, frame: Pair<Int, Int>, crop: app.lumen.editor.model.CropState, modifier: Modifier) {
    val (fw, fh) = frame
    if (fw <= 0 || fh <= 0) return
    // Points in output uv (after the ratio crop and the mirror), which is what the tips are about.
    val out = pose?.let { p ->
        FloatArray(p.size).also { o ->
            for (i in 0 until app.lumen.editor.engine.ai.Pose.COUNT) {
                val (x, y) = Geometry.sourceToOutput(p[i * 3], p[i * 3 + 1], fw, fh, crop)
                o[i * 3] = x; o[i * 3 + 1] = y; o[i * 3 + 2] = p[i * 3 + 2]
            }
        }
    }
    val advice = PoseCoach.advise(out?.let { app.lumen.editor.engine.ai.Pose(it) })
    val good = Color(0xFF4CD964)
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val (outW, outH) = Geometry.outputSize(fw, fh, crop)
            val box = Geometry.fit(size.width, size.height, outW.toFloat() / outH)
            val line = Color.White.copy(alpha = 0.35f)
            for (k in 1..2) {
                val x = box.left + box.width * k / 3f
                val y = box.top + box.height * k / 3f
                drawLine(line, androidx.compose.ui.geometry.Offset(x, box.top), androidx.compose.ui.geometry.Offset(x, box.top + box.height), 1.dp.toPx())
                drawLine(line, androidx.compose.ui.geometry.Offset(box.left, y), androidx.compose.ui.geometry.Offset(box.left + box.width, y), 1.dp.toPx())
            }
            if (out != null) {
                fun pt(i: Int) = androidx.compose.ui.geometry.Offset(box.left + out[i * 3] * box.width, box.top + out[i * 3 + 1] * box.height)
                val bone = (if (advice.ready) good else Color(0xFF7FD8FF)).copy(alpha = 0.8f)
                for ((a, b) in BONES) if (out[a * 3 + 2] > 0.5f && out[b * 3 + 2] > 0.5f) drawLine(bone, pt(a), pt(b), 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            if (advice.ready) drawRect(good, androidx.compose.ui.geometry.Offset(box.left, box.top), androidx.compose.ui.geometry.Size(box.width, box.height), style = Stroke(4.dp.toPx()))
        }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 8.dp, start = 16.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!vm.poseReady) {
                Text(stringResource(R.string.cam_coach_need_model), color = Color.White, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
                val progress by (vm.downloadProgress ?: return@Column).collectAsState()
                val p = progress[ModelPacks.POSE.id]
                if (p != null) LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.width(200.dp).padding(top = 6.dp))
                else Button(colors = brandButtonColors(), onClick = vm::downloadPose, modifier = Modifier.padding(top = 6.dp)) { Text(stringResource(R.string.cam_coach_download, formatPackSize(ModelPacks.POSE.bytes))) }
                return@Column
            }
            val lines = if (advice.ready) listOf(stringResource(R.string.cam_coach_ready)) else advice.tips.map { stringResource(coachTip(it)) }
            for (t in lines) {
                Text(t, color = Color.White, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 4.dp).background((if (advice.ready) good else Color.Black).copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}

private fun coachTip(t: PoseCoach.Tip) = when (t) {
    PoseCoach.Tip.NoPerson -> R.string.cam_coach_no_person
    PoseCoach.Tip.TooSmall -> R.string.cam_coach_too_small
    PoseCoach.Tip.NoHeadroom -> R.string.cam_coach_headroom
    PoseCoach.Tip.CutAtKnees -> R.string.cam_coach_knees
    PoseCoach.Tip.FeetCut -> R.string.cam_coach_feet
    PoseCoach.Tip.CutAtWaist -> R.string.cam_coach_waist
    PoseCoach.Tip.TooMuchHeadroom -> R.string.cam_coach_too_much_headroom
    PoseCoach.Tip.Tilted -> R.string.cam_coach_tilted
    PoseCoach.Tip.LowerCamera -> R.string.cam_coach_lower
    PoseCoach.Tip.EyesLow -> R.string.cam_coach_eyes
    PoseCoach.Tip.OffCentre -> R.string.cam_coach_centre
    PoseCoach.Tip.TurnBody -> R.string.cam_coach_turn
}


/** Em bé / Già đi marks (wrinkles, age spots, rosy cheeks) on every tracked face, mapped like [StickerOverlay]. */
@Composable
private fun FaceFxOverlay(fx: String, faces: List<FloatArray>, frame: Pair<Int, Int>, crop: app.lumen.editor.model.CropState, modifier: Modifier) {
    val (fw, fh) = frame
    if (fw <= 0 || fh <= 0) return
    Canvas(modifier) {
        val (outW, outH) = Geometry.outputSize(fw, fh, crop)
        val box = Geometry.fit(size.width, size.height, outW.toFloat() / outH)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save()
            n.clipRect(box.left, box.top, box.left + box.width, box.top + box.height)
            for (pts in faces) {
                FaceFxDraw.draw(n, FaceFx.marks(fx, pts, fw, fh), box.width / outW) { x, y ->
                    val (ox, oy) = Geometry.sourceToOutput(x / fw, y / fh, fw, fh, crop)
                    (box.left + ox * box.width) to (box.top + oy * box.height)
                }
            }
            n.restore()
        }
    }
}

/**
 * The chosen sticker on every tracked face, drawn over the GL preview: the same placement as the captured draft
 * (FaceStickers.place), mapped through the ratio crop and the front camera's mirror.
 */
@Composable
private fun StickerOverlay(vm: CameraViewModel, stickerId: String, faces: List<FloatArray>, frame: Pair<Int, Int>, crop: app.lumen.editor.model.CropState, modifier: Modifier) {
    val sticker = vm.stickerManifest?.stickers?.firstOrNull { it.id == stickerId } ?: return
    val (fw, fh) = frame
    if (fw <= 0 || fh <= 0) return
    Canvas(modifier) {
        val (outW, outH) = Geometry.outputSize(fw, fh, crop)
        val box = Geometry.fit(size.width, size.height, outW.toFloat() / outH)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save()
            n.clipRect(box.left, box.top, box.left + box.width, box.top + box.height)
            for (pts in faces) for (part in sticker.parts) {
                val bmp = vm.stickerBitmap(part.file) ?: continue
                val p = FaceStickers.place(part, pts, fw, fh)
                val (ox, oy) = Geometry.sourceToOutput(p.cx, p.cy, fw, fh, crop)
                val w = p.width * fw / outW * box.width
                val h = w * bmp.height / bmp.width
                n.save()
                n.translate(box.left + ox * box.width, box.top + oy * box.height)
                n.rotate(if (crop.flipH) -p.rotation else p.rotation)
                if (crop.flipH) n.scale(-1f, 1f)
                n.drawBitmap(bmp, null, RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                n.restore()
            }
            n.restore()
        }
    }
}
