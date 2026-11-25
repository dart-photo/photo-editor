package app.lumen.editor.model

import kotlinx.serialization.Serializable

/**
 * One makeup item on one face (04 §4.1). [amount] 0 = off. [style] / [finish] are ids from [MakeupCatalog]
 * ("" = the item's default). Colours are ARGB like the rest of the model; 0 = the item's default colour.
 */
@Serializable
data class MakeupItem(
    val style: String = "",
    val color: Long = 0L,
    /** Second and third colour: eyeshadow gradients, lens outer ring. 0 = derived from [color]. */
    val color2: Long = 0L,
    val color3: Long = 0L,
    val finish: String = "",
    val amount: Float = 0f,
)

/** A beauty mark or a freckle patch. Position in the face frame (FaceFrame: units of the inter-iris distance), so it follows the face. */
@Serializable
data class MakeupMole(
    val x: Float,
    val y: Float,
    /** Diameter in face-frame units: a mole ~0.04, a freckle patch ~0.5. */
    val size: Float = 0.04f,
    /** mole | freckles */
    val kind: String = "mole",
    val amount: Float = 0.8f,
)

/** All makeup of one face. Empty = no makeup at all. */
@Serializable
data class Makeup(
    /** Look (bộ trang điểm) last applied, "" = none / custom, and its overall level 0..1. */
    val look: String = "",
    val lookLevel: Float = 0f,
    val foundation: MakeupItem = MakeupItem(),
    val lips: MakeupItem = MakeupItem(),
    val blush: MakeupItem = MakeupItem(),
    val contour: MakeupItem = MakeupItem(),
    val highlight: MakeupItem = MakeupItem(),
    val brows: MakeupItem = MakeupItem(),
    val shadow: MakeupItem = MakeupItem(),
    val liner: MakeupItem = MakeupItem(),
    val lashes: MakeupItem = MakeupItem(),
    /** Double eyelid crease (双眼皮). */
    val lid: MakeupItem = MakeupItem(),
    /** Under-eye "aegyo-sal" fold (卧蚕). */
    val aegyo: MakeupItem = MakeupItem(),
    /** Catchlight in the irises (眼神光). */
    val catchlight: MakeupItem = MakeupItem(),
    /** Coloured contact lenses (美瞳). */
    val lens: MakeupItem = MakeupItem(),
    val moles: List<MakeupMole> = emptyList(),
) {
    fun items(): List<MakeupItem> =
        listOf(foundation, lips, blush, contour, highlight, brows, shadow, liner, lashes, lid, aegyo, catchlight, lens)

    /** True when nothing would be painted. */
    fun isEmpty(): Boolean = items().none { it.amount > 0f } && moles.none { it.amount > 0f }
}

/** One makeup-pen stroke (04 §4.1 "Cọ trang điểm"). Points x0,y0,x1,y1… in SOURCE uv, so it follows the photo through crop and warps. */
@Serializable
data class MakeupStroke(
    /** color (tint, keeps the skin's light and shade) | highlight | contour | eraser (removes earlier pen strokes) */
    val pen: String = "color",
    val color: Long = 0xFFD9606AL,
    /** Fraction of the source short side, 0.005..0.15. */
    val width: Float = 0.03f,
    /** 透明度: 0..1. */
    val opacity: Float = 0.6f,
    /** 柔和: edge softness 0..1. */
    val softness: Float = 0.6f,
    /** 颗粒大小: glitter grain 0..1, 0 = no glitter. */
    val grain: Float = 0f,
    val points: List<Float> = emptyList(),
)

/** Makeup pen strokes; they do not need a detected face. Per-face makeup lives in FaceEdit.makeup. */
@Serializable
data class MakeupState(val strokes: List<MakeupStroke> = emptyList())

/**
 * Ids of every style / finish and the default colours, shared by the bake (engine) and the panel (labels live in the UI).
 * The first entry of each style list is the default used when an item's style is "".
 */
object MakeupCatalog {
    val LIP_FINISHES = listOf("matte", "gloss", "shimmer", "ombre", "pearl", "glitter")
    val BLUSH_STYLES = listOf("apple", "wide", "lifted")
    val CONTOUR_STYLES = listOf("cheek", "nose", "jaw", "full")
    val HIGHLIGHT_STYLES = listOf("cheek", "nose", "chin", "full")
    val BROW_STYLES = listOf("natural", "straight", "arched", "soft")
    val SHADOW_STYLES = listOf("lid", "crease", "smoky", "outer")
    val SHADOW_FINISHES = listOf("matte", "shimmer", "pearl", "glitter")
    val HIGHLIGHT_FINISHES = listOf("soft", "shimmer", "pearl", "glitter")
    val AEGYO_FINISHES = listOf("soft", "pearl", "glitter")
    val LINER_STYLES = listOf("thin", "wing", "cat", "down")
    val LASH_STYLES = listOf("natural", "long", "dense", "doll")
    val LID_STYLES = listOf("narrow", "wide")
    val AEGYO_STYLES = listOf("natural")
    val CATCHLIGHT_STYLES = listOf("dot", "double", "star", "window", "heart")
    val LENS_STYLES = listOf("solid", "ring", "sun", "gradient")

    val FOUNDATION_COLORS = listOf(0xFFF3D9C8L, 0xFFEBC9AFL, 0xFFDDB393L, 0xFFC99A76L, 0xFFA87756L)
    val LIP_COLORS = listOf(0xFFC0303AL, 0xFFD9606AL, 0xFFE5867BL, 0xFFB5475AL, 0xFF8E2A3BL, 0xFFE07A5FL, 0xFFC46A86L, 0xFF9C4A3EL)
    val BLUSH_COLORS = listOf(0xFFF08A96L, 0xFFF4A07FL, 0xFFE57AA0L, 0xFFD98A7AL, 0xFFC97B9EL)
    val CONTOUR_COLORS = listOf(0xFF6B4A3AL, 0xFF7D5B48L, 0xFF5A4038L)
    val HIGHLIGHT_COLORS = listOf(0xFFFFF4E6L, 0xFFFFF0F0L, 0xFFFFEBC8L)
    val BROW_COLORS = listOf(0xFF3B2A22L, 0xFF5A4031L, 0xFF7A5A44L, 0xFF2E2622L, 0xFF8A6A50L)
    val SHADOW_COLORS = listOf(0xFFC98B6BL, 0xFFB86B6BL, 0xFF8E6A9EL, 0xFF6B4E3DL, 0xFFD9A066L, 0xFF4A4A5AL, 0xFFE0A0A8L, 0xFF7A8A5AL)
    val LINER_COLORS = listOf(0xFF151515L, 0xFF3B2A22L, 0xFF2A3A6AL)
    val LASH_COLORS = listOf(0xFF101010L, 0xFF3B2A22L)
    val LENS_COLORS = listOf(0xFF6B4A3AL, 0xFF8A6A50L, 0xFF5A6E8AL, 0xFF6A8A5AL, 0xFF8A7AA0L, 0xFF404040L)
    val CATCHLIGHT_COLORS = listOf(0xFFFFFFFFL)
    val MOLE_COLOR = 0xFF4A3026L
}
