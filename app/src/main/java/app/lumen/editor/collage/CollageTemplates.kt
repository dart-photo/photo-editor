package app.lumen.editor.collage

import app.lumen.editor.model.Axis
import app.lumen.editor.model.LayoutNode
import app.lumen.editor.model.PolyLayout

/**
 * Built-in layouts for 2..9 photos, written as a tiny DSL:
 * `row(...)` = side by side, `col(...)` = stacked, `L` = one photo slot.
 * Slots are numbered left-to-right, top-to-bottom when the tree is built.
 */
object CollageTemplates {

    /** [poly] non-null: a polygon layout; [root] is then only a placeholder with the right slot count. */
    data class Template(val id: String, val root: LayoutNode, val poly: PolyLayout? = null)

    private sealed interface Spec
    private data object L : Spec
    private data class S(val axis: Axis, val children: List<Spec>, val weights: List<Float>?) : Spec

    private fun row(vararg c: Spec, w: List<Float>? = null): Spec = S(Axis.Row, c.toList(), w)
    private fun col(vararg c: Spec, w: List<Float>? = null): Spec = S(Axis.Column, c.toList(), w)

    private val specs: Map<Int, List<Spec>> = mapOf(
        2 to listOf(
            row(L, L), col(L, L), row(L, L, w = listOf(2f, 1f)), col(L, L, w = listOf(2f, 1f)),
        ),
        3 to listOf(
            row(L, L, L), col(L, L, L), row(L, col(L, L)), col(L, row(L, L)),
            row(col(L, L), L), col(row(L, L), L), row(L, col(L, L), w = listOf(2f, 1f)),
        ),
        4 to listOf(
            col(row(L, L), row(L, L)), row(L, L, L, L), col(L, L, L, L), row(L, col(L, L, L), w = listOf(2f, 1f)),
            col(L, row(L, L, L), w = listOf(2f, 1f)), row(col(L, L), col(L, L), w = listOf(1f, 1.6f)),
        ),
        5 to listOf(
            col(row(L, L), row(L, L, L)), col(row(L, L, L), row(L, L)), row(L, col(L, L, L, L), w = listOf(2f, 1f)),
            row(col(L, L), L, col(L, L), w = listOf(1f, 1.6f, 1f)), col(L, row(L, L), row(L, L), w = listOf(1.6f, 1f, 1f)),
        ),
        6 to listOf(
            col(row(L, L, L), row(L, L, L)), row(col(L, L, L), col(L, L, L)), col(row(L, L), row(L, L), row(L, L)),
            col(L, row(L, L, L, L, L), w = listOf(2f, 1f)), row(L, col(L, L), col(L, L, L), w = listOf(1.6f, 1f, 1f)),
        ),
        7 to listOf(
            col(row(L, L, L), row(L), row(L, L, L)), col(row(L, L), row(L, L, L), row(L, L)),
            col(L, row(L, L, L), row(L, L, L), w = listOf(1.6f, 1f, 1f)),
        ),
        8 to listOf(
            col(row(L, L, L, L), row(L, L, L, L)), col(row(L, L), row(L, L, L, L), row(L, L)),
            row(col(L, L, L, L), col(L, L, L, L)),
        ),
        9 to listOf(
            col(row(L, L, L), row(L, L, L), row(L, L, L)), col(row(L, L, L, L), row(L), row(L, L, L, L), w = listOf(1f, 1.6f, 1f)),
            row(col(L, L, L), col(L, L, L), col(L, L, L)),
        ),
    )

    /** Polygon templates for [n] photos (none outside 2..5). */
    fun polyFor(n: Int): List<Template> = PolyLayouts.TEMPLATES[n].orEmpty().map { (id, layout) ->
        Template(id, LayoutNode.Split(Axis.Row, List(n) { LayoutNode.Leaf(it) }), layout)
    }

    fun forCount(n: Int): List<Template> = treeFor(n) + polyFor(n.coerceIn(2, 9))

    /** Split-tree templates only, which TemplateRanking can score. */
    fun treeFor(n: Int): List<Template> = specs[n.coerceIn(2, 9)].orEmpty().mapIndexed { i, spec ->
        var slot = 0
        fun build(s: Spec): LayoutNode = when (s) {
            L -> LayoutNode.Leaf(slot++)
            is S -> LayoutNode.Split(s.axis, s.children.map { build(it) }, s.weights ?: List(s.children.size) { 1f })
        }
        Template("n$n-$i", build(spec))
    }
}
