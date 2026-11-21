package app.lumen.editor.engine

import kotlin.math.roundToInt

/**
 * One ID photo size ("quy cách", 13 E5). [widthMm] × [heightMm] printed at [dpi]; [background] ARGB default;
 * [headMin]..[headMax] = crown-to-chin height as a share of the photo height; [eyeLine] = where the eyes sit, as a share
 * of the height from the top.
 *
 * The values are this app's own reasonable defaults, NOT official requirements: offices and embassies change their rules,
 * so the user must check the current official requirements before printing.
 */
data class IdPhotoSpec(
    val id: String,
    val widthMm: Float,
    val heightMm: Float,
    val dpi: Int = 300,
    val background: Int = IdPhotoSpecs.WHITE,
    val headMin: Float,
    val headMax: Float,
    val eyeLine: Float,
) {
    val widthPx: Int get() = mmToPx(widthMm, dpi)
    val heightPx: Int get() = mmToPx(heightMm, dpi)

    /** The head height the auto-frame aims for: the middle of the allowed range. */
    val headTarget: Float get() = (headMin + headMax) / 2f

    companion object {
        fun mmToPx(mm: Float, dpi: Int): Int = (mm / 25.4f * dpi).roundToInt().coerceAtLeast(1)
    }
}

/** The spec table. Data only; see [IdPhotoSpec] about checking official requirements. */
object IdPhotoSpecs {
    const val WHITE = 0xFFFFFFFF.toInt()
    const val BLUE = 0xFF2F6FC6.toInt()
    const val RED = 0xFFC8102E.toInt()
    const val GREY = 0xFFE6E6E6.toInt()

    const val CUSTOM = "custom"
    const val MIN_MM = 10f
    const val MAX_MM = 100f

    val ALL: List<IdPhotoSpec> = listOf(
        IdPhotoSpec("vn_2x3", 20f, 30f, headMin = 0.66f, headMax = 0.76f, eyeLine = 0.42f),
        IdPhotoSpec("vn_3x4", 30f, 40f, headMin = 0.66f, headMax = 0.76f, eyeLine = 0.42f),
        // A taller frame shows more shoulders, so the head takes a smaller share.
        IdPhotoSpec("vn_4x6", 40f, 60f, headMin = 0.60f, headMax = 0.70f, eyeLine = 0.42f),
        IdPhotoSpec("vn_passport", 40f, 60f, headMin = 0.60f, headMax = 0.70f, eyeLine = 0.42f),
        // 2 × 2 in, head 1–1⅜ in, eyes 1⅛–1⅜ in from the bottom.
        IdPhotoSpec("us_2x2", 50.8f, 50.8f, headMin = 0.50f, headMax = 0.69f, eyeLine = 0.375f),
        // 35 × 45 mm, head 32–36 mm.
        IdPhotoSpec("schengen", 35f, 45f, headMin = 0.71f, headMax = 0.80f, eyeLine = 0.43f),
        IdPhotoSpec("cn_visa", 33f, 48f, headMin = 0.58f, headMax = 0.69f, eyeLine = 0.42f),
        IdPhotoSpec("jp_visa", 45f, 45f, headMin = 0.70f, headMax = 0.80f, eyeLine = 0.43f),
    )

    fun byId(id: String): IdPhotoSpec? = ALL.firstOrNull { it.id == id }

    /** A user size in mm (clamped to [MIN_MM]..[MAX_MM]; NaN = 30 × 40) with middle-of-the-road head rules. */
    fun custom(widthMm: Float, heightMm: Float): IdPhotoSpec {
        fun mm(v: Float, default: Float) = if (v.isNaN()) default else v.coerceIn(MIN_MM, MAX_MM)
        return IdPhotoSpec(CUSTOM, mm(widthMm, 30f), mm(heightMm, 40f), headMin = 0.62f, headMax = 0.74f, eyeLine = 0.42f)
    }
}
