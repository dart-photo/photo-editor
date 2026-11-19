package app.lumen.editor.ui.editor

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.Looks
import app.lumen.editor.model.AdjustGroup
import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.CurveChannel
import app.lumen.editor.model.EditState
import app.lumen.editor.model.HslBand
import kotlin.math.roundToInt

/** Spoken text for TalkBack; kept pure so it can be unit-tested. */
object A11yLabels {
    /** "Phơi sáng, 25" / "Hướng, 45 độ" / "Tương phản, âm 30". */
    fun slider(label: String, shown: Int, unit: String): String {
        // Screen readers say "-30" as "trừ 30"; "âm" is the natural Vietnamese reading.
        val number = if (shown < 0) "âm ${-shown}" else shown.toString()
        val spokenUnit = when (unit) {
            "" -> ""
            "°" -> " độ"
            else -> " $unit"
        }
        return "$label, $number$spokenUnit"
    }
}

/** Labelled slider; double-tap the label to reset to [reset]. */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    reset: Float = 0f,
    // Shown value = value × scale; angles pass scale 1 and unit "°".
    scale: Float = 100f,
    unit: String = "",
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val shown = (value * scale).roundToInt()
        // Min height, not fixed: with a large font the label may wrap and must not be clipped.
        Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).clickable(onClickLabel = "Đặt lại") { onChange(reset); onCommit() },
            )
            Text(shown.toString() + unit, style = MaterialTheme.typography.bodySmall, softWrap = false, maxLines = 1)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            onValueChangeFinished = onCommit,
            modifier = Modifier.height(32.dp).semantics { contentDescription = A11yLabels.slider(label, shown, unit) },
        )
    }
}

@Composable
fun ToolTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f),
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { role = Role.Tab; this.selected = selected }
            .clickable(onClick = onClick)
            .wrapContentHeight(Alignment.CenterVertically)
            .padding(vertical = 14.dp),
    )
}
