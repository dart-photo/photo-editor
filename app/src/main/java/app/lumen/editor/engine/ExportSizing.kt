package app.lumen.editor.engine

import kotlin.math.roundToInt

enum class SizeUnit { Px, Mm, Cm }

/** Save-dialog sizing (13 E3): px / mm / cm at a DPI, locked ratio, and the JPEG quality that fits a byte budget. Pure. */
object ExportSizing {
    /** Longest side the editor can render (GL texture limit used by export). */
    const val MAX_SIDE = 8192
    private const val MM_PER_INCH = 25.4f

    private fun mmPerUnit(unit: SizeUnit) = when (unit) {
        SizeUnit.Px -> 0f
        SizeUnit.Mm -> 1f
        SizeUnit.Cm -> 10f
    }

    /** [value] in [unit] as pixels at [dpi], 1..[MAX_SIDE]. */
    fun toPx(value: Float, unit: SizeUnit, dpi: Int): Int {
        if (!value.isFinite() || value <= 0f) return 1
        val px = if (unit == SizeUnit.Px) value else value * mmPerUnit(unit) / MM_PER_INCH * dpi.coerceAtLeast(1)
        return px.roundToInt().coerceIn(1, MAX_SIDE)
    }

    /** Pixels as a length in [unit] at [dpi]. */
    fun fromPx(px: Int, unit: SizeUnit, dpi: Int): Float =
        if (unit == SizeUnit.Px) px.toFloat() else px * MM_PER_INCH / dpi.coerceAtLeast(1) / mmPerUnit(unit)

    /** With the ratio locked: the height for a given width ([widthGiven]) or the width for a given height; [aspect] = w / h. */
    fun otherSide(side: Int, aspect: Float, widthGiven: Boolean): Int {
        val a = if (aspect.isFinite() && aspect > 0f) aspect else 1f
        return (if (widthGiven) side / a else side * a).roundToInt().coerceIn(1, MAX_SIDE)
    }

    /**
     * Highest quality in [min]..[max] whose encoded size ([sizeAt]) is at most [maxBytes], by binary search
     * (size grows with quality); [min] when even that is too big, so a hopeless budget still saves.
     */
    fun fitQuality(maxBytes: Long, min: Int = 10, max: Int = 100, sizeAt: (Int) -> Long): Int {
        var lo = min
        var hi = max
        var best = min
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (sizeAt(mid) <= maxBytes) { best = mid; lo = mid + 1 } else hi = mid - 1
        }
        return best
    }
}
