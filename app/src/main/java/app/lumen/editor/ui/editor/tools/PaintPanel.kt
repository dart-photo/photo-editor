package app.lumen.editor.ui.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.PatternBrush
import app.lumen.editor.engine.StrokeMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.PaintLayer
import app.lumen.editor.model.Stroke
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.LabeledSlider
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

private val brushes = listOf(
    "solid" to R.string.tb_paint_solid, "neon" to R.string.tb_paint_neon, "dashed" to R.string.tb_paint_dashed,
    "pattern" to R.string.tb_paint_pattern, "eraser" to R.string.tb_eraser,
)

private val patterns = listOf(
    "heart" to R.string.tb_heart, "star" to R.string.tb_star, "flower" to R.string.tb_pattern_flower,
    "sparkle" to R.string.tb_pattern_sparkle, "bubble" to R.string.tb_pattern_bubble, "ribbon" to R.string.tb_pattern_ribbon,
)

private val swatches = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFFD81B60,
)

@Composable
fun PaintPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit) {
    val hasPaint = state.layers.any { it is PaintLayer }
    val eraser = brush.brush == "eraser"
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((id, label) in brushes) {
                FilterChip(selected = brush.brush == id, onClick = { onBrush(brush.copy(brush = id)) }, label = { Text(stringResource(label)) })
            }
        }
        // Pattern brush (13 D1): which shape to stamp, how far apart and how much each one turns.
        if (brush.brush == "pattern") {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((id, label) in patterns) {
                    FilterChip(selected = PatternBrush.nameOrHeart(brush.pattern) == id, onClick = { onBrush(brush.copy(pattern = id)) }, label = { Text(stringResource(label)) })
                }
            }
            LabeledSlider(stringResource(R.string.tb_paint_spacing), PatternBrush.clampSpacing(brush.spacing), 0.6f..4f, { onBrush(brush.copy(spacing = it)) }, {}, reset = 1.4f)
            LabeledSlider(stringResource(R.string.tb_paint_jitter), PatternBrush.clampJitter(brush.jitter), 0f..1f, { onBrush(brush.copy(jitter = it)) }, {}, reset = 0.5f)
        }
        // Colour is meaningless for the eraser, so the row is dimmed and inert there.
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (c in swatches) {
                val selected = !eraser && brush.color == c
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(c.toInt()).copy(alpha = if (eraser) 0.35f else 1f))
                        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                        .clickable(enabled = !eraser) { onBrush(brush.copy(color = c)) },
                )
            }
        }
        LabeledSlider(stringResource(R.string.tb_size), brush.width, 0.002f..0.1f, { onBrush(brush.copy(width = it)) }, {}, reset = 0.01f)
        LabeledSlider(stringResource(R.string.tb_opacity), brush.opacity, 0f..1f, { onBrush(brush.copy(opacity = it)) }, {}, reset = 1f)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                enabled = hasPaint,
                onClick = { vm.applyStep { it.copy(layers = StrokeMath.undoLastStroke(it.layers)) } },
            ) { Text(stringResource(R.string.tb_undo_stroke)) }
            OutlinedButton(
                enabled = hasPaint,
                onClick = { vm.applyStep { it.copy(layers = it.layers.filter { l -> l !is PaintLayer }) } },
            ) { Text(stringResource(R.string.tb_paint_clear)) }
        }
    }
}
