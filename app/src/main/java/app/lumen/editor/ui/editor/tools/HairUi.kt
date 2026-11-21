package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.CloneState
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

/** Default style amount (13 B10 `amount: 0..1 [0.6]`). */
internal const val HAIR_STYLE_AMOUNT = 0.6f

/** Picks a hair style; tapping the picked one again turns styles off. A zero amount comes back at the default. Unknown ids: no-op. */
internal fun pickHairStyle(s: HairState, style: String): HairState {
    if (style !in HairCatalog.STYLES) return s
    if (s.style == style) return s.copy(style = "none")
    return s.copy(style = style, styleAmount = if (s.styleAmount > 0f) s.styleAmount else HAIR_STYLE_AMOUNT)
}

/** True when the photo has any grow-hair stroke (13 B12). */
internal fun hasGrowStrokes(c: CloneState): Boolean = c.strokes.any { it.mode == "hair" }

/** Drops the newest grow-hair stroke, leaving clone / heal strokes alone; no-op when there is none. */
internal fun removeLastGrowStroke(c: CloneState): CloneState {
    val i = c.strokes.indexOfLast { it.mode == "hair" }
    return if (i < 0) c else c.copy(strokes = c.strokes.filterIndexed { k, _ -> k != i })
}
