package app.lumen.editor.ui.editor.tools

import androidx.annotation.StringRes
import app.lumen.editor.R
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupMole
import app.lumen.editor.model.MakeupState
import app.lumen.editor.model.MakeupStroke

// Pure helpers behind the makeup panel and overlay, kept free of Compose so they run in plain JVM tests.

/** Panel groups, in tab order. Item groups carry their catalog ids with string-resource labels; [get] / [set] reach the item on [Makeup]. */
enum class MakeupGroup(
    @StringRes val label: Int,
    internal val styles: List<Pair<String, Int>> = emptyList(),
    internal val colors: List<Long> = emptyList(),
    internal val finishes: List<Pair<String, Int>> = emptyList(),
    /** String-resource labels of the colour slots (item.color, color2, color3); empty = one colour. */
    internal val slots: List<Int> = emptyList(),
    internal val get: ((Makeup) -> MakeupItem)? = null,
    internal val set: ((Makeup, MakeupItem) -> Makeup)? = null,
) {
    Looks(R.string.tb_makeup_g_looks),
    Foundation(R.string.tb_makeup_g_foundation, colors = MakeupCatalog.FOUNDATION_COLORS, get = { it.foundation }, set = { m, i -> m.copy(foundation = i) }),
    Lips(
        R.string.tb_makeup_g_lips, colors = MakeupCatalog.LIP_COLORS,
        finishes = listOf("matte" to R.string.tb_makeup_f_matte, "gloss" to R.string.tb_makeup_f_gloss, "shimmer" to R.string.tb_makeup_f_shimmer, "ombre" to R.string.tb_makeup_f_ombre, "pearl" to R.string.tb_makeup_f_pearl, "glitter" to R.string.tb_makeup_f_glitter),
        get = { it.lips }, set = { m, i -> m.copy(lips = i) },
    ),
    Blush(
        R.string.tb_makeup_g_blush, styles = listOf("apple" to R.string.tb_makeup_s_apple, "wide" to R.string.tb_makeup_s_wide, "lifted" to R.string.tb_makeup_s_lifted), colors = MakeupCatalog.BLUSH_COLORS,
        get = { it.blush }, set = { m, i -> m.copy(blush = i) },
    ),
    Contour(
        R.string.tb_makeup_g_contour, styles = listOf("cheek" to R.string.tb_makeup_s_cheek, "nose" to R.string.tb_makeup_s_nose, "jaw" to R.string.tb_makeup_s_jaw, "full" to R.string.tb_makeup_s_full), colors = MakeupCatalog.CONTOUR_COLORS,
        get = { it.contour }, set = { m, i -> m.copy(contour = i) },
    ),
    Highlight(
        R.string.tb_makeup_g_highlight, styles = listOf("cheek" to R.string.tb_makeup_s_cheek, "nose" to R.string.tb_makeup_s_nose, "chin" to R.string.tb_makeup_s_chin, "full" to R.string.tb_makeup_s_full), colors = MakeupCatalog.HIGHLIGHT_COLORS,
        finishes = listOf("soft" to R.string.tb_makeup_f_soft, "shimmer" to R.string.tb_makeup_f_shimmer, "pearl" to R.string.tb_makeup_f_pearl, "glitter" to R.string.tb_makeup_f_glitter),
        get = { it.highlight }, set = { m, i -> m.copy(highlight = i) },
    ),
    Brows(
        R.string.tb_makeup_g_brows, styles = listOf("natural" to R.string.tb_makeup_s_natural, "straight" to R.string.tb_makeup_s_straight, "arched" to R.string.tb_makeup_s_arched, "soft" to R.string.tb_makeup_s_soft), colors = MakeupCatalog.BROW_COLORS,
        get = { it.brows }, set = { m, i -> m.copy(brows = i) },
    ),
    Shadow(
        R.string.tb_makeup_g_shadow, styles = listOf("lid" to R.string.tb_solid, "crease" to R.string.tb_makeup_s_crease, "smoky" to R.string.tb_makeup_s_smoky, "outer" to R.string.tb_makeup_s_outer), colors = MakeupCatalog.SHADOW_COLORS,
        finishes = listOf("matte" to R.string.tb_makeup_f_matte, "shimmer" to R.string.tb_makeup_f_shimmer, "pearl" to R.string.tb_makeup_f_pearl, "glitter" to R.string.tb_makeup_f_glitter), slots = listOf(R.string.tb_makeup_slot1, R.string.tb_makeup_slot2, R.string.tb_makeup_slot3),
        get = { it.shadow }, set = { m, i -> m.copy(shadow = i) },
    ),
    Liner(
        R.string.tb_makeup_g_liner, styles = listOf("thin" to R.string.tb_makeup_s_thin, "wing" to R.string.tb_makeup_s_wing, "cat" to R.string.tb_makeup_s_cat, "down" to R.string.tb_makeup_s_down), colors = MakeupCatalog.LINER_COLORS,
        get = { it.liner }, set = { m, i -> m.copy(liner = i) },
    ),
    Lashes(
        R.string.tb_makeup_g_lashes, styles = listOf("natural" to R.string.tb_makeup_s_natural, "long" to R.string.tb_makeup_s_long, "dense" to R.string.tb_makeup_s_dense, "doll" to R.string.tb_makeup_s_doll), colors = MakeupCatalog.LASH_COLORS,
        get = { it.lashes }, set = { m, i -> m.copy(lashes = i) },
    ),
    Lid(R.string.tb_makeup_g_lid, styles = listOf("narrow" to R.string.tb_makeup_s_narrow, "wide" to R.string.tb_makeup_s_lid_wide), get = { it.lid }, set = { m, i -> m.copy(lid = i) }),
    Aegyo(
        R.string.tb_makeup_g_aegyo, styles = listOf("natural" to R.string.tb_makeup_s_natural),
        finishes = listOf("soft" to R.string.tb_makeup_f_soft, "pearl" to R.string.tb_makeup_f_pearl, "glitter" to R.string.tb_makeup_f_glitter), get = { it.aegyo }, set = { m, i -> m.copy(aegyo = i) }),
    Catchlight(
        R.string.tb_makeup_g_catchlight, styles = listOf("dot" to R.string.tb_makeup_s_dot, "double" to R.string.tb_makeup_s_double, "star" to R.string.tb_star, "window" to R.string.tb_makeup_s_window, "heart" to R.string.tb_heart),
        get = { it.catchlight }, set = { m, i -> m.copy(catchlight = i) },
    ),
    Lens(
        R.string.tb_makeup_g_lens, styles = listOf("solid" to R.string.tb_solid, "ring" to R.string.tb_makeup_s_ring, "sun" to R.string.tb_makeup_s_sun, "gradient" to R.string.tb_gradient), colors = MakeupCatalog.LENS_COLORS,
        slots = listOf(R.string.tb_makeup_slot_main, R.string.tb_makeup_slot_ring), get = { it.lens }, set = { m, i -> m.copy(lens = i) },
    ),
    Moles(R.string.tb_makeup_g_moles),
    Pen(R.string.tb_brush),
}

/** Groups the makeup panel offers: in male mode (13 B8) only foundation, contour and brows, plus the pen (a free brush, not face makeup). */
internal fun makeupGroups(male: Boolean): List<MakeupGroup> =
    if (male) listOf(MakeupGroup.Foundation, MakeupGroup.Contour, MakeupGroup.Brows, MakeupGroup.Pen) else MakeupGroup.entries

/** The panel / overlay state shared across both, hoisted in the editor screen. */
data class MakeupUi(
    val group: MakeupGroup = MakeupGroup.Looks,
    /** Colour slot being edited (eyeshadow 0..2, lens 0..1). */
    val slot: Int = 0,
    /** Pen settings; the points stay empty, strokes are made from it. */
    val pen: MakeupStroke = MakeupStroke(),
    /** Index of the selected mole of the selected face. */
    val mole: Int? = null,
    /** The eyedropper is armed: the next tap on the photo picks a colour. */
    val picking: Boolean = false,
)

/** Without a detected face only the pen works. */
internal fun MakeupUi.activeGroup(hasFaces: Boolean): MakeupGroup = if (hasFaces) group else MakeupGroup.Pen

internal enum class OverlayMode { Faces, Pick, Pen, Mole }

/** What a touch on the photo does in the makeup tool. */
internal fun overlayMode(group: MakeupGroup, picking: Boolean, faceUsable: Boolean, moleSelected: Boolean): OverlayMode = when {
    picking && (group == MakeupGroup.Pen || faceUsable) -> OverlayMode.Pick
    group == MakeupGroup.Pen -> OverlayMode.Pen
    group == MakeupGroup.Moles && faceUsable && moleSelected -> OverlayMode.Mole
    else -> OverlayMode.Faces
}

/** A look: a full [makeup] at level 1, our own combination of catalog styles and colours. */
class MakeupLookDef(val id: String, @StringRes val label: Int, internal val makeup: Makeup)

private fun item(style: String = "", color: Long = 0L, finish: String = "", amount: Float) =
    MakeupItem(style = style, color = color, finish = finish, amount = amount)

val MAKEUP_LOOKS: List<MakeupLookDef> = MakeupCatalog.let { c ->
    listOf(
        // Light everyday: skin tone, a soft coral lip, a touch of colour on the cheeks.
        MakeupLookDef(
            "natural", R.string.tb_makeup_s_natural,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[1], amount = 0.4f),
                lips = item(color = c.LIP_COLORS[2], finish = "matte", amount = 0.45f),
                blush = item("apple", c.BLUSH_COLORS[1], amount = 0.4f),
                brows = item("natural", c.BROW_COLORS[1], amount = 0.5f),
                lashes = item("natural", c.LASH_COLORS[1], amount = 0.4f),
            ),
        ),
        // Pink and glossy: rose lip gloss, high apple blush, shimmery pink lids, doll lashes.
        MakeupLookDef(
            "sweet", R.string.tb_makeup_look_sweet,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[0], amount = 0.4f),
                lips = item(color = c.LIP_COLORS[1], finish = "gloss", amount = 0.6f),
                blush = item("apple", c.BLUSH_COLORS[0], amount = 0.6f),
                highlight = item("cheek", c.HIGHLIGHT_COLORS[1], amount = 0.4f),
                brows = item("soft", c.BROW_COLORS[2], amount = 0.5f),
                shadow = item("lid", c.SHADOW_COLORS[6], "shimmer", 0.5f),
                lashes = item("doll", c.LASH_COLORS[1], amount = 0.5f),
                aegyo = item("natural", amount = 0.5f),
                catchlight = item("dot", amount = 0.6f),
            ),
        ),
        // Warm: peach lip, wide blush, golden crease, soft brows.
        MakeupLookDef(
            "peach", R.string.tb_makeup_look_peach,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[1], amount = 0.4f),
                lips = item(color = c.LIP_COLORS[5], finish = "matte", amount = 0.55f),
                blush = item("wide", c.BLUSH_COLORS[1], amount = 0.6f),
                highlight = item("cheek", c.HIGHLIGHT_COLORS[2], amount = 0.35f),
                brows = item("soft", c.BROW_COLORS[2], amount = 0.5f),
                shadow = item("crease", c.SHADOW_COLORS[4], amount = 0.5f),
                lashes = item("natural", c.LASH_COLORS[1], amount = 0.4f),
            ),
        ),
        // Evening: strong red lip, arched brows, winged liner, dense lashes.
        MakeupLookDef(
            "classic", R.string.tb_makeup_look_classic,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[1], amount = 0.5f),
                lips = item(color = c.LIP_COLORS[0], finish = "matte", amount = 0.85f),
                blush = item("lifted", c.BLUSH_COLORS[3], amount = 0.3f),
                contour = item("cheek", c.CONTOUR_COLORS[0], amount = 0.3f),
                brows = item("arched", c.BROW_COLORS[0], amount = 0.7f),
                shadow = item("lid", c.SHADOW_COLORS[3], amount = 0.3f),
                liner = item("wing", c.LINER_COLORS[0], amount = 0.8f),
                lashes = item("dense", c.LASH_COLORS[0], amount = 0.6f),
            ),
        ),
        // Night: charcoal smoky eye, cat liner, a muted berry lip, contour.
        MakeupLookDef(
            "smoky", R.string.tb_makeup_s_smoky,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[1], amount = 0.4f),
                lips = item(color = c.LIP_COLORS[4], finish = "matte", amount = 0.5f),
                contour = item("full", c.CONTOUR_COLORS[1], amount = 0.4f),
                brows = item("straight", c.BROW_COLORS[3], amount = 0.6f),
                shadow = item("smoky", c.SHADOW_COLORS[5], amount = 0.8f),
                liner = item("cat", c.LINER_COLORS[0], amount = 0.8f),
                lashes = item("dense", c.LASH_COLORS[0], amount = 0.7f),
            ),
        ),
        // Dewy: sheer gloss, light highlight all over, a double lid, bright eyes.
        MakeupLookDef(
            "fresh", R.string.tb_makeup_look_fresh,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[0], amount = 0.3f),
                lips = item(color = c.LIP_COLORS[1], finish = "gloss", amount = 0.45f),
                blush = item("apple", c.BLUSH_COLORS[2], amount = 0.4f),
                highlight = item("full", c.HIGHLIGHT_COLORS[0], amount = 0.4f),
                brows = item("natural", c.BROW_COLORS[2], amount = 0.4f),
                lid = item("narrow", amount = 0.4f),
                lashes = item("natural", c.LASH_COLORS[1], amount = 0.3f),
                aegyo = item("natural", amount = 0.4f),
                catchlight = item("dot", amount = 0.5f),
            ),
        ),
        // Nhũ hồng: pink pearl lids, highlight and lips, rosy blush, glossy under-eye.
        MakeupLookDef(
            "pink_pearl", R.string.tb_makeup_look_pink_pearl,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[0], amount = 0.35f),
                lips = item(color = c.LIP_COLORS[6], finish = "pearl", amount = 0.6f),
                blush = item("apple", c.BLUSH_COLORS[0], amount = 0.55f),
                highlight = item("full", c.HIGHLIGHT_COLORS[1], "pearl", 0.6f),
                brows = item("soft", c.BROW_COLORS[2], amount = 0.45f),
                shadow = item("lid", c.SHADOW_COLORS[6], "pearl", 0.7f),
                lashes = item("long", c.LASH_COLORS[1], amount = 0.45f),
                aegyo = item("natural", finish = "pearl", amount = 0.6f),
                catchlight = item("dot", amount = 0.5f),
            ),
        ),
        // Kim tuyến: glitter lids, under-eye glitter, glitter gloss, winged liner.
        MakeupLookDef(
            "glitter", R.string.tb_makeup_look_glitter,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[1], amount = 0.4f),
                lips = item(color = c.LIP_COLORS[1], finish = "glitter", amount = 0.6f),
                blush = item("lifted", c.BLUSH_COLORS[2], amount = 0.45f),
                highlight = item("cheek", c.HIGHLIGHT_COLORS[0], "glitter", 0.5f),
                brows = item("natural", c.BROW_COLORS[1], amount = 0.5f),
                shadow = item("lid", c.SHADOW_COLORS[4], "glitter", 0.8f),
                liner = item("wing", c.LINER_COLORS[0], amount = 0.6f),
                lashes = item("dense", c.LASH_COLORS[0], amount = 0.55f),
                aegyo = item("natural", finish = "glitter", amount = 0.7f),
            ),
        ),
        // Douyin: soft pink shimmer lids, sparkling under-eye, gradient lips, high blush, doll lashes, bright eyes.
        MakeupLookDef(
            "douyin", R.string.tb_makeup_look_douyin,
            Makeup(
                foundation = item(color = c.FOUNDATION_COLORS[0], amount = 0.45f),
                lips = item(color = c.LIP_COLORS[0], finish = "ombre", amount = 0.7f),
                blush = item("lifted", c.BLUSH_COLORS[0], amount = 0.6f),
                contour = item("nose", c.CONTOUR_COLORS[1], amount = 0.3f),
                highlight = item("nose", c.HIGHLIGHT_COLORS[1], "shimmer", 0.5f),
                brows = item("straight", c.BROW_COLORS[2], amount = 0.5f),
                shadow = item("crease", c.SHADOW_COLORS[6], "shimmer", 0.6f),
                liner = item("down", c.LINER_COLORS[0], amount = 0.5f),
                lashes = item("doll", c.LASH_COLORS[0], amount = 0.6f),
                aegyo = item("natural", finish = "glitter", amount = 0.8f),
                catchlight = item("star", amount = 0.6f),
                lens = item("gradient", c.LENS_COLORS[0], amount = 0.4f),
            ),
        ),
    )
}

private val EMPTY_ITEM = MakeupItem()

private fun clamp01(v: Float): Float = if (v.isNaN()) 0f else v.coerceIn(0f, 1f)

/** Sets every item from the look [id] scaled by [level] (0..1), keeps moles and stores look / lookLevel. Unknown id = unchanged. */
internal fun applyLook(m: Makeup, id: String, level: Float): Makeup {
    val look = MAKEUP_LOOKS.firstOrNull { it.id == id } ?: return m
    val l = clamp01(level)
    var out = clearItems(m)
    for (g in MakeupGroup.entries) {
        val get = g.get ?: continue
        val src = get(look.makeup)
        out = g.set!!(out, src.copy(amount = src.amount * l))
    }
    return out.copy(look = id, lookLevel = l)
}

/** "Bỏ trang điểm": every item off, moles kept. */
internal fun clearItems(m: Makeup): Makeup {
    var out = m.copy(look = "", lookLevel = 0f)
    for (g in MakeupGroup.entries) g.set?.let { out = it(out, EMPTY_ITEM) }
    return out
}

/** Copies makeup only (not beauty values) from [from] onto each edit — "Áp cho tất cả" in the makeup tool. */
internal fun applyMakeupToAll(edits: List<FaceEdit>, from: Makeup): List<FaceEdit> = edits.map { it.copy(makeup = from) }

/** Makeup of the face with [index], empty when it has no edit yet. */
internal fun faceMakeup(edits: List<FaceEdit>, index: Int): Makeup = edits.firstOrNull { it.index == index }?.makeup ?: Makeup()

// A hand edit makes the makeup custom, so the look name and level no longer describe it.
private fun custom(m: Makeup) = m.copy(look = "", lookLevel = 0f)

private fun edit(m: Makeup, g: MakeupGroup, f: (MakeupItem) -> MakeupItem): Makeup {
    val get = g.get ?: return m
    return custom(g.set!!(m, f(get(m))))
}

// So that tapping a style / colour / finish of an unused item shows something.
private fun shown(a: Float) = if (a > 0f) a else 0.6f

internal fun pickStyle(m: Makeup, g: MakeupGroup, id: String): Makeup = edit(m, g) { it.copy(style = id, amount = shown(it.amount)) }

internal fun pickFinish(m: Makeup, g: MakeupGroup, id: String): Makeup = edit(m, g) { it.copy(finish = id, amount = shown(it.amount)) }

/** Sets the colour in [slot] (0 = main, 1 / 2 = second / third colour of eyeshadow or lens ring). */
internal fun pickColor(m: Makeup, g: MakeupGroup, slot: Int, argb: Long): Makeup = edit(m, g) {
    val a = shown(it.amount)
    when (slot) {
        1 -> it.copy(color2 = argb, amount = a)
        2 -> it.copy(color3 = argb, amount = a)
        else -> it.copy(color = argb, amount = a)
    }
}

internal fun setAmount(m: Makeup, g: MakeupGroup, v: Float): Makeup = edit(m, g) { it.copy(amount = clamp01(v)) }

/** The colour shown for [slot]: 0 means "default", which for slot 0 is the first catalog colour. */
internal fun slotColor(item: MakeupItem, slot: Int, palette: List<Long>): Long = when (slot) {
    1 -> item.color2
    2 -> item.color3
    else -> if (item.color == 0L) palette.firstOrNull() ?: 0L else item.color
}

// Mole: a small mark on the cheek; freckles: a patch across the nose and cheeks (frame units).
internal fun addMole(m: Makeup, kind: String): Makeup =
    m.copy(moles = m.moles + if (kind == "freckles") MakeupMole(0f, 0.45f, 0.9f, "freckles") else MakeupMole(0.35f, 0.75f, 0.04f, "mole"))

internal fun updateMole(m: Makeup, i: Int, f: (MakeupMole) -> MakeupMole): Makeup =
    if (i !in m.moles.indices) m else m.copy(moles = m.moles.mapIndexed { k, mole -> if (k == i) f(mole) else mole })

/** Moves mole [i] to frame (x, y); NaN or a bad index = unchanged. */
internal fun moveMole(m: Makeup, i: Int, x: Float, y: Float): Makeup =
    if (x.isNaN() || y.isNaN()) m else updateMole(m, i) { it.copy(x = x.coerceIn(-3f, 3f), y = y.coerceIn(-3f, 3f)) }

internal fun removeMole(m: Makeup, i: Int): Makeup =
    if (i !in m.moles.indices) m else m.copy(moles = m.moles.filterIndexed { k, _ -> k != i })

/** Pen "Hoàn tác nét": drops the newest stroke, no-op when empty. */
internal fun removeLastStroke(s: MakeupState): MakeupState = if (s.strokes.isEmpty()) s else s.copy(strokes = s.strokes.dropLast(1))

internal val PEN_TYPES = listOf("color" to R.string.tb_makeup_pen_color, "highlight" to R.string.tb_makeup_g_highlight, "contour" to R.string.tb_makeup_g_contour, "eraser" to R.string.tb_eraser)

internal fun defaultPenColor(pen: String): Long = when (pen) {
    "highlight" -> MakeupCatalog.HIGHLIGHT_COLORS[0]
    "contour" -> MakeupCatalog.CONTOUR_COLORS[0]
    "eraser" -> 0xFFFFFFFFL
    else -> MakeupStroke().color
}

internal fun penPalette(pen: String): List<Long> = when (pen) {
    "highlight" -> MakeupCatalog.HIGHLIGHT_COLORS
    "contour" -> MakeupCatalog.CONTOUR_COLORS
    "eraser" -> emptyList()
    else -> MakeupCatalog.LIP_COLORS + MakeupCatalog.BLUSH_COLORS + MakeupCatalog.SHADOW_COLORS
}

internal fun setPenType(s: MakeupStroke, pen: String): MakeupStroke = s.copy(pen = pen, color = defaultPenColor(pen))

/**
 * Eyedropper: average ARGB of the (2r+1)² window around (x, y) in a [w]×[h] pixel array, clamped at the edges, alpha ignored.
 * Returns opaque ARGB.
 */
internal fun averageColor(argb: IntArray, w: Int, h: Int, x: Int, y: Int, r: Int = 2): Int {
    if (w <= 0 || h <= 0 || argb.size < w * h) return 0xFF000000.toInt()
    val x0 = (x - r).coerceIn(0, w - 1)
    val x1 = (x + r).coerceIn(0, w - 1)
    val y0 = (y - r).coerceIn(0, h - 1)
    val y1 = (y + r).coerceIn(0, h - 1)
    var sr = 0L
    var sg = 0L
    var sb = 0L
    var n = 0
    for (yy in y0..y1) for (xx in x0..x1) {
        val p = argb[yy * w + xx]
        sr += (p shr 16) and 0xFF
        sg += (p shr 8) and 0xFF
        sb += p and 0xFF
        n++
    }
    return (0xFF shl 24) or ((sr / n).toInt() shl 16) or ((sg / n).toInt() shl 8) or (sb / n).toInt()
}
