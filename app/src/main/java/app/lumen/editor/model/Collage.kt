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
)

@Serializable
enum class CollageMode { Grid, StitchVertical, StitchHorizontal }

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
) {
    val aspect get() = aspectW.toFloat() / aspectH
}
