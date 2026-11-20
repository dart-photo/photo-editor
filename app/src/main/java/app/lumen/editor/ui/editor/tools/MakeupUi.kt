package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupMole
import app.lumen.editor.model.MakeupState
import app.lumen.editor.model.MakeupStroke

// Pure helpers behind the makeup panel and overlay, kept free of Compose so they run in plain JVM tests.

/** Panel groups, in tab order. Item groups carry their catalog ids with Vietnamese labels; [get] / [set] reach the item on [Makeup]. */
enum class MakeupGroup(
    val label: String,
    internal val styles: List<Pair<String, String>> = emptyList(),
    internal val colors: List<Long> = emptyList(),
    internal val finishes: List<Pair<String, String>> = emptyList(),
    /** Labels of the colour slots (item.color, color2, color3); empty = one colour. */
    internal val slots: List<String> = emptyList(),
    internal val get: ((Makeup) -> MakeupItem)? = null,
    internal val set: ((Makeup, MakeupItem) -> Makeup)? = null,
) {
    Looks("Bộ trang điểm"),
    Foundation("Nền", colors = MakeupCatalog.FOUNDATION_COLORS, get = { it.foundation }, set = { m, i -> m.copy(foundation = i) }),
    Lips(
        "Son", colors = MakeupCatalog.LIP_COLORS,
        finishes = listOf("matte" to "Lì", "gloss" to "Bóng", "shimmer" to "Nhũ", "ombre" to "Ombré"),
        get = { it.lips }, set = { m, i -> m.copy(lips = i) },
    ),
    Blush(
        "Má hồng", styles = listOf("apple" to "Táo má", "wide" to "Ngang", "lifted" to "Chéo lên"), colors = MakeupCatalog.BLUSH_COLORS,
        get = { it.blush }, set = { m, i -> m.copy(blush = i) },
    ),
    Contour(
        "Tạo khối", styles = listOf("cheek" to "Gò má", "nose" to "Sống mũi", "jaw" to "Hàm", "full" to "Toàn mặt"), colors = MakeupCatalog.CONTOUR_COLORS,
        get = { it.contour }, set = { m, i -> m.copy(contour = i) },
    ),
    Highlight(
        "Bắt sáng", styles = listOf("cheek" to "Gò má", "nose" to "Sống mũi", "chin" to "Cằm", "full" to "Toàn mặt"), colors = MakeupCatalog.HIGHLIGHT_COLORS,
        get = { it.highlight }, set = { m, i -> m.copy(highlight = i) },
    ),
    Brows(
        "Lông mày", styles = listOf("natural" to "Tự nhiên", "straight" to "Thẳng", "arched" to "Cong", "soft" to "Mềm"), colors = MakeupCatalog.BROW_COLORS,
        get = { it.brows }, set = { m, i -> m.copy(brows = i) },
    ),
    Shadow(
        "Phấn mắt", styles = listOf("lid" to "Một màu", "crease" to "Nếp mí", "smoky" to "Khói", "outer" to "Đuôi mắt"), colors = MakeupCatalog.SHADOW_COLORS,
        finishes = listOf("matte" to "Lì", "shimmer" to "Nhũ"), slots = listOf("Màu 1", "Màu 2", "Màu 3"),
        get = { it.shadow }, set = { m, i -> m.copy(shadow = i) },
    ),
    Liner(
        "Kẻ mắt", styles = listOf("thin" to "Mảnh", "wing" to "Đuôi dài", "cat" to "Mắt mèo", "down" to "Đuôi cụp"), colors = MakeupCatalog.LINER_COLORS,
        get = { it.liner }, set = { m, i -> m.copy(liner = i) },
    ),
    Lashes(
        "Mi", styles = listOf("natural" to "Tự nhiên", "long" to "Dài", "dense" to "Dày", "doll" to "Búp bê"), colors = MakeupCatalog.LASH_COLORS,
        get = { it.lashes }, set = { m, i -> m.copy(lashes = i) },
    ),
    Lid("Mí đôi", styles = listOf("narrow" to "Hẹp", "wide" to "Rộng"), get = { it.lid }, set = { m, i -> m.copy(lid = i) }),
    Aegyo("Bọng mắt", styles = listOf("natural" to "Tự nhiên"), get = { it.aegyo }, set = { m, i -> m.copy(aegyo = i) }),
    Catchlight(
        "Đèn mắt", styles = listOf("dot" to "Chấm", "double" to "Đôi", "star" to "Sao", "window" to "Cửa sổ", "heart" to "Tim"),
        get = { it.catchlight }, set = { m, i -> m.copy(catchlight = i) },
    ),
    Lens(
        "Lens", styles = listOf("solid" to "Một màu", "ring" to "Viền", "sun" to "Tia nắng", "gradient" to "Chuyển màu"), colors = MakeupCatalog.LENS_COLORS,
        slots = listOf("Màu chính", "Màu viền"), get = { it.lens }, set = { m, i -> m.copy(lens = i) },
    ),
    Moles("Nốt ruồi"),
    Pen("Cọ"),
}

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
class MakeupLookDef(val id: String, val label: String, internal val makeup: Makeup)

private fun item(style: String = "", color: Long = 0L, finish: String = "", amount: Float) =
    MakeupItem(style = style, color = color, finish = finish, amount = amount)

val MAKEUP_LOOKS: List<MakeupLookDef> = MakeupCatalog.let { c ->
    listOf(
        // Light everyday: skin tone, a soft coral lip, a touch of colour on the cheeks.
        MakeupLookDef(
            "natural", "Tự nhiên",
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
            "sweet", "Ngọt ngào",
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
            "peach", "Đào",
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
            "classic", "Đỏ cổ điển",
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
            "smoky", "Khói",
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
            "fresh", "Trong trẻo",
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

internal val PEN_TYPES = listOf("color" to "Màu", "highlight" to "Bắt sáng", "contour" to "Tạo khối", "eraser" to "Tẩy")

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
