package app.lumen.editor.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.engine.ExportStatus

/** Saving with AI super-resolution: percent done, time left (once measured) and Cancel. Not dismissable by tapping outside. */
@Composable
fun ExportProgressDialog(status: ExportStatus, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.sr_progress_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { status.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.sr_progress_percent, status.percent), style = MaterialTheme.typography.titleMedium)
                val left = status.remainingSeconds
                Text(
                    if (left == null) stringResource(R.string.sr_estimating) else stringResource(R.string.sr_remaining, formatDuration(left)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.sr_cancel)) } },
    )
}

/** "1 phút 05 giây" / "45 giây" in the app's language. */
@Composable
private fun formatDuration(seconds: Int): String =
    if (seconds >= 60) stringResource(R.string.sr_min_sec, seconds / 60, seconds % 60) else stringResource(R.string.sr_sec, seconds)
