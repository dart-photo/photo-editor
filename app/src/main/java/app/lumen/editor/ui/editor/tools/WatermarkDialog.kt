package app.lumen.editor.ui.editor.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import app.lumen.editor.ui.i18n.Strings
import app.lumen.editor.ui.common.rememberPhotoPicker
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.WatermarkStore
import app.lumen.editor.engine.WatermarkMath
import app.lumen.editor.model.Watermark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val CORNER_NAMES = listOf(
    "tl" to R.string.tb_wm_corner_tl, "tr" to R.string.tb_wm_corner_tr, "bl" to R.string.tb_wm_corner_bl,
    "br" to R.string.tb_wm_corner_br, "center" to R.string.tb_wm_corner_center,
)

private val WM_COLORS = listOf(0xFFFFFFFFL, 0xFF000000L, 0xFFFDD835L, 0xFFE53935L, 0xFF1E88E5L)

/** Longest logo side kept in the store: a watermark is small, and batch edit decodes it once per run. */
private const val LOGO_MAX_SIDE = 512

/** Copies a picked logo into the store as a PNG (alpha kept), at most [LOGO_MAX_SIDE] px. Off the main thread. */
private fun importLogo(context: Context, uri: Uri, store: WatermarkStore): File? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= LOGO_MAX_SIDE) sample *= 2
    val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    val k = minOf(1f, LOGO_MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height))
    val small = if (k < 1f) Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * k).toInt()), maxOf(1, (bmp.height * k).toInt()), true) else bmp
    val file = store.newLogoFile()
    file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
    file
}.getOrNull()

/** "Tạo watermark" (13 D5): text, optional logo, corner, opacity, size and colour; saved to [store]. */
@Composable
fun WatermarkDialog(store: WatermarkStore, onDismiss: () -> Unit, onSaved: (Watermark) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var logo by remember { mutableStateOf<File?>(null) }
    var corner by remember { mutableStateOf("br") }
    var opacity by remember { mutableFloatStateOf(0.8f) }
    var size by remember { mutableFloatStateOf(0.25f) }
    var color by remember { mutableLongStateOf(0xFFFFFFFFL) }
    val picker = rememberPhotoPicker { uris ->
        val uri = uris.firstOrNull()
        // Copied into the watermark folder right away (the URI is a temporary grant); a failure keeps the previous logo.
        if (uri != null) scope.launch {
            val file = withContext(Dispatchers.IO) { importLogo(context, uri, store) }
            if (file != null) logo = file
            else Toast.makeText(context, Strings.t(R.string.photo_source_unreadable), Toast.LENGTH_LONG).show()
        }
    }
    val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, logo) {
        value = withContext(Dispatchers.IO) { logo?.let { f -> runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() } }
    }
    fun cancel() {
        // A logo picked but not saved would be left orphaned in the folder.
        logo?.let { f -> scope.launch(Dispatchers.IO) { f.delete() } }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = ::cancel,
        title = { Text(stringResource(R.string.tb_wm_new)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = text, onValueChange = { text = it.take(80) }, label = { Text(stringResource(R.string.tb_wm_text)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picker.launch() }) {
                        Text(stringResource(R.string.tb_wm_logo))
                    }
                    thumb?.let { Image(it, contentDescription = stringResource(R.string.tb_wm_logo), contentScale = ContentScale.Fit, modifier = Modifier.size(40.dp)) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CORNER_NAMES.forEach { (id, name) -> FilterChip(selected = corner == id, onClick = { corner = id }, label = { Text(stringResource(name)) }) }
                }
                Text(stringResource(R.string.tb_opacity), style = MaterialTheme.typography.bodySmall)
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
                Text(stringResource(R.string.tb_size), style = MaterialTheme.typography.bodySmall)
                Slider(value = size, onValueChange = { size = it }, valueRange = 0.05f..0.6f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WM_COLORS.forEach { c ->
                        Row(
                            Modifier.size(30.dp).background(Color(c), CircleShape)
                                .border(if (color == c) 3.dp else 1.dp, if (color == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                .clickable { color = c },
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank() || logo != null, onClick = {
                val w = WatermarkMath.clamp(Watermark(id = UUID.randomUUID().toString(), text = text.trim(), logo = logo?.name, corner = corner, opacity = opacity, size = size, color = color))
                scope.launch {
                    withContext(Dispatchers.IO) { store.save(w) }
                    onSaved(w)
                }
            }) { Text(stringResource(R.string.tb_wm_save)) }
        },
        dismissButton = { TextButton(onClick = ::cancel) { Text(stringResource(R.string.tb_cancel)) } },
    )
}
