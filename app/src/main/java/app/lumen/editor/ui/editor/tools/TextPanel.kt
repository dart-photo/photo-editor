package app.lumen.editor.ui.editor.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.i18n.Strings
import app.lumen.editor.ui.theme.brandButtonColors

/**
 * "Chữ" (13 C3): remove every text line, extract text to the clipboard, or replace one line ([editing]: the overlay shows
 * the found lines for a tap). Recognition is Latin-only, said under the buttons.
 */
@Composable
fun TextPanel(vm: EditorViewModel, editing: Boolean, onEditing: (Boolean) -> Unit) {
    val busy = vm.repairBusy
    val context = LocalContext.current
    Column(
        // Fixed height so the photo does not move under the finger.
        Modifier.height(190.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(colors = brandButtonColors(), onClick = vm::removeAllText, enabled = !busy) { Text(stringResource(R.string.tx_remove_all)) }
            OutlinedButton(onClick = vm::extractText, enabled = !busy) { Text(stringResource(R.string.tx_extract)) }
            FilterChip(
                selected = editing,
                enabled = !busy,
                onClick = {
                    if (editing) {
                        onEditing(false)
                        vm.clearTextLines()
                    } else {
                        onEditing(true)
                        vm.findTextLines()
                    }
                },
                label = { Text(stringResource(R.string.tx_edit)) },
            )
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (editing) Text(stringResource(R.string.tx_edit_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        Text(stringResource(R.string.tx_latin_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    }

    vm.extractedText?.let { text ->
        AlertDialog(
            onDismissRequest = vm::dismissExtractedText,
            title = { Text(stringResource(R.string.tx_extract_title)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer { Text(text) }
                    Text(stringResource(R.string.tx_latin_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                Button(colors = brandButtonColors(), onClick = {
                    copyText(context, text)
                    vm.dismissExtractedText()
                }) { Text(stringResource(R.string.tx_copy)) }
            },
            dismissButton = { TextButton(onClick = vm::dismissExtractedText) { Text(stringResource(R.string.tx_close)) } },
        )
    }

    vm.textEdit?.let { (index, read) ->
        var value by remember(index, read) { mutableStateOf(read) }
        AlertDialog(
            onDismissRequest = vm::dismissTextEdit,
            title = { Text(stringResource(R.string.tx_edit_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(stringResource(R.string.tx_edit_field)) }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.tx_latin_note), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { Button(colors = brandButtonColors(), onClick = { vm.replaceTextLine(index, value) }) { Text(stringResource(R.string.tx_edit_apply)) } },
            dismissButton = { TextButton(onClick = vm::dismissTextEdit) { Text(stringResource(R.string.tx_cancel)) } },
        )
    }
}

/** Puts [text] on the system clipboard (the platform service: no Compose clipboard API change to track). */
private fun copyText(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Dart PhotoEditor", text))
    Toast.makeText(context, Strings.t(R.string.tx_copied), Toast.LENGTH_SHORT).show()
}
