package app.lumen.editor.ui.editor.tools

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.engine.SkyPresets
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import kotlinx.coroutines.launch

/** Built-in skies (assets/skies/<id>.jpg, CC0 / public domain, credits in SKIES.md) in display order. */
val BUILTIN_SKIES = listOf("clear_blue", "blue_clouds", "cumulus", "dramatic", "sunset", "dusk", "blue_hour", "night")

@StringRes
fun builtinSkyName(id: String): Int = when (id) {
    "clear_blue" -> R.string.skyr_clear_blue
    "blue_clouds" -> R.string.skyr_blue_clouds
    "cumulus" -> R.string.skyr_cumulus
    "dramatic" -> R.string.skyr_dramatic
    "sunset" -> R.string.skyr_sunset
    "dusk" -> R.string.skyr_dusk
    "blue_hour" -> R.string.skyr_blue_hour
    else -> R.string.skyr_night
}

@StringRes
private fun lookName(id: String): Int = when (id) {
    "blue" -> R.string.tb_sky_blue
    "clouds" -> R.string.tb_sky_clouds
    "sunset" -> R.string.tb_sky_sunset
    "blue_hour" -> R.string.tb_sky_blue_hour
    else -> R.string.tb_sky_night
}

/**
 * "Bầu trời": replace the sky with a built-in or the user's own sky photo (found by the bundled sky model, colour
 * matched automatically), fine-tune placement and match, brush the skyline, and the five sky colour looks.
 * [brush] is the skyline brush ("solid" = add sky, "eraser" = remove sky).
 */
@Composable
fun SkyPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sky = state.sky
    val busy = vm.skyReplaceBusy || vm.skyBusy
    val available = remember { context.assets.list("skies")?.map { it.removeSuffix(".jpg") }?.toSet().orEmpty() }
    val thumbs = remember(available) {
        BUILTIN_SKIES.filter { it in available }.associateWith { id ->
            runCatching {
                context.assets.open("skies/$id.jpg").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 8 }) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { vm.setSkyFromGallery(uri) }
    }
    fun edit(t: (app.lumen.editor.model.SkyReplace) -> app.lumen.editor.model.SkyReplace) = vm.update { it.copy(sky = t(it.sky)) }
    fun step(t: (app.lumen.editor.model.SkyReplace) -> app.lumen.editor.model.SkyReplace) = vm.applyStep { it.copy(sky = t(it.sky)) }

    Column(
        // Fixed height so the photo does not move under the finger.
        Modifier.height(290.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.skyr_replace), style = MaterialTheme.typography.labelLarge)
            if (busy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.skyr_finding), style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkyTile(null, stringResource(R.string.skyr_none), sky.source == null, enabled = !busy, icon = { Icon(Icons.Outlined.Block, null) }) { vm.setSkySource(null) }
            thumbs.forEach { (id, img) ->
                val source = "builtin:$id"
                SkyTile(img, stringResource(builtinSkyName(id)), sky.source == source, enabled = !busy) { vm.setSkySource(source) }
            }
            SkyTile(null, stringResource(R.string.skyr_yours), sky.source != null && !sky.source.startsWith("builtin:"), enabled = !busy, icon = { Icon(Icons.Outlined.AddPhotoAlternate, null) }) {
                picker.launch("image/*")
            }
        }
        Text(stringResource(R.string.skyr_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))

        if (sky.active) {
            LabeledSlider(stringResource(R.string.skyr_match), sky.match, 0f..1f, { v -> edit { it.copy(match = v) } }, vm::commit, reset = 0.65f)
            LabeledSlider(stringResource(R.string.skyr_zoom), sky.scale, 1f..4f, { v -> edit { it.copy(scale = v) } }, vm::commit, reset = 1f)
            LabeledSlider(stringResource(R.string.skyr_x), sky.x, -1f..1f, { v -> edit { it.copy(x = v) } }, vm::commit)
            LabeledSlider(stringResource(R.string.skyr_y), sky.y, -1f..1f, { v -> edit { it.copy(y = v) } }, vm::commit)
            LabeledSlider(stringResource(R.string.skyr_feather), sky.feather, 0f..1f, { v -> edit { it.copy(feather = v) } }, vm::commit, reset = 0.3f)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = sky.flipH, onClick = { step { it.copy(flipH = !it.flipH) } }, label = { Text(stringResource(R.string.skyr_flip)) })
                FilterChip(selected = brush.brush == "solid", onClick = { onBrush(brush.copy(brush = "solid")) }, label = { Text(stringResource(R.string.skyr_add)) })
                FilterChip(selected = brush.brush == "eraser", onClick = { onBrush(brush.copy(brush = "eraser")) }, label = { Text(stringResource(R.string.skyr_remove)) })
                if (sky.strokes.isNotEmpty()) TextButton(onClick = { step { it.copy(strokes = emptyList()) } }) { Text(stringResource(R.string.skyr_clear_brush)) }
            }
            LabeledSlider(stringResource(R.string.ta_brush_size), brush.width, 0.01f..0.2f, { onBrush(brush.copy(width = it)) }, {}, reset = 0.05f)
        }

        // The five colour looks: on the new sky when replacing, on the photo's own sky otherwise.
        Text(stringResource(R.string.skyr_colour), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (sky.active) {
                SkyPresets.ALL.forEach { p ->
                    FilterChip(selected = sky.look == p.id, onClick = { step { it.copy(look = if (it.look == p.id) null else p.id) } }, label = { Text(stringResource(lookName(p.id))) })
                }
            } else {
                val current = state.regions.firstOrNull { it.kind == "sky" && !it.invert }
                SkyPresets.ALL.forEach { p ->
                    val on = current != null && current.exposure == p.region.exposure && current.temperature == p.region.temperature && current.saturation == p.region.saturation
                    FilterChip(selected = on, enabled = !busy, onClick = { vm.applySky(p.id) }, label = { Text(stringResource(lookName(p.id))) })
                }
                if (current != null) TextButton(onClick = { vm.removeSky() }, enabled = !busy) { Text(stringResource(R.string.tb_sky_off)) }
            }
        }
    }
}

@Composable
private fun SkyTile(image: ImageBitmap?, label: String, selected: Boolean, enabled: Boolean, icon: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.width(72.dp).semantics(mergeDescendants = true) { role = Role.Button; this.selected = selected }.clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
                .border(if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(shape))
            else icon?.invoke()
        }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}
