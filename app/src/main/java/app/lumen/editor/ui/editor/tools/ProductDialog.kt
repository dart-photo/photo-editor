package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import app.lumen.editor.engine.ProductShot
import app.lumen.editor.ui.editor.EditorViewModel
import kotlinx.coroutines.launch

@StringRes
private fun productBackgroundLabel(id: String): Int = when (id) {
    "grey" -> R.string.ta_product_bg_grey
    "studio" -> R.string.ta_product_bg_studio
    "warm" -> R.string.ta_product_bg_warm
    "cool" -> R.string.ta_product_bg_cool
    "clear" -> R.string.ta_product_bg_clear
    else -> R.string.ta_product_bg_white
}

/** "Sản phẩm / Nhiều nền" (13 C6): every background side by side; the ticked ones are saved to the gallery. */
@Composable
fun ProductDialog(vm: EditorViewModel, onStatus: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shadow by remember { mutableStateOf(true) }
    var thumbs by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    var chosen by remember { mutableStateOf(setOf("white")) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(shadow) { thumbs = CutoutActions.productThumbs(vm, shadow) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.ta_cutout_product_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ta_cutout_product_shadow), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = shadow, onCheckedChange = { shadow = it })
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 360.dp),
                ) {
                    items(ProductShot.BACKGROUNDS, key = { it.first }) { (id, _) ->
                        val on = id in chosen
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f)
                                    // A checker-ish grey shows the transparent shot is transparent.
                                    .background(if (id == "clear") Color(0xFF9E9E9E) else Color.Transparent)
                                    .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray)
                                    .clickable { chosen = if (on) chosen - id else chosen + id },
                                contentAlignment = Alignment.Center,
                            ) {
                                val t = thumbs[id]
                                if (t != null) {
                                    Image(t.asImageBitmap(), stringResource(productBackgroundLabel(id)), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                                } else {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                                Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.align(Alignment.TopEnd).padding(2.dp))
                            }
                            Text(stringResource(productBackgroundLabel(id)), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen.isNotEmpty() && !saving, onClick = {
                saving = true
                scope.launch {
                    val msg = CutoutActions.saveProductShots(context, vm, chosen.toList(), shadow)
                    saving = false
                    onStatus(msg)
                    onDismiss()
                }
            }) { Text(stringResource(R.string.ta_cutout_product_save, chosen.size)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text(stringResource(R.string.tb_cancel)) } },
    )
}
