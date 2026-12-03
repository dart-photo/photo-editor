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
import androidx.compose.foundation.systemGestureExclusion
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
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** Spoken text for TalkBack; kept pure so it can be unit-tested. */
object A11yLabels {
    /**
     * Format resource for the spoken slider value, filled with (label, |shown|) plus the unit for [R.string.core_a11y_slider_unit]
     * and [R.string.core_a11y_slider_neg_unit]. Screen readers say "-30" badly, so negatives are spelled out ("âm 30" / "minus 30").
     */
    @StringRes
    fun sliderRes(shown: Int, unit: String): Int {
        val neg = shown < 0
        return when (unit) {
            "" -> if (neg) R.string.core_a11y_slider_neg else R.string.core_a11y_slider
            "°" -> if (neg) R.string.core_a11y_slider_neg_deg else R.string.core_a11y_slider_deg
            else -> if (neg) R.string.core_a11y_slider_neg_unit else R.string.core_a11y_slider_unit
        }
    }

    /** Whether [sliderRes] for [unit] takes the unit as its third argument. */
    fun takesUnit(unit: String): Boolean = unit != "" && unit != "°"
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
        val resetLabel = stringResource(R.string.core_reset)
        val spoken = stringResource(
            A11yLabels.sliderRes(shown, unit),
            *(if (A11yLabels.takesUnit(unit)) arrayOf<Any>(label, kotlin.math.abs(shown), unit) else arrayOf<Any>(label, kotlin.math.abs(shown))),
        )
        // Min height, not fixed: with a large font the label may wrap and must not be clipped.
        Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).clickable(onClickLabel = resetLabel) { onChange(reset); onCommit() },
            )
            Text(shown.toString() + unit, style = MaterialTheme.typography.bodySmall, softWrap = false, maxLines = 1)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            onValueChangeFinished = onCommit,
            modifier = Modifier.height(32.dp).systemGestureExclusion().semantics { contentDescription = spoken },
        )
    }
}

/** A tool in the bar: icon above its name; the icon is decorative (the name is the label). */
@Composable
fun IconToolTab(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.foundation.layout.Column(
        modifier
            .heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = selected }
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.material3.Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
    }
}

@Composable
fun ToolTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
