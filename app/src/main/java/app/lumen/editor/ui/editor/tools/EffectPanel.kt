package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Effects
import app.lumen.editor.model.EditState
import app.lumen.editor.model.EffectState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

@Composable
fun EffectPanel(state: EditState, vm: EditorViewModel) {
    val fx = Effects.clamp(state.effect)
    val current = Effects.byId(fx.id)
    // Capped height and scrollable so the preview above never shrinks.
    Column(
        Modifier.fillMaxWidth().heightIn(max = 270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        app.lumen.editor.ui.editor.RequestDemos(Effects.all.map { "fx:${it.id}" to EditState(effect = EffectState(it.id)) })
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(Effects.all, key = { it.id }) { e ->
                app.lumen.editor.ui.editor.DemoTile(
                    key = "fx:${e.id}",
                    label = stringResource(e.nameRes),
                    selected = e.id == current.id,
                    // Picking a new effect starts from full strength and a middle amount.
                    onClick = { vm.applyStep { it.copy(effect = EffectState(e.id)) } },
                )
            }
        }
        if (current.id != "none") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(current.nameRes), style = MaterialTheme.typography.labelLarge)
                OutlinedButton(
                    onClick = { vm.applyStep { it.copy(effect = EffectState("none")) } },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.ta_effect_remove))
                }
            }
            LabeledSlider(
                stringResource(R.string.ta_intensity), fx.intensity, 0f..1f,
                { v -> vm.update { it.copy(effect = it.effect.copy(intensity = v)) } }, vm::commit, reset = 1f,
            )
            // i18n: core Names (amountLabel is a Vietnamese engine string)
            current.amountLabel?.let { label ->
                LabeledSlider(
                    label, fx.amount, 0f..1f,
                    { v -> vm.update { it.copy(effect = it.effect.copy(amount = v)) } }, vm::commit, reset = 0.5f,
                )
            }
        }
    }
}
