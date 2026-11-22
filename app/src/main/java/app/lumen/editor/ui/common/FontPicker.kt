package app.lumen.editor.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.FontCatalog
import app.lumen.editor.engine.FontTypefaces

/** One scrolling row of fonts, grouped (Hệ thống, Hiện đại, …); each name is drawn in its own font with Vietnamese marks. */
@Composable
fun FontPicker(selected: String, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val groups = remember { FontCatalog.ALL.groupBy { it.group } }
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for ((group, fonts) in groups) {
            item(key = "g-" + group.name) {
                Text(
                    stringResource(group.labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            items(fonts, key = { it.id }) { f ->
                val family = remember(f.id) { FontFamily(FontTypefaces.get(f.id)) }
                FilterChip(
                    selected = selected == f.id || (FontCatalog.byId(selected) == null && f.id == "sans"),
                    onClick = { onPick(f.id) },
                    label = { Text(if (f.regular == null) f.name else "${f.name} · Việt", fontFamily = family) },
                )
            }
        }
    }
}
