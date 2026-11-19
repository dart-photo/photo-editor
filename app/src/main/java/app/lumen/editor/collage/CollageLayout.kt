package app.lumen.editor.collage

import app.lumen.editor.model.Axis
import app.lumen.editor.model.LayoutNode

/** A cell in normalised canvas coordinates (0..1). */
data class CellRect(val slot: Int, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
}

/**
 * Draggable boundary between children [index] and [index]+1 of the split at [path].
 * The line runs from (x0, y0) to (x1, y1) in normalised coordinates.
 */
data class Divider(
    val path: List<Int>,
    val index: Int,
    val axis: Axis,
    val x0: Float, val y0: Float, val x1: Float, val y1: Float,
    /** Size of the parent split along its axis, to convert drags into weights. */
    val parentExtent: Float,
)

data class ComputedLayout(val cells: List<CellRect>, val dividers: List<Divider>)

object CollageLayout {

    private const val MIN_WEIGHT_FRACTION = 0.08f

    fun compute(root: LayoutNode): ComputedLayout {
        val cells = mutableListOf<CellRect>()
        val dividers = mutableListOf<Divider>()
        walk(root, 0f, 0f, 1f, 1f, emptyList(), cells, dividers)
        return ComputedLayout(cells.sortedBy { it.slot }, dividers)
    }

    private fun walk(
        node: LayoutNode, l: Float, t: Float, r: Float, b: Float, path: List<Int>,
        cells: MutableList<CellRect>, dividers: MutableList<Divider>,
    ) {
        when (node) {
            is LayoutNode.Leaf -> cells += CellRect(node.slot, l, t, r, b)
            is LayoutNode.Split -> {
                val total = node.weights.sum()
                val extent = if (node.axis == Axis.Row) r - l else b - t
                var cursor = if (node.axis == Axis.Row) l else t
                node.children.forEachIndexed { i, child ->
                    val size = extent * node.weights[i] / total
                    val next = cursor + size
                    if (node.axis == Axis.Row) {
                        walk(child, cursor, t, next, b, path + i, cells, dividers)
                        if (i < node.children.lastIndex) dividers += Divider(path, i, node.axis, next, t, next, b, extent)
                    } else {
                        walk(child, l, cursor, r, next, path + i, cells, dividers)
                        if (i < node.children.lastIndex) dividers += Divider(path, i, node.axis, l, next, r, next, extent)
                    }
                    cursor = next
                }
            }
        }
    }

    /** Moves [divider] by [delta] (normalised, along its axis). Keeps every child above a minimum size. */
    fun moveDivider(root: LayoutNode, divider: Divider, delta: Float): LayoutNode = update(root, divider.path) { split ->
        val total = split.weights.sum()
        val dw = delta / divider.parentExtent * total
        val min = total * MIN_WEIGHT_FRACTION
        val a = split.weights[divider.index]
        val b = split.weights[divider.index + 1]
        val clamped = dw.coerceIn(min - a, b - min)
        val weights = split.weights.toMutableList()
        weights[divider.index] = a + clamped
        weights[divider.index + 1] = b - clamped
        split.copy(weights = weights)
    }

    private fun update(node: LayoutNode, path: List<Int>, change: (LayoutNode.Split) -> LayoutNode.Split): LayoutNode {
        val split = node as? LayoutNode.Split ?: return node
        if (path.isEmpty()) return change(split)
        val i = path.first()
        val children = split.children.toMutableList()
        children[i] = update(children[i], path.drop(1), change)
        return split.copy(children = children)
    }

    fun leafCount(node: LayoutNode): Int = when (node) {
        is LayoutNode.Leaf -> 1
        is LayoutNode.Split -> node.children.sumOf { leafCount(it) }
    }
}
