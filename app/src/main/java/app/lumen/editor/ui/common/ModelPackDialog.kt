package app.lumen.editor.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.ModelPack
import java.util.Locale

@StringRes
fun packNameRes(id: String): Int = when (id) {
    "portrait" -> R.string.pack_name_portrait
    "depth" -> R.string.pack_name_depth
    "hair" -> R.string.pack_name_hair
    "pose" -> R.string.pack_name_pose
    "sam" -> R.string.pack_name_sam
    "face" -> R.string.pack_name_face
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
    else -> R.string.pack_for_inpaint
}

fun formatPackSize(bytes: Long): String = String.format(Locale.US, "%.0f MB", bytes / 1_048_576.0)

/** Hands the official page to the browser; the app itself never touches the network. */
fun openOfficialPage(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.pack_no_browser), Toast.LENGTH_SHORT).show()
    }
}

/** Offers a pack the current feature needs: what it is, size, licence, the official page, and a picker for the downloaded file. */
@Composable
fun ModelPackDialog(pack: ModelPack, importing: Boolean, onPick: (Uri) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onPick(uri) }
    AlertDialog(
        onDismissRequest = { if (!importing) onDismiss() },
        title = { Text(stringResource(R.string.pack_dialog_title, stringResource(packNameRes(pack.id)))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(packPurposeRes(pack.id)))
                Text(stringResource(R.string.pack_size, formatPackSize(pack.bytes)), style = MaterialTheme.typography.labelMedium)
                Text(stringResource(R.string.pack_licence, pack.licence), style = MaterialTheme.typography.labelMedium)
                OutlinedButton(onClick = { openOfficialPage(context, pack.sourceUrl) }, enabled = !importing) { Text(stringResource(R.string.pack_open_page)) }
                Text(stringResource(R.string.pack_offline_hint), style = MaterialTheme.typography.bodySmall)
                if (importing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.pack_importing))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !importing) { Text(stringResource(R.string.pack_pick)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !importing) { Text(stringResource(R.string.pack_later)) } },
    )
}
