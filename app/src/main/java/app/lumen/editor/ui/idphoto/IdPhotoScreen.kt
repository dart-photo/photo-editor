package app.lumen.editor.ui.idphoto

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lumen.editor.R
import app.lumen.editor.engine.IdPhotoSpecs
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.ui.common.ModelPackDialog
import app.lumen.editor.ui.theme.brandButtonColors

/** Spec chip labels, by spec id. */
@StringRes
private fun specLabel(id: String): Int = when (id) {
    "vn_2x3" -> R.string.id_spec_vn_2x3
    "vn_3x4" -> R.string.id_spec_vn_3x4
    "vn_4x6" -> R.string.id_spec_vn_4x6
    "vn_passport" -> R.string.id_spec_vn_passport
    "us_2x2" -> R.string.id_spec_us_2x2
    "schengen" -> R.string.id_spec_schengen
    "cn_visa" -> R.string.id_spec_cn_visa
    "jp_visa" -> R.string.id_spec_jp_visa
    else -> R.string.id_spec_custom
}

/** (pass text, warning text) per check id. */
private fun checkText(id: String): Pair<Int, Int> = when (id) {
    "single" -> R.string.id_check_single_ok to R.string.id_check_single_warn
    "frontal" -> R.string.id_check_frontal_ok to R.string.id_check_frontal_warn
    "level" -> R.string.id_check_level_ok to R.string.id_check_level_warn
    "eyes" -> R.string.id_check_eyes_ok to R.string.id_check_eyes_warn
    "light" -> R.string.id_check_light_ok to R.string.id_check_light_warn
    else -> R.string.id_check_inside_ok to R.string.id_check_inside_warn
}

/** Background swatches: the usual white / blue / red / grey first, then a few other plain colours. */
private val BACKGROUNDS = listOf(
    IdPhotoSpecs.WHITE, IdPhotoSpecs.BLUE, IdPhotoSpecs.RED, IdPhotoSpecs.GREY,
    0xFF9CC9EE.toInt(), 0xFF5DADE2.toInt(), 0xFFF3EBDD.toInt(), 0xFF6E6E6E.toInt(),
)

@Composable
fun IdPhotoScreen(vm: IdPhotoViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    // Hidden GL view for the beauty render, like batch edit; a real (if tiny) size is needed for the surface to exist.
    val previewView = remember { PreviewView(context) }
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
    LaunchedEffect(vm.beauty, vm.male, vm.status) { vm.applyBeauty(previewView) }
    vm.message?.let { msg ->
        LaunchedEffect(msg) {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            vm.clearMessage()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text(stringResource(R.string.id_back)) }
            Text(stringResource(R.string.id_title), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
            AndroidView(factory = { previewView }, modifier = Modifier.size(1.dp))
        }
        when (vm.status) {
            "loading" -> Row(Modifier.padding(vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Text(stringResource(R.string.id_working), modifier = Modifier.padding(start = 12.dp))
            }
            "noface" -> Text(stringResource(R.string.id_no_face), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 24.dp))
            "failed" -> Text(stringResource(R.string.id_failed_short), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 24.dp))
            else -> IdPhotoBody(vm)
        }
    }

    vm.missingPack?.let { pack ->
        val progress = vm.downloads?.progress?.collectAsState()?.value?.get(pack.id)
        ModelPackDialog(pack, progress = progress, onDownload = vm::downloadPack, onCancel = vm::cancelPackDownload, onDismiss = vm::declinePack)
    }
}

@Composable
private fun IdPhotoBody(vm: IdPhotoViewModel) {
    val context = LocalContext.current
    val spec = vm.spec
    Column(Modifier.verticalScroll(rememberScrollState())) {
        val photo = vm.result
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            if (photo != null) {
                app.lumen.editor.ui.common.ZoomFrame(
                    spec.widthMm / spec.heightMm,
                    Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    buttons = false,
                    frameModifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Image(photo.asImageBitmap(), contentDescription = stringResource(R.string.id_preview_desc), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
            }
        }
        Text(stringResource(R.string.id_size_info, mm(spec.widthMm), mm(spec.heightMm), spec.widthPx, spec.heightPx, spec.dpi), style = MaterialTheme.typography.bodySmall)
        for (c in vm.checks) {
            val (ok, warn) = checkText(c.id)
            Text(
                (if (c.ok) "✓ " else "⚠ ") + stringResource(if (c.ok) ok else warn),
                color = if (c.ok) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Text(stringResource(R.string.id_spec), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (IdPhotoSpecs.ALL.map { it.id } + IdPhotoSpecs.CUSTOM).forEach { id ->
                FilterChip(selected = vm.specId == id, onClick = { vm.chooseSpec(id) }, label = { Text(stringResource(specLabel(id))) })
            }
        }
        if (vm.specId == IdPhotoSpecs.CUSTOM) {
            var w by remember { mutableStateOf(mm(vm.customW)) }
            var h by remember { mutableStateOf(mm(vm.customH)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    w, { w = it; vm.setCustom(it.replace(',', '.').toFloatOrNull(), null) },
                    label = { Text(stringResource(R.string.id_custom_w)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    h, { h = it; vm.setCustom(null, it.replace(',', '.').toFloatOrNull()) },
                    label = { Text(stringResource(R.string.id_custom_h)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
                )
            }
        }

        Text(stringResource(R.string.id_background), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BACKGROUNDS.forEachIndexed { i, argb ->
                val label = stringResource(R.string.id_background_n, i + 1)
                Box(
                    Modifier
                        .size(36.dp)
                        .background(Color(argb), CircleShape)
                        .border(if (vm.background == argb) 3.dp else 1.dp, if (vm.background == argb) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                        .semantics { contentDescription = label; selected = vm.background == argb }
                        .clickable(role = Role.Button) { vm.chooseBackground(argb) },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.id_beauty), modifier = Modifier.weight(1f))
            Switch(checked = vm.beauty, onCheckedChange = { vm.toggleBeauty() })
        }
        if (vm.beauty) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.id_male), modifier = Modifier.weight(1f))
                Switch(checked = vm.male, onCheckedChange = { vm.toggleMale() })
            }
        }

        Text(stringResource(R.string.id_size_adjust), modifier = Modifier.padding(top = 8.dp))
        Slider(value = vm.sizeAdjust, onValueChange = vm::setSize, valueRange = -0.2f..0.2f, modifier = Modifier.systemGestureExclusion())
        Text(stringResource(R.string.id_height_adjust))
        Slider(value = vm.heightAdjust, onValueChange = vm::setHeight, valueRange = -0.1f..0.1f, modifier = Modifier.systemGestureExclusion())

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button(colors = brandButtonColors(), enabled = !vm.saving && photo != null, onClick = { vm.savePhoto(context) }) { Text(stringResource(R.string.id_save_photo)) }
            OutlinedButton(enabled = !vm.saving && photo != null && vm.sheetCopies > 0, onClick = { vm.saveSheet(context) }) {
                Text(pluralStringResource(R.plurals.id_save_sheet, vm.sheetCopies, vm.sheetCopies))
            }
        }
        Text(stringResource(R.string.id_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), modifier = Modifier.padding(top = 8.dp))
    }
}

/** "35", "50.8" — mm without a trailing ".0". */
private fun mm(v: Float): String = if (v % 1f == 0f) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
