package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.engine.LayerMath
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

/**
 * "Khớp màu" for a pasted picture: match it to the background around it (strength adjustable, removable), then nudge
 * brightness and warmth. Shared by the cut-out pasted-picture bar and the Text & images image controls.
 */
@Composable
fun PictureToneControls(layer: ImageLayer, vm: EditorViewModel) {
    fun edit(l: ImageLayer) = vm.update { s -> s.copy(layers = LayerMath.replace(s.layers, l)) }
    fun step(l: ImageLayer) = vm.applyStep { s -> s.copy(layers = LayerMath.replace(s.layers, l)) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = { vm.matchPictureTone(layer.id) }, enabled = !vm.toneBusy) { Text(stringResource(R.string.tone_match)) }
        if (layer.tone != null) OutlinedButton(onClick = { step(layer.copy(tone = null)) }) { Text(stringResource(R.string.tone_remove)) }
        if (vm.toneBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
    val tone = layer.tone
    if (tone != null) {
        LabeledSlider(stringResource(R.string.tone_strength), tone.strength, 0f..1f, { edit(layer.copy(tone = tone.copy(strength = it))) }, vm::commit, reset = 0.7f)
    } else {
        Text(stringResource(R.string.tone_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    }
    LabeledSlider(stringResource(R.string.tone_brightness), layer.toneBrightness, -1f..1f, { edit(layer.copy(toneBrightness = it)) }, vm::commit, reset = 0f)
    LabeledSlider(stringResource(R.string.tone_warmth), layer.toneWarmth, -1f..1f, { edit(layer.copy(toneWarmth = it)) }, vm::commit, reset = 0f)
}
