package app.lumen.editor.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Collage layout as a split tree. A [LayoutNode.Split] lays its children side by side
 * ([Axis.Row]) or stacked ([Axis.Column]); dragging a divider changes two adjacent weights.
 * Leaves point at an image slot.
 */
@Serializable
sealed class LayoutNode {
    @Serializable
    @SerialName("leaf")
    data class Leaf(val slot: Int) : LayoutNode()

    @Serializable
    @SerialName("split")
    data class Split(
        val axis: Axis,
        val children: List<LayoutNode>,
        val weights: List<Float> = List(children.size) { 1f },
    ) : LayoutNode()
}

@Serializable
enum class Axis { Row, Column }

@Serializable
data class CellImage(
    val source: String,
    val zoom: Float = 1f,
    /** Pan, in fractions of the cell size. */
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val flipH: Boolean = false,
    /** Clockwise 90-degree turns, 0..3. */
    val quarterTurns: Int = 0,
    /** Free mode only: photo centre as a fraction of the canvas. */
    val cx: Float = 0.5f,
    val cy: Float = 0.5f,
    /** Free mode only: photo width / canvas width, 0.1..1.5. */
    val size: Float = 0.45f,
    /** Free mode only: clockwise degrees. */
    val rotation: Float = 0f,
)

@Serializable
enum class CollageMode { Grid, StitchVertical, StitchHorizontal, Free, Meme, Poster }

@Serializable
data class CollageState(
    val templateId: String,
    val root: LayoutNode,
    val images: List<CellImage>,
    val aspectW: Int = 1,
    val aspectH: Int = 1,
    /** Gap between cells, as a fraction of the shorter canvas side. */
    val spacing: Float = 0.012f,
    /** Corner radius, as a fraction of the shorter canvas side. */
    val cornerRadius: Float = 0f,
    val background: Long = 0xFFFFFFFF,
    val mode: CollageMode = CollageMode.Grid,
    /** Free mode white border, as a fraction of the shorter canvas side, 0..0.05. */
    val freeBorder: Float = 0.012f,
    val freeShadow: Boolean = true,
    /** color | gradient | blur. */
    val backgroundKind: String = "color",
    /** Second gradient colour. */
    val background2: Long = 0xFFE8D5C4,
    /** Gradient direction in degrees, 0 = left to right, 90 = top to bottom. */
    val gradientAngle: Float = 90f,
    /** Which photo is blurred for the "blur" background. */
    val blurSlot: Int = 0,
    /** 0 = off; else the fraction (0.08..0.5) of each later photo kept at the bottom, vertical stitch only. */
    val subtitleBand: Float = 0f,
    /** Non-null: Grid mode draws these polygon cells instead of [root]. */
    val poly: PolyLayout? = null,
    /** Meme mode template id (see MemeLayouts). */
    val memeTemplate: String = "meme_classic",
    /** Meme mode caption boxes, in the template's box order. */
    val memeCaptions: List<MemeCaption> = emptyList(),
    /** Vertical stitch: cut the shared status / nav bands and overlaps of screenshots (13 E2). */
    val shotTrim: Boolean = false,
    /** Per photo visible part found for [shotTrim]; empty or stale (size differs) means not computed yet. */
    val shotCrops: List<ShotCrop> = emptyList(),
    /** Poster mode template (13 E1), embedded so a draft keeps it even if a saved template is deleted. */
    val poster: PosterTemplate? = null,
    /** Poster mode texts, in the template's text-box order. */
    val posterCaptions: List<MemeCaption> = emptyList(),
) {
    val aspect get() = aspectW.toFloat() / aspectH
}

/** Visible part of a stitched photo, as fractions of its height (13 E2 screenshot trimming). */
@Serializable
data class ShotCrop(val top: Float = 0f, val bottom: Float = 1f)

/** Polygon cell layout: [points] are x0,y0,x1,y1... on the canvas (0..1); cell i lists point indices and shows image slot i. */
@Serializable
data class PolyLayout(
    val points: List<Float>,
    val cells: List<List<Int>>,
    val handles: List<PolyHandle> = emptyList(),
)

/** Draggable group of points; the first point is the reference whose [axis] ("x" | "y") value is limited to [min]..[max]. */
@Serializable
data class PolyHandle(val points: List<Int>, val axis: String, val min: Float = 0.1f, val max: Float = 0.9f)

/** One meme caption; null style fields fall back to the template box's default. */
@Serializable
data class MemeCaption(
    val text: String = "",
    /** Multiplies the box's default font size, 0.4..1.6; auto-fit still shrinks it to fit. */
    val scale: Float = 1f,
    val color: Long? = null,
    val outline: Boolean? = null,
)
