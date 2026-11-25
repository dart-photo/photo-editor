package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.MaskedRegion
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

@StringRes
private fun kindLabel(kind: String) = when (kind) {
    "linear" -> R.string.tb_region_linear
    "brush" -> R.string.tb_brush
    "subject" -> R.string.tb_region_subject
    "sky" -> R.string.tb_sky_title
    else -> R.string.tb_region_radial
}

private fun skyLabel(id: String) = when (id) {
    "blue" -> R.string.tb_sky_blue
    "clouds" -> R.string.tb_sky_clouds
    "sunset" -> R.string.tb_sky_sunset
    "blue_hour" -> R.string.tb_sky_blue_hour
    else -> R.string.tb_sky_night
}

/** Local masks: add radial / linear / brush regions, a sky look, and their adjustment sliders. */
@Composable
fun RegionPanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, onBrush: (Stroke) -> Unit) {
    val regions = state.regions
    // Subject regions read the cutout mask; without one their weight is 0.
    val hasCutout = vm.cutoutMask != null
    // A stale index (region removed by undo) shows the empty selection instead of crashing.
    val idx = selected?.takeIf { it in regions.indices }
    val region = idx?.let { regions[it] }

    fun add(kind: String) {
        if (regions.size >= MaskedRegion.MAX) return
        val fresh = if (kind == "linear") MaskedRegion(kind = kind, x = 0.5f, y = 0.3f, x2 = 0.5f, y2 = 0.7f) else MaskedRegion(kind = kind)
        val at = regions.size
        vm.applyStep { s -> if (s.regions.size >= MaskedRegion.MAX) s else s.copy(regions = s.regions + fresh) }
        onSelect(at)
    }

    fun edit(transform: (MaskedRegion) -> MaskedRegion) {
        val i = idx ?: return
        vm.update { s ->
            if (i !in s.regions.indices) s
            else s.copy(regions = s.regions.toMutableList().also { it[i] = transform(it[i]) })
        }
    }

    Column(
        // Fixed height: the content changes with the selection and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Bầu trời: one tap finds the sky (depth model) and gives it a day or night look; tap again for another look.
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.tb_sky_title), style = MaterialTheme.typography.labelLarge)
            val current = regions.firstOrNull { it.kind == "sky" && !it.invert }
            app.lumen.editor.engine.SkyPresets.ALL.forEach { p ->
                val on = current != null && current.exposure == p.region.exposure && current.temperature == p.region.temperature && current.saturation == p.region.saturation
                FilterChip(selected = on, enabled = !vm.skyBusy, onClick = { vm.applySky(p.id) }, label = { Text(stringResource(skyLabel(p.id))) })
            }
            if (current != null) TextButton(onClick = { vm.removeSky(); onSelect(null) }, enabled = !vm.skyBusy) { Text(stringResource(R.string.tb_sky_off)) }
            if (vm.skyBusy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val full = regions.size >= MaskedRegion.MAX
            OutlinedButton(onClick = { add("radial") }, enabled = !full) { Text(stringResource(R.string.tb_region_add_radial)) }
            OutlinedButton(onClick = { add("linear") }, enabled = !full) { Text(stringResource(R.string.tb_region_add_linear)) }
            OutlinedButton(onClick = { add("brush") }, enabled = !full) { Text(stringResource(R.string.tb_region_add_brush)) }
            OutlinedButton(onClick = { add("subject") }, enabled = !full && hasCutout) { Text(stringResource(R.string.tb_region_add_subject)) }
        }
        if (regions.isEmpty()) {
            Text(
                stringResource(R.string.tb_region_empty),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            regions.forEachIndexed { i, r ->
                FilterChip(
                    selected = i == idx,
                    onClick = { onSelect(i) },
                    label = { Text(stringResource(R.string.tb_region_n, i + 1, stringResource(kindLabel(r.kind)))) },
                )
            }
        }
        if (region == null) {
            Text(
                stringResource(R.string.tb_region_select),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }

        val at: Int = idx
        if (region.kind == "brush") {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val erasing = brush.brush == "eraser"
                FilterChip(selected = !erasing, onClick = { onBrush(brush.copy(brush = "solid")) }, label = { Text(stringResource(R.string.tb_paint)) })
                FilterChip(selected = erasing, onClick = { onBrush(brush.copy(brush = "eraser")) }, label = { Text(stringResource(R.string.tb_eraser)) })
            }
            LabeledSlider(stringResource(R.string.tb_brush_size), brush.width, 0.01f..0.3f, { v -> onBrush(brush.copy(width = v)) }, {}, reset = 0.06f)
        }

        if (region.kind == "subject" || region.kind == "radial") {
            Row(Modifier.padding(horizontal = 16.dp)) {
                FilterChip(
                    selected = region.kind == "subject",
                    onClick = { edit { it.copy(kind = if (it.kind == "subject") "radial" else "subject") } },
                    enabled = hasCutout || region.kind == "subject",
                    label = { Text(stringResource(R.string.tb_region_subject)) },
                )
            }
        }
        LabeledSlider(stringResource(R.string.tb_region_filter), region.filter, -1f..1f, { v -> edit { it.copy(filter = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_exposure), region.exposure, -1f..1f, { v -> edit { it.copy(exposure = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_contrast), region.contrast, -1f..1f, { v -> edit { it.copy(contrast = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_region_highlights), region.highlights, -1f..1f, { v -> edit { it.copy(highlights = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_region_shadows), region.shadows, -1f..1f, { v -> edit { it.copy(shadows = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_saturation), region.saturation, -1f..1f, { v -> edit { it.copy(saturation = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_temperature), region.temperature, -1f..1f, { v -> edit { it.copy(temperature = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_region_tint), region.tint, -1f..1f, { v -> edit { it.copy(tint = v) } }, vm::commit)
        LabeledSlider(stringResource(R.string.tb_region_clarity), region.clarity, -1f..1f, { v -> edit { it.copy(clarity = v) } }, vm::commit)
        // Linear regions fade between their two handles, so feather only applies to the ellipse.
        if (region.kind == "radial") {
            LabeledSlider(stringResource(R.string.tb_softness), region.feather, 0f..1f, { v -> edit { it.copy(feather = v) } }, vm::commit, reset = 0.5f)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tb_region_invert), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = region.invert,
                onCheckedChange = { on ->
                    vm.applyStep { s ->
                        if (at !in s.regions.indices) s
                        else s.copy(regions = s.regions.toMutableList().also { it[at] = it[at].copy(invert = on) })
                    }
                },
            )
        }
        Row(Modifier.padding(horizontal = 16.dp)) {
            OutlinedButton(onClick = {
                vm.applyStep { s -> s.copy(regions = s.regions.filterIndexed { i, _ -> i != at }) }
                onSelect(null)
            }) { Text(stringResource(R.string.tb_region_delete)) }
        }
    }
}
