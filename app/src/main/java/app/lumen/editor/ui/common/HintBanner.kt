package app.lumen.editor.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.lumen.editor.data.HintStore
import java.io.File
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** One-time tip; once dismissed (by id) it never shows again. */
@Composable
fun HintBanner(id: String, text: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { HintStore(File(context.filesDir, "hints.json")) }
    var hidden by remember(id) { mutableStateOf(store.isDismissed(id)) }
    if (hidden) return

    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { store.dismiss(id); hidden = true }) { Text(stringResource(R.string.core_hint_ok)) }
    }
}
