package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.lumen.editor.model.Adjustments
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.AutoEnhance
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.AdjustGroup
import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.CurveChannel
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HslBand
import kotlin.math.roundToInt
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider

@Composable
fun AdjustPanel(state: EditState, vm: EditorViewModel) {
    val scope = rememberCoroutineScope()
    var analysing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxWidth().height(260.dp)) {
        item(key = "auto-actions") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !analysing && vm.preview != null,
                    onClick = {
                        val bmp = vm.preview ?: return@OutlinedButton
                        analysing = true
                        scope.launch {
                            val auto = withContext(Dispatchers.Default) {
                                val w = bmp.width; val h = bmp.height
                                val px = IntArray(w * h)
                                bmp.getPixels(px, 0, w, 0, 0, w, h)
                                AutoEnhance.analyze(px, w, h)
                            }
                            vm.applyStep { it.copy(adjust = AutoEnhance.merge(it.adjust, auto)) }
                            analysing = false
                        }
                    },
                ) { Text("Tự động") }
                OutlinedButton(onClick = { vm.applyStep { it.copy(adjust = Adjustments()) } }) { Text("Đặt lại") }
            }
        }
        AdjustGroup.entries.forEach { group ->
            item(key = "group-${group.name}") {
                Text(
                    group.label,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp),
                )
            }
            items(AdjustKey.entries.filter { it.group == group }, key = { it.name }) { key ->
                LabeledSlider(
                    label = key.label,
                    value = state.adjust[key],
                    range = key.min..key.max,
                    onChange = { v -> vm.update { it.copy(adjust = it.adjust.with(key, v)) } },
                    onCommit = vm::commit,
                )
            }
        }
    }
}
