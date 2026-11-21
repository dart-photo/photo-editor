package app.lumen.editor.model

import kotlinx.serialization.Serializable

/** A saved watermark ("Watermark của tôi", 13 D5): text and / or a logo placed against a corner of the photo. */
@Serializable
data class Watermark(
    val id: String,
    val text: String = "",
    /** Logo PNG file name inside the watermark folder; null = text only. */
    val logo: String? = null,
    /** tl | tr | bl | br | center */
    val corner: String = "br",
    val opacity: Float = 0.8f,
    /** Logo width as a fraction of the output width, 0.05..0.6; the text size follows it. */
    val size: Float = 0.25f,
    val color: Long = 0xFFFFFFFF,
    /** Gap to the photo edge as a fraction of the output short side, 0..0.2. */
    val margin: Float = 0.04f,
)
