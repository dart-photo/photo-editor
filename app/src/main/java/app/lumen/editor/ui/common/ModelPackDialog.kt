package app.lumen.editor.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.ModelDownloader
import app.lumen.editor.data.ModelPack
import java.util.Locale
import app.lumen.editor.ui.theme.brandButtonColors

@StringRes
fun packNameRes(id: String): Int = when (id) {
    "portrait" -> R.string.pack_name_portrait
    "depth" -> R.string.pack_name_depth
    "hair" -> R.string.pack_name_hair
    "pose" -> R.string.pack_name_pose
    "sam" -> R.string.pack_name_sam
    "face" -> R.string.pack_name_face
    "text" -> R.string.pack_name_text
    "textread" -> R.string.pack_name_textread
    "color" -> R.string.pack_name_color
    "stickers" -> R.string.pack_name_stickers
    else -> R.string.pack_name_inpaint
}

@StringRes
fun packPurposeRes(id: String): Int = when (id) {
    "portrait" -> R.string.pack_for_portrait
    "depth" -> R.string.pack_for_depth
    "hair" -> R.string.pack_for_hair
    "pose" -> R.string.pack_for_pose
    "sam" -> R.string.pack_for_sam
    "face" -> R.string.pack_for_face
    "text" -> R.string.pack_for_text
    "textread" -> R.string.pack_for_textread
    "color" -> R.string.pack_for_color
    "stickers" -> R.string.pack_for_stickers
    else -> R.string.pack_for_inpaint
}

/** "82 MB", or "380 KB" under 1 MB (a sticker pack is not "0 MB"). */
fun formatPackSize(bytes: Long): String =
    if (bytes < 1_048_576L) String.format(Locale.US, "%.0f KB", bytes / 1024.0) else String.format(Locale.US, "%.0f MB", bytes / 1_048_576.0)

/** Packs above this size get a "use Wi-Fi" hint before downloading. */
private const val WIFI_HINT_BYTES = 100L * 1024 * 1024

/** "12 / 325 MB" while a pack downloads. */
@Composable
fun PackProgress(progress: ModelDownloader.Progress, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.pack_downloading, formatPackSize(progress.done), formatPackSize(progress.total)),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * Offers a pack the current feature needs: what it is, size, licence, and a Download button. [progress] is non-null while
 * it downloads (the dialog can be closed meanwhile; the download continues).
 */
@Composable
fun ModelPackDialog(
    pack: ModelPack,
    progress: ModelDownloader.Progress?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pack_dialog_title, stringResource(packNameRes(pack.id)))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(packPurposeRes(pack.id)))
                Text(stringResource(R.string.pack_size, formatPackSize(pack.bytes)), style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.pack_licence, pack.licence), style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.pack_download_hint, sourceHost(pack.sourceUrl)), style = MaterialTheme.typography.bodySmall)
                if (pack.bytes >= WIFI_HINT_BYTES) Text(stringResource(R.string.pack_wifi_hint), style = MaterialTheme.typography.bodySmall)
                if (progress != null) PackProgress(progress)
            }
        },
        confirmButton = {
            if (progress == null) {
                Button(colors = brandButtonColors(), onClick = onDownload) { Text(stringResource(R.string.pack_download_size, formatPackSize(pack.bytes))) }
            } else {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.pack_cancel)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.pack_later)) } },
    )
}

/** The host a pack comes from, shown so the user knows where the app connects. */
fun sourceHost(url: String): String = runCatching { java.net.URI(url).host }.getOrNull() ?: url

/** A message for a failed pack download (view models and screens share it). */
fun downloadFailureMessage(o: ModelDownloader.Outcome.Failed): String = when (o.reason) {
    ModelDownloader.Reason.OFFLINE -> app.lumen.editor.ui.i18n.Strings.t(R.string.pack_download_offline)
    ModelDownloader.Reason.INSECURE -> app.lumen.editor.ui.i18n.Strings.t(R.string.pack_download_insecure)
    ModelDownloader.Reason.OTHER -> app.lumen.editor.ui.i18n.Strings.t(R.string.pack_download_failed, o.message)
}
