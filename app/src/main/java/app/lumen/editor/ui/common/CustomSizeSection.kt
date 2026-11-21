package app.lumen.editor.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.engine.ExportSizing
import app.lumen.editor.engine.SizeUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Exact-size choices of the Save dialog (13 E3); sizes are kept in pixels, the text fields show them in [unit]. */
class CustomSize(private val aspect: Float, startWidth: Int) {
    var enabled by mutableStateOf(false)
    var unit by mutableStateOf(SizeUnit.Px); private set
    var dpi by mutableIntStateOf(300); private set
    var locked by mutableStateOf(true)
    var widthPx by mutableIntStateOf(startWidth.coerceIn(1, ExportSizing.MAX_SIDE)); private set
    var heightPx by mutableIntStateOf(ExportSizing.otherSide(startWidth, aspect, widthGiven = true)); private set
    var widthText by mutableStateOf(format(widthPx)); private set
    var heightText by mutableStateOf(format(heightPx)); private set
    var dpiText by mutableStateOf("300"); private set
    var maxKbText by mutableStateOf(""); private set

    val maxKb get() = maxKbText.toIntOrNull()?.coerceIn(0, 100_000) ?: 0

    private fun format(px: Int): String {
        val v = ExportSizing.fromPx(px, unit, dpi)
        return when (unit) {
            SizeUnit.Px -> px.toString()
            SizeUnit.Mm -> String.format(Locale.ROOT, "%.1f", v)
            SizeUnit.Cm -> String.format(Locale.ROOT, "%.2f", v)
        }
    }

    private fun parse(text: String): Float? = text.replace(',', '.').toFloatOrNull()?.takeIf { it > 0f }

    fun setWidth(text: String) {
        widthText = text
        val v = parse(text) ?: return
        widthPx = ExportSizing.toPx(v, unit, dpi)
        if (locked) { heightPx = ExportSizing.otherSide(widthPx, aspect, widthGiven = true); heightText = format(heightPx) }
    }

    fun setHeight(text: String) {
        heightText = text
        val v = parse(text) ?: return
        heightPx = ExportSizing.toPx(v, unit, dpi)
        if (locked) { widthPx = ExportSizing.otherSide(heightPx, aspect, widthGiven = false); widthText = format(widthPx) }
    }

    fun changeUnit(u: SizeUnit) {
        unit = u
        widthText = format(widthPx)
        heightText = format(heightPx)
    }

    /** A new DPI keeps the physical size in mm / cm (so the pixels change) and the pixels in px mode. */
    fun setDpi(text: String) {
        dpiText = text
        val d = text.toIntOrNull()?.takeIf { it in 1..2400 } ?: return
        val w = parse(widthText)
        val h = parse(heightText)
        dpi = d
        if (unit != SizeUnit.Px && w != null && h != null) {
            widthPx = ExportSizing.toPx(w, unit, d)
            heightPx = ExportSizing.toPx(h, unit, d)
        }
    }

    fun setMaxKb(text: String) { maxKbText = text.filter { it.isDigit() }.take(6) }

    fun toggleLock(on: Boolean) {
        locked = on
        if (on) { heightPx = ExportSizing.otherSide(widthPx, aspect, widthGiven = true); heightText = format(heightPx) }
    }
}

@Composable
fun CustomSizeSection(size: CustomSize, lossy: Boolean) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.size_custom), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Switch(checked = size.enabled, onCheckedChange = { size.enabled = it })
        }
        if (!size.enabled) return@Column
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SizeUnit.Px to "px", SizeUnit.Mm to "mm", SizeUnit.Cm to "cm").forEach { (u, label) ->
                FilterChip(selected = size.unit == u, onClick = { size.changeUnit(u) }, label = { Text(label) })
            }
        }
        val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(size.widthText, size::setWidth, singleLine = true, keyboardOptions = number, label = { Text(stringResource(R.string.size_width)) }, modifier = Modifier.weight(1f))
            OutlinedTextField(size.heightText, size::setHeight, singleLine = true, keyboardOptions = number, label = { Text(stringResource(R.string.size_height)) }, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.size_lock), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = size.locked, onCheckedChange = size::toggleLock)
        }
        OutlinedTextField(
            size.dpiText, size::setDpi, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            label = { Text(stringResource(R.string.size_dpi)) },
        )
        Text(stringResource(R.string.size_result, size.widthPx, size.heightPx), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        if (lossy) {
            OutlinedTextField(
                size.maxKbText, size::setMaxKb, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text(stringResource(R.string.size_max_kb)) }, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Starting width for the custom size: the chosen long side mapped onto the photo's ratio. */
fun customStartWidth(maxSide: Int, aspect: Float): Int {
    val side = maxSide.coerceAtMost(4096)
    return if (aspect >= 1f) side else (side * aspect).roundToInt().coerceAtLeast(1)
}
