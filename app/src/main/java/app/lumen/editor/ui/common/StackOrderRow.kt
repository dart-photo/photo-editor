package app.lumen.editor.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R

/**
 * "Nổi lên / Chìm xuống" for whatever is selected where things overlap (text and image layers, pasted cut-outs, free
 * collage photos). [position] = (place from the top, count), 1 = on top; the buttons dim at the ends.
 */
@Composable
fun StackOrderRow(position: Pair<Int, Int>, onRaise: () -> Unit, onLower: () -> Unit, modifier: Modifier = Modifier) {
    val (place, count) = position
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = onRaise, enabled = place > 1) { Text("⬆ " + stringResource(R.string.stack_raise)) }
        OutlinedButton(onClick = onLower, enabled = place < count) { Text("⬇ " + stringResource(R.string.stack_lower)) }
        Text(stringResource(R.string.stack_position, place, count), style = MaterialTheme.typography.bodySmall)
    }
}
