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
    /** Text background shape: rounded | pill | rect | outline | strip. */
    val backgroundStyle: String = "rounded",
    /** Text background opacity multiplier, 0..1 (1 preserves the ARGB alpha stored in [background]). */
    val backgroundAlpha: Float = 1f,
    /** Watermark: repeat the text across the whole output. */
    val tile: Boolean = false,
    /** Gap between repeats, fraction of the output short side, 0.02..0.5. */
    val tileGap: Float = 0.15f,
    /** Speech-bubble frame (13 D2): none | round | oval | rect | cloud | shout | thought | callout. */
    val bubble: String = "none",
    val bubbleColor: Long = 0xFFFFFFFF,
    /** Bubble outline colour; 0 = no outline. */
    val bubbleStroke: Long = 0xFF000000,
    /** Tail tip relative to the bubble centre, in units of the bubble's half width / half height (−3..3). */
    val tailX: Float = -0.5f,
    val tailY: Float = 1.6f,
    /** Text bent along an arc, −1..1 (0 = straight, positive arches upward). */
    val arc: Float = 0f,
    /** Outer glow strength, 0..1 (0 = off). */
    val glow: Float = 0f,
    val glowColor: Long = 0xFFFFEB3B,
    /** Letter spacing in ems, 0..0.6 (typography layouts space out capitals); 0 = the font's own. */
    val letterSpacing: Float = 0f,
    /** Line height multiplier for multi-line text, 0.8..1.6. */
    val lineSpacing: Float = 1f,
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
    /**
     * Eraser strokes on the picture (cut-out "Tẩy"): points in the picture's own 0..1 frame, width as a fraction of the
     * picture width. Drawn as transparency, so the source file is never changed and undo / redo just edit this list.
     */
    val erase: List<Stroke> = emptyList(),
    /**
     * Cut-out "Khớp màu": colour transfer from the picture's own statistics to the background's around it (strength =
     * how much), then [toneBrightness] and [toneWarmth], each −1..1; null / 0 = the picture as it is.
     */
    val tone: ColorMatch? = null,
    val toneBrightness: Float = 0f,
    val toneWarmth: Float = 0f,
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
    /** solid | neon | dashed | eraser | pattern */
    val brush: String = "solid",
    val color: Long = 0xFFFFFFFF,
    /** Fraction of the output short side, 0.002..0.1. */
    val width: Float = 0.01f,
    val opacity: Float = 1f,
    val points: List<Float> = emptyList(),
    /** Pattern brush (13 D1) stamp: heart | star | flower | sparkle | bubble | ribbon. */
    val pattern: String = "heart",
    /** Gap between stamps as a multiple of the stamp size, 0.6..4. */
    val spacing: Float = 1.4f,
    /** Random rotation, 0..1 of ±180°. */
    val jitter: Float = 0.5f,
    /** Kept in the stroke so the random rotations redraw identically. */
    val seed: Int = 0,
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

/**
 * Magnifier (13 D4): a circle at (cx, cy) showing the rendered output around (sx, sy) enlarged [zoom] times, with a border
 * and a connector line back to the source.
 */
@Serializable
@SerialName("magnifier")
data class MagnifierLayer(
    override val id: String,
    /** Source centre, normalised in the OUTPUT image. */
    val sx: Float = 0.5f,
    val sy: Float = 0.5f,
    /** 1.5..4. */
    val zoom: Float = 2f,
    val borderColor: Long = 0xFFFFFFFF,
    val connector: Boolean = true,
    override val cx: Float = 0.75f,
    override val cy: Float = 0.3f,
    /** Circle radius as a fraction of the output short side, 0.04..0.45. */
    override val scale: Float = 0.16f,
    override val rotation: Float = 0f,
    override val opacity: Float = 1f,
    override val blend: String = "normal",
    override val mask: String = "none",
    override val maskFeather: Float = 0f,
    override val behindSubject: Boolean = false,
) : Layer()
