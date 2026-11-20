package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Reshape
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

@Composable
fun ReshapePanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit) {
    val list = state.warp.reshapes
    // The index can go stale after an undo; treat it as "nothing selected".
    val index = selected?.takeIf { it in list.indices }
    // Fixed height: selecting or deleting a region must not resize the photo under the finger.
    Column(
        Modifier.height(270.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (index == null) {
            Text(stringResource(R.string.tb_reshape_hint), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        } else {
            val r = list[index]
            fun set(f: (Reshape) -> Reshape) = vm.update { st ->
                st.copy(warp = st.warp.copy(reshapes = st.warp.reshapes.mapIndexed { i, x -> if (i == index) f(x) else x }))
            }
            LabeledSlider(stringResource(R.string.tb_reshape_amount), r.amount, -1f..1f, { v -> set { it.copy(amount = v) } }, vm::commit, reset = 0f)
            LabeledSlider(stringResource(R.string.tb_reshape_width), r.rx, 0.03f..0.5f, { v -> set { it.copy(rx = v) } }, vm::commit, reset = 0.15f)
            LabeledSlider("Cao", r.ry, 0.03f..0.5f, { v -> set { it.copy(ry = v) } }, vm::commit, reset = 0.25f)
            LabeledSlider("Xoay", r.rotation, -180f..180f, { v -> set { it.copy(rotation = v) } }, vm::commit, reset = 0f, scale = 1f, unit = "°")
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = {
                    vm.applyStep { st -> st.copy(warp = st.warp.copy(reshapes = st.warp.reshapes.filterIndexed { i, _ -> i != index })) }
                    onSelect(null)
                }) { Text(stringResource(R.string.tb_region_delete)) }
            }
        }
    }
}
