package app.lumen.editor.model

import kotlinx.serialization.Serializable

/**
 * Hair (04 §4.2). [maskId] = MaskStore id of the refined hair mask (null until the model has run).
 * [amount] 0 = no recolouring; [gloss] 0 = no shine. Colour, mode, amount and gloss are shader-only (no rebake).
 */
@Serializable
data class HairState(
    val maskId: String? = null,
    /** solid | gradient (color at the roots → color2 at the tips) | rainbow (hue wheel from roots to tips) */
    val mode: String = "solid",
    val color: Long = 0xFF8A4B2AL,
    val color2: Long = 0xFFE0B080L,
    val amount: Float = 0f,
    val gloss: Float = 0f,
    /** Mask brush in SOURCE uv: "solid" adds hair, "eraser" removes it; width = fraction of the source short side. */
    val strokes: List<Stroke> = emptyList(),
    /** 13 B10: none | curls | fluffy | straight, a warp of the hair (no generated pixels); [styleAmount] 0..1. */
    val style: String = "none",
    val styleAmount: Float = 0.6f,
    /** 13 B11: smoothing along the strands inside the hair, 0..1 (shader-only). */
    val soften: Float = 0f,
)

/** Hair colours offered by the panel, our own palette; the first one is the default. */
object HairCatalog {
    val MODES = listOf("solid", "gradient", "rainbow")
    val STYLES = listOf("curls", "fluffy", "straight")
    val COLORS = listOf(
        0xFF8A4B2AL, // chestnut
        0xFF2A1A14L, // natural black-brown
        0xFF5A3A24L, // dark brown
        0xFFB07A42L, // honey
        0xFFD8B88AL, // ash blonde
        0xFFEDE3D2L, // platinum
        0xFFA0442AL, // copper
        0xFF6E1E34L, // burgundy
        0xFFE48AAAL, // pink
        0xFF9A86C8L, // lavender
        0xFF3E6AA8L, // blue
        0xFF4E8A6AL, // green
    )
}
