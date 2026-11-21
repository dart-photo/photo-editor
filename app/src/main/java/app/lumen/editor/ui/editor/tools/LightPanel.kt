package app.lumen.editor.ui.editor.tools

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.LightFx
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FlashState
import app.lumen.editor.model.RayLight
import app.lumen.editor.model.SpotLight
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

// Self-designed ray tints: warm white, gold, amber, white, cool, pink.
private val RAY_COLORS = listOf(0xFFFFF1D6, 0xFFFFD27A, 0xFFFF9E6B, 0xFFFFFFFF, 0xFFBFE3FF, 0xFFFFC2E0)

internal fun spotIndexOf(target: String?): Int? = target?.takeIf { it.startsWith("spot:") }?.removePrefix("spot:")?.toIntOrNull()

// Null (nothing picked yet) shows the rays section, matching the panel.
internal fun lightSection(target: String?): String = when {
    target == "ambient" -> "ambient"
    target == "leak" -> "leak"
    target == "flash" -> "flash"
    target == "spots" || target?.startsWith("spot:") == true -> "spots"
    else -> "rays"
}

/** Light effects panel: rays, ambient wash, spots, leaks. [target] is "rays", "ambient", "spots", "spot:<index>" or "leak". */
@Composable
fun LightPanel(state: EditState, vm: EditorViewModel, target: String?, onTarget: (String?) -> Unit) {
    val light = state.light
    val section = lightSection(target)
    fun rays(transform: (RayLight) -> RayLight) = vm.update { s -> s.copy(light = s.light.copy(rays = transform(s.light.rays))) }

    Column(
        // Fixed height: the content changes with the section and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = section == "rays", onClick = { onTarget("rays") }, label = { Text(stringResource(R.string.tb_light_rays)) })
            FilterChip(selected = section == "ambient", onClick = { onTarget("ambient") }, label = { Text(stringResource(R.string.tb_light_ambient)) })
            FilterChip(selected = section == "spots", onClick = { onTarget("spots") }, label = { Text(stringResource(R.string.tb_light_spots)) })
            FilterChip(selected = section == "leak", onClick = { onTarget("leak") }, label = { Text(stringResource(R.string.tb_light_leak)) })
            FilterChip(selected = section == "flash", onClick = { onTarget("flash") }, label = { Text(stringResource(R.string.tb_flash)) })
        }
        when (section) {
            "rays" -> {
                val r = light.rays
                LabeledSlider(stringResource(R.string.tb_intensity), r.intensity, 0f..1f, { v -> rays { it.copy(intensity = v) } }, vm::commit)
                LabeledSlider(stringResource(R.string.tb_light_spread), r.spread, 0f..1f, { v -> rays { it.copy(spread = v) } }, vm::commit, reset = 0.4f)
                LabeledSlider(stringResource(R.string.tb_light_length), r.length, 0.1f..1.5f, { v -> rays { it.copy(length = v) } }, vm::commit, reset = 0.9f)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RAY_COLORS.forEach { c ->
                        val picked = r.color == c
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(c.toInt()))
                                .border(if (picked) 3.dp else 1.dp, if (picked) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                .clickable { vm.applyStep { s -> s.copy(light = s.light.copy(rays = s.light.rays.copy(color = c))) } },
                        )
                    }
                }
            }
            "ambient" -> {
                val a = light.ambient
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = a.id == "none",
                        onClick = { vm.applyStep { s -> s.copy(light = s.light.copy(ambient = s.light.ambient.copy(id = "none"))) } },
                        label = { Text(stringResource(R.string.tb_none)) },
                    )
                    LightFx.AMBIENTS.forEach { p ->
                        FilterChip(
                            selected = a.id == p.id,
                            onClick = { vm.applyStep { s -> s.copy(light = s.light.copy(ambient = s.light.ambient.copy(id = p.id))) } },
                            label = { Text(p.label) }, // i18n: core Names
                        )
                    }
                }
                LabeledSlider(
                    stringResource(R.string.tb_intensity), a.intensity, 0f..1f,
                    { v -> vm.update { s -> s.copy(light = s.light.copy(ambient = s.light.ambient.copy(intensity = v))) } },
                    vm::commit, reset = 0.5f,
                )
                LabeledSlider(
                    stringResource(R.string.tb_light_direction), a.angle, -180f..180f,
                    { v -> vm.update { s -> s.copy(light = s.light.copy(ambient = s.light.ambient.copy(angle = v))) } },
                    vm::commit, reset = 45f, scale = 1f, unit = "°",
                )
            }
            "spots" -> {
                val idx = spotIndexOf(target)?.takeIf { it in light.spots.indices }
                fun edit(transform: (SpotLight) -> SpotLight) {
                    val i = idx ?: return
                    vm.update { s ->
                        if (i !in s.light.spots.indices) s
                        else s.copy(light = s.light.copy(spots = s.light.spots.toMutableList().also { it[i] = transform(it[i]) }))
                    }
                }
                if (idx == null) {
                    Text(
                        stringResource(R.string.tb_light_spots_hint, SpotLight.MAX),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                } else {
                    val p = light.spots[idx]
                    LabeledSlider(stringResource(R.string.tb_exposure), p.exposure, -1f..1f, { v -> edit { it.copy(exposure = v) } }, vm::commit, reset = 0.5f)
                    LabeledSlider(stringResource(R.string.tb_light_warmth), p.warmth, -1f..1f, { v -> edit { it.copy(warmth = v) } }, vm::commit)
                    LabeledSlider(stringResource(R.string.tb_radius), p.radius, 0.03f..0.6f, { v -> edit { it.copy(radius = v) } }, vm::commit, reset = 0.2f)
                    Row(Modifier.padding(horizontal = 16.dp)) {
                        OutlinedButton(onClick = {
                            vm.applyStep { s -> s.copy(light = s.light.copy(spots = s.light.spots.filterIndexed { i, _ -> i != idx })) }
                            onTarget("spots")
                        }) { Text(stringResource(R.string.tb_delete_point)) }
                    }
                }
            }
            "flash" -> FlashSection(state, vm)
            else -> {
                val k = light.leak
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = k.id == "none",
                        onClick = { vm.applyStep { s -> s.copy(light = s.light.copy(leak = s.light.leak.copy(id = "none"))) } },
                        label = { Text(stringResource(R.string.tb_none)) },
                    )
                    LightFx.LEAKS.forEach { p ->
                        FilterChip(
                            selected = k.id == p.id,
                            onClick = { vm.applyStep { s -> s.copy(light = s.light.copy(leak = s.light.leak.copy(id = p.id))) } },
                            label = { Text(p.label) }, // i18n: core Names
                        )
                    }
                }
                LabeledSlider(
                    stringResource(R.string.tb_intensity), k.intensity, 0f..1f,
                    { v -> vm.update { s -> s.copy(light = s.light.copy(leak = s.light.leak.copy(intensity = v))) } },
                    vm::commit, reset = 0.6f,
                )
            }
        }
    }
}

/** AI flash (13 A3): find the person and depth once, then two shader sliders. */
@Composable
private fun FlashSection(state: EditState, vm: EditorViewModel) {
    val f = state.flash
    fun flash(transform: (FlashState) -> FlashState) = vm.update { s -> s.copy(flash = transform(s.flash)) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = vm::runFlash, enabled = !vm.flashBusy) {
            Text(stringResource(if (vm.flashBusy) R.string.tb_flash_busy else if (f.personId == null) R.string.tb_flash_run else R.string.tb_flash_rerun))
        }
        if (f.personId != null) {
            OutlinedButton(onClick = { vm.applyStep { s -> s.copy(flash = FlashState()) } }) { Text(stringResource(R.string.tb_flash_off)) }
        }
    }
    if (f.personId == null) {
        Text(stringResource(R.string.tb_flash_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        return
    }
    LabeledSlider(stringResource(R.string.tb_flash_strength), f.flash, 0f..1f, { v -> flash { it.copy(flash = v) } }, vm::commit, reset = 0.6f)
    LabeledSlider(stringResource(R.string.tb_flash_ambient), f.ambient, -1f..1f, { v -> flash { it.copy(ambient = v) } }, vm::commit, reset = -0.2f)
}
