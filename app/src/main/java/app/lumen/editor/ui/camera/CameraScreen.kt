package app.lumen.editor.ui.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.editor.R
import app.lumen.editor.camera.CameraLooks
import app.lumen.editor.data.BuiltinPresets
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.ui.editor.tools.builtinPresetNameRes
import app.lumen.editor.ui.i18n.Strings
import java.util.concurrent.Executors

/**
 * Camera (10 §10.3): frames from CameraX go through the editor's develop shader, so the chosen look (a built-in preset)
 * and live skin smoothing / brightening show as you frame. The shutter takes a full-resolution photo, which opens in the
 * editor with the same look as editable values.
 */
@Composable
fun CameraScreen(vm: CameraViewModel, onClose: () -> Unit, onCaptured: (String) -> Unit) {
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

    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        if (granted) {
            CameraContent(vm, onClose, onCaptured)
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

@Composable
private fun PermissionNeeded(onAsk: () -> Unit, onSettings: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.cam_permission_title), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.size(12.dp))
        Text(stringResource(R.string.cam_permission_body), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(20.dp))
        Button(onClick = onAsk) { Text(stringResource(R.string.cam_allow)) }
        TextButton(onClick = onSettings) { Text(stringResource(R.string.cam_settings)) }
        TextButton(onClick = onClose) { Text(stringResource(R.string.cam_close)) }
    }
}

@Composable
private fun CameraContent(vm: CameraViewModel, onClose: () -> Unit, onCaptured: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember { PreviewView(context).apply { setClearColor(0xFF000000.toInt()) } }
    val look = vm.look
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var canFlip by remember { mutableStateOf(false) }

    LaunchedEffect(look) {
        preview.setState(CameraLooks.previewState(look), showFullCanvas = false)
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
                analysis.setAnalyzer(analysisExecutor) { frame -> frame.use { preview.setImage(it.toBitmap()) } }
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
    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("‹ " + stringResource(R.string.cam_close), color = Color.White) }
            Spacer(Modifier.weight(1f))
            if (canFlip) TextButton(onClick = vm::flip) { Text(stringResource(R.string.cam_flip), color = Color.White) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
            if (vm.saving) CircularProgressIndicator()
        }
        vm.error?.let {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = vm::clearError) { Text("✕", color = Color.White) }
            }
        }
        LookRow(look.presetId, vm::setPreset)
        BeautySlider(stringResource(R.string.cam_smooth), look.smooth, vm::setSmooth)
        BeautySlider(stringResource(R.string.cam_bright), look.bright, vm::setBright)
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            val shutterLabel = stringResource(R.string.cam_shutter)
            Box(
                Modifier.size(72.dp).border(4.dp, Color.White, CircleShape).padding(6.dp).background(Color.White, CircleShape)
                    .semantics { role = Role.Button; contentDescription = shutterLabel }
                    .clickable(enabled = capture != null && !vm.saving) {
                        val still = capture ?: return@clickable
                        takePhoto(context, still, vm, onCaptured)
                    },
            )
        }
    }
}

private fun takePhoto(context: android.content.Context, still: ImageCapture, vm: CameraViewModel, onCaptured: (String) -> Unit) {
    still.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            val upright = try {
                upright(image.toBitmap(), image.imageInfo.rotationDegrees)
            } catch (e: Exception) {
                vm.showError(Strings.t(R.string.cam_capture_failed, e.message ?: e.javaClass.simpleName))
                null
            } finally {
                image.close()
            }
            upright?.let { vm.onCaptured(it, onCaptured) }
        }

        override fun onError(exception: ImageCaptureException) {
            vm.showError(Strings.t(R.string.cam_capture_failed, exception.message ?: exception.javaClass.simpleName))
        }
    })
}

/** The sensor image turned upright (the draft stores pixels as seen, with no EXIF orientation). */
private fun upright(bitmap: Bitmap, degrees: Int): Bitmap {
    if (degrees % 360 == 0) return bitmap
    val m = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true).also { if (it !== bitmap) bitmap.recycle() }
}

@Composable
private fun LookRow(selected: String?, onPick: (String?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        item(key = "none") {
            FilterChip(selected = selected == null, onClick = { onPick(null) }, label = { Text(stringResource(R.string.cam_none)) })
        }
        items(BuiltinPresets.ALL, key = { it.id }) { p ->
            FilterChip(selected = selected == p.id, onClick = { onPick(p.id) }, label = { Text(stringResource(builtinPresetNameRes(p.id))) })
        }
    }
}

@Composable
private fun BeautySlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(84.dp))
        Slider(value = value, onValueChange = onChange, modifier = Modifier.weight(1f))
        Text("${(value * 100).toInt()}", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(36.dp).padding(start = 8.dp))
    }
}
