package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.HairCatalog
import app.lumen.editor.model.HairState
import app.lumen.editor.model.Stroke

// Pure helpers behind the hair panel and overlay, kept free of Compose so they run in plain JVM tests.

/** Amount a colour pick switches the effect on with, so a first swatch tap is visible. */
internal const val HAIR_PICK_AMOUNT = 0.85f

/** Sets colour (slot 0) or colour 2 (slot 1, gradient tips); a pick while amount is 0 turns the effect on. */
internal fun pickHairColor(s: HairState, slot: Int, color: Long): HairState {
    val picked = if (slot == 1) s.copy(color2 = color) else s.copy(color = color)
    return if (picked.amount <= 0f) picked.copy(amount = HAIR_PICK_AMOUNT) else picked
}

/** Switches the recolour mode; an unknown id leaves the state as it was. */
internal fun pickMode(s: HairState, mode: String): HairState =
    if (mode in HairCatalog.MODES && mode != s.mode) s.copy(mode = mode) else s

/** Appends a mask brush stroke (source uv); a stroke with no points changes nothing. */
internal fun addHairStroke(s: HairState, stroke: Stroke): HairState =
    if (stroke.points.isEmpty()) s else s.copy(strokes = s.strokes + stroke)

/** Drops the newest brush stroke; no-op when there is none. */
internal fun removeLastHairStroke(s: HairState): HairState =
    if (s.strokes.isEmpty()) s else s.copy(strokes = s.strokes.dropLast(1))
