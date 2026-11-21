package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HairCatalog
import app.lumen.editor.model.HairState
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

private val MODE_LABELS = mapOf("solid" to R.string.tb_solid, "gradient" to R.string.tb_gradient, "rainbow" to R.string.tb_hair_rainbow)
private val STYLE_LABELS = mapOf("curls" to R.string.hs_style_curls, "fluffy" to R.string.hs_style_fluffy, "straight" to R.string.hs_style_straight)

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun HairSwatch(argb: Long, selected: Boolean, index: Int, onClick: () -> Unit) {
    val desc = stringResource(R.string.tb_hair_color_n, index + 1)
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(argb.toInt()))
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .clickable(onClickLabel = stringResource(R.string.tb_pick_color), onClick = onClick)
            .semantics { contentDescription = desc },
    )
}

/**
 * Hair panel (04 §4.2): find the hair, then recolour (one colour, gradient, rainbow), gloss and fix the mask with a brush;
 * 13 B10–B12: styles (curls / fluffy / straight), smoothing, flyaway removal and the grow-hair brush.
 * [brush] is hoisted in the editor screen so the overlay paints with it: null = no brush (hold to compare), else the
 * "solid" (add hair), "eraser" (remove hair) or "grow" (grow hair) stroke whose width is the brush size.
 */
@Composable
fun HairPanel(state: EditState, vm: EditorViewModel, brush: Stroke?, onBrush: (Stroke?) -> Unit) {
    val h = state.hair
    val busy = vm.hairBusy
    // 0 = colour (roots), 1 = colour 2 (tips); only the gradient mode shows the second slot.
    var slot by rememberSaveable { mutableIntStateOf(0) }

    fun edit(transform: (HairState) -> HairState) = vm.update { s -> s.copy(hair = transform(s.hair)) }
    fun step(transform: (HairState) -> HairState) = vm.applyStep { s -> s.copy(hair = transform(s.hair)) }

    val findingDesc = stringResource(R.string.tb_hair_finding)
    Column(
        // Fixed height: the content changes with the model state and the photo must not move under the finger.
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (h.maskId == null) {
            ChipRow {
                OutlinedButton(onClick = { vm.runHair() }, enabled = !busy) { Text(stringResource(R.string.tb_hair_find)) }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = findingDesc }, strokeWidth = 2.dp)
            }
            Text(
                stringResource(R.string.tb_runs_on_device),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            return@Column
        }

        ChipRow {
            OutlinedButton(onClick = { vm.runHair() }, enabled = !busy) { Text(stringResource(R.string.tb_hair_find_again)) }
            HairCatalog.MODES.forEach { m ->
                FilterChip(selected = h.mode == m, onClick = { step { pickMode(it, m) } }, label = { Text(MODE_LABELS[m]?.let { stringResource(it) } ?: m) })
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = findingDesc }, strokeWidth = 2.dp)
        }

        val gradient = h.mode == "gradient"
        // A stale slot 1 must not outlive leaving the gradient mode.
        val activeSlot = if (gradient) slot else 0
        if (gradient) {
            ChipRow {
                FilterChip(selected = activeSlot == 0, onClick = { slot = 0 }, label = { Text(stringResource(R.string.tb_hair_root)) })
                FilterChip(selected = activeSlot == 1, onClick = { slot = 1 }, label = { Text(stringResource(R.string.tb_hair_tips)) })
            }
        }
        val current = if (activeSlot == 1) h.color2 else h.color
        ChipRow {
            HairCatalog.COLORS.forEachIndexed { i, c ->
                HairSwatch(c, selected = c == current, index = i) { step { pickHairColor(it, activeSlot, c) } }
            }
        }

        LabeledSlider(stringResource(R.string.tb_strength), h.amount, 0f..1f, { v -> edit { it.copy(amount = v) } }, vm::commit, reset = 0f)
        LabeledSlider(stringResource(R.string.tb_hair_gloss), h.gloss, 0f..1f, { v -> edit { it.copy(gloss = v) } }, vm::commit, reset = 0f)

        // 13 B10: styles are a warp of the hair (no generated pixels); tap the picked one again to turn it off.
        ChipRow {
            HairCatalog.STYLES.forEach { st ->
                FilterChip(selected = h.style == st, onClick = { step { pickHairStyle(it, st) } }, label = { Text(STYLE_LABELS[st]?.let { stringResource(it) } ?: st) })
            }
        }
        if (h.style in HairCatalog.STYLES) {
            LabeledSlider(stringResource(R.string.hs_style_amount), h.styleAmount, 0f..1f, { v -> edit { it.copy(styleAmount = v) } }, vm::commit, reset = HAIR_STYLE_AMOUNT)
        }
        // 13 B11: smoothing along the strands, and flyaway removal (MI-GAN).
        LabeledSlider(stringResource(R.string.hs_soften), h.soften, 0f..1f, { v -> edit { it.copy(soften = v) } }, vm::commit, reset = 0f)
        val flyBusyDesc = stringResource(R.string.hs_flyaway_busy)
        ChipRow {
            OutlinedButton(onClick = { vm.removeFlyaways() }, enabled = !vm.flyawayBusy) { Text(stringResource(R.string.hs_flyaway)) }
            if (vm.flyawayBusy) CircularProgressIndicator(Modifier.size(24.dp).semantics { contentDescription = flyBusyDesc }, strokeWidth = 2.dp)
        }

        ChipRow {
            FilterChip(
                selected = brush?.brush == "solid",
                onClick = { onBrush(if (brush?.brush == "solid") null else Stroke(brush = "solid", width = brush?.width ?: 0.04f)) },
                label = { Text(stringResource(R.string.tb_hair_add)) },
            )
            FilterChip(
                selected = brush?.brush == "eraser",
                onClick = { onBrush(if (brush?.brush == "eraser") null else Stroke(brush = "eraser", width = brush?.width ?: 0.04f)) },
                label = { Text(stringResource(R.string.tb_hair_remove)) },
            )
            // 13 B12: paint over thin areas; strands are drawn into the photo.
            FilterChip(
                selected = brush?.brush == "grow",
                onClick = { onBrush(if (brush?.brush == "grow") null else Stroke(brush = "grow", width = brush?.width ?: 0.04f)) },
                label = { Text(stringResource(R.string.hs_grow)) },
            )
            if (h.strokes.isNotEmpty()) {
                OutlinedButton(onClick = { step { removeLastHairStroke(it) } }) { Text(stringResource(R.string.tb_undo_stroke)) }
            }
            if (hasGrowStrokes(state.clone)) {
                OutlinedButton(onClick = { vm.applyStep { s -> s.copy(clone = removeLastGrowStroke(s.clone)) } }) { Text(stringResource(R.string.hs_grow_undo)) }
            }
        }
        if (brush?.brush == "grow") {
            Text(stringResource(R.string.hs_grow_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (brush != null) {
            LabeledSlider(stringResource(R.string.tb_brush_size), brush.width, 0.01f..0.15f, { v -> onBrush(brush.copy(width = v)) }, {}, reset = 0.04f)
        }
    }
}
