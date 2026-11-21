package app.lumen.editor.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Overlay on the finished image. Positions are normalised in the OUTPUT (cropped) image. */
@Serializable
sealed class Layer {
    abstract val id: String
    abstract val cx: Float
    abstract val cy: Float
    abstract val scale: Float
    abstract val rotation: Float
    abstract val opacity: Float
    /** normal | multiply | screen | overlay | softlight | darken | lighten */
    abstract val blend: String
    /** none | circle | rect | heart | star */
    abstract val mask: String
    /** Soft mask edge, 0..0.5 of the layer's short side. */
    abstract val maskFeather: Float
    /** "Sau chủ thể" (13 C4): the cutout subject is cut out of this layer so it looks behind the person. */
    abstract val behindSubject: Boolean
}

@Serializable
@SerialName("text")
data class TextLayer(
    override val id: String,
    val text: String,
    val color: Long = 0xFFFFFFFF,
    /** sans | serif | mono */
    val font: String = "sans",
    val bold: Boolean = false,
    val italic: Boolean = false,
    /** 0 left, 1 centre, 2 right. */
    val align: Int = 1,
    val strokeColor: Long = 0xFF000000,
    /** Fraction of the font size, 0..0.2. */
    val strokeWidth: Float = 0f,
    val shadow: Float = 0f,
    /** ARGB, 0 = none. */
    val background: Long = 0,
    /** Watermark: repeat the text across the whole output. */
    val tile: Boolean = false,
    /** Gap between repeats, fraction of the output short side, 0.02..0.5. */
    val tileGap: Float = 0.15f,
    override val cx: Float = 0.5f,
    override val cy: Float = 0.5f,
    /** Font size as a fraction of the output short side, 0.02..0.5. */
    override val scale: Float = 0.08f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val mask: String = "none",
    override val maskFeather: Float = 0f,
    override val behindSubject: Boolean = false,
) : Layer()

@Serializable
@SerialName("image")
data class ImageLayer(
    override val id: String,
    val source: String,
    val flipH: Boolean = false,
    /** Sticker outline (13 D3) along the alpha edge: width as a fraction of the image's long side, 0..0.15 (0 = off). */
    val outlineWidth: Float = 0f,
    val outlineColor: Long = 0xFFFFFFFF,
    override val cx: Float = 0.5f,
    override val cy: Float = 0.5f,
    /** Width as a fraction of the output width, 0.05..3. */
    override val scale: Float = 0.4f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val mask: String = "none",
    override val maskFeather: Float = 0f,
    override val behindSubject: Boolean = false,
) : Layer()

/** One freehand stroke. Points are x0,y0,x1,y1… normalised in the OUTPUT image. */
@Serializable
data class Stroke(
    /** solid | neon | dashed | eraser */
    val brush: String = "solid",
    val color: Long = 0xFFFFFFFF,
    /** Fraction of the output short side, 0.002..0.1. */
    val width: Float = 0.01f,
    val opacity: Float = 1f,
    val points: List<Float> = emptyList(),
)

/** Freehand drawing. Always covers the whole output, so the pose fields stay at their defaults. */
@Serializable
@SerialName("paint")
data class PaintLayer(
    override val id: String,
    val strokes: List<Stroke> = emptyList(),
    override val cx: Float = 0.5f,
    override val cy: Float = 0.5f,
    override val scale: Float = 1f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val mask: String = "none",
    override val maskFeather: Float = 0f,
    override val behindSubject: Boolean = false,
) : Layer()

/** Vector shape with optional fill and outline. */
@Serializable
@SerialName("shape")
data class ShapeLayer(
    override val id: String,
    /** rect | ellipse | star | heart | arrow | line */
    val shape: String = "rect",
    /** ARGB, 0 = no fill. */
    val fill: Long = 0xFFFFFFFF,
    /** 0 = solid fill; otherwise a top-to-bottom gradient from fill to fill2. */
    val fill2: Long = 0,
    val strokeColor: Long = 0xFF000000,
    /** Fraction of the output short side, 0..0.05. */
    val strokeWidth: Float = 0f,
    /** Width / height, 0.2..5. */
    val aspect: Float = 1f,
    override val cx: Float = 0.5f,
    override val cy: Float = 0.5f,
    /** Width as a fraction of the output width, 0.03..2. */
    override val scale: Float = 0.3f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val mask: String = "none",
    override val maskFeather: Float = 0f,
    override val behindSubject: Boolean = false,
) : Layer()
