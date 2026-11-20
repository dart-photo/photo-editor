package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.FilterLayer
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.MaskedRegion

/** Stacked filters after the main one; 5 filters in total (01 §1.8). */
const val MAX_STACKED = 4

fun canStack(f: FilterState): Boolean = f.id != "none" && f.stack.size < MAX_STACKED

/** Appends [id] after the chain; a no-op without a main filter, for "none", or at the limit. */
fun addStacked(f: FilterState, id: String): FilterState =
    if (id == "none" || !canStack(f)) f else f.copy(stack = f.stack + FilterLayer(id))

fun removeStacked(f: FilterState, index: Int): FilterState =
    if (index !in f.stack.indices) f else f.copy(stack = f.stack.filterIndexed { i, _ -> i != index })

fun setStackedIntensity(f: FilterState, index: Int, v: Float): FilterState =
    if (index !in f.stack.indices) f
    else f.copy(stack = f.stack.mapIndexed { i, l -> if (i == index) l.copy(intensity = v.coerceIn(0f, 1f)) else l })

/** Picks a new main filter; "none" also drops the stack, which has nothing to follow. */
fun setMainFilter(f: FilterState, id: String): FilterState =
    if (id == "none") f.copy(id = id, stack = emptyList()) else f.copy(id = id)

/** A region whose only job is to take the filter off (strength −1, no other adjustment). */
private fun MaskedRegion.isFilterOnly(kind: String, invert: Boolean): Boolean =
    this.kind == kind && this.invert == invert && filter == -1f &&
        exposure == 0f && contrast == 0f && highlights == 0f && shadows == 0f &&
        saturation == 0f && temperature == 0f && tint == 0f && clarity == 0f

/** Result of [ensureFilterRegion]: the new list and the region's index, or null when the list is full. */
data class RegionPick(val regions: List<MaskedRegion>, val index: Int)

/**
 * Finds (or appends) a filter-removing region: a brush (the "remove filter" brush) or the subject / background
 * of the cutout mask. Returns null when a new one is needed but [MaskedRegion.MAX] is reached.
 */
fun ensureFilterRegion(regions: List<MaskedRegion>, kind: String, invert: Boolean = false): RegionPick? {
    val at = regions.indexOfFirst { it.isFilterOnly(kind, invert) }
    if (at >= 0) return RegionPick(regions, at)
    if (regions.size >= MaskedRegion.MAX) return null
    return RegionPick(regions + MaskedRegion(kind = kind, invert = invert, filter = -1f), regions.size)
}
