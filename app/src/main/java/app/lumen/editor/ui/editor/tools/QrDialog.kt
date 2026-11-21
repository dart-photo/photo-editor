package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.engine.QrEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Dark codes on light backgrounds only: many readers cannot scan an inverted code.
private val QR_FG = listOf(0xFF000000L, 0xFF1A237EL, 0xFFB71C1CL, 0xFF1B5E20L, 0xFF4A148CL, 0xFF4E342EL)
private val QR_BG = listOf(0xFFFFFFFFL, 0xFFFFF8E1L, 0xFFFCE4ECL, 0xFFE3F2FDL, 0x00FFFFFFL)

/** About 1000 px wide with whole-pixel modules, so the code stays sharp when the layer is scaled. */
private const val TARGET_SIDE = 1000

/** The code as a bitmap with a 4-module quiet zone; null when [text] does not fit version 10-M. */
fun qrBitmap(text: String, fg: Long, bg: Long): Bitmap? {
    val qr = QrEncoder.encode(text) ?: return null
    val module = maxOf(4, TARGET_SIDE / (qr.size + 8))
    val px = QrEncoder.toPixels(qr, module, 4, fg.toInt(), bg.toInt())
    val side = QrEncoder.pixelSide(qr, module, 4)
    return Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888)
}

/** "Mã QR" (13 D6): text or link, colours, live preview; [onInsert] gets the finished bitmap. */
@Composable
fun QrDialog(onDismiss: () -> Unit, onInsert: (Bitmap) -> Unit) {
    var text by remember { mutableStateOf("") }
    var fg by remember { mutableLongStateOf(QR_FG.first()) }
    var bg by remember { mutableLongStateOf(QR_BG.first()) }
    val bytes = text.toByteArray(Charsets.UTF_8).size
    val tooLong = QrEncoder.versionFor(bytes) == null
    // Encoding is pure but runs eight mask passes; keep it off the main thread.
    val preview by produceState<Bitmap?>(null, text, fg, bg) {
        value = if (text.isEmpty()) null else withContext(Dispatchers.Default) { qrBitmap(text, fg, bg) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tb_qr)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text(stringResource(R.string.tb_qr_text)) },
                    isError = tooLong, modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        Text(if (tooLong) stringResource(R.string.tb_qr_too_long, QrEncoder.capacity(QrEncoder.MAX_VERSION)) else stringResource(R.string.tb_qr_bytes, bytes, QrEncoder.capacity(QrEncoder.MAX_VERSION)))
                    },
                )
                Swatch(stringResource(R.string.tb_qr_fg), QR_FG, fg) { fg = it }
                Swatch(stringResource(R.string.tb_qr_bg), QR_BG, bg) { bg = it }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    preview?.let {
                        Image(it.asImageBitmap(), contentDescription = stringResource(R.string.tb_qr), filterQuality = FilterQuality.None, modifier = Modifier.size(180.dp).background(Color(0xFFBDBDBD)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotEmpty() && !tooLong && preview != null, onClick = { preview?.let(onInsert) }) { Text(stringResource(R.string.tb_qr_insert)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tb_cancel)) } },
    )
}

@Composable
private fun Swatch(label: String, colors: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        colors.forEach { c ->
            Box(
                Modifier.size(30.dp).background(if (c ushr 24 == 0L) Color.LightGray else Color(c), CircleShape)
                    .border(if (selected == c) 3.dp else 1.dp, if (selected == c) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            ) {
                // Transparent background: a white dot on grey marks "no colour".
                if (c ushr 24 == 0L) Box(Modifier.size(14.dp).align(Alignment.Center).background(Color.White, CircleShape))
            }
        }
    }
}
