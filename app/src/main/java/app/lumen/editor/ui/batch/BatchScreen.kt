package app.lumen.editor.ui.batch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Applies one recipe to many photos. Filled in by the batch track. */
@Composable
fun BatchScreen(paths: List<String>, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Text("Sắp có (${paths.size} ảnh)", modifier = Modifier.padding(32.dp))
}
