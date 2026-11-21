package app.lumen.editor.data

import app.lumen.editor.model.ColorMatch
import app.lumen.editor.model.EditState

/** One photo in a batch run. [status] is pending | done | failed. */
data class BatchItem(val path: String, val status: String = "pending")

object BatchPlan {
    const val MAX_PHOTOS = 50

    /** Keeps the look of [recipe]; geometry and per-photo edits are reset because they only fit the photo they were made on. */
    fun stateFor(recipe: EditState): EditState = EditState(
        adjust = recipe.adjust,
        curves = recipe.curves,
        hsl = recipe.hsl,
        splitTone = recipe.splitTone,
        selective = recipe.selective,
        filter = recipe.filter,
        effect = recipe.effect,
    )

    /**
     * "Theo tông ảnh đầu" (13 A4 unified tone): photo [index] gets a full-strength colour match from its own Lab statistics
     * [own] to those of the first photo [first]; the first photo is the reference and keeps no match. A match carried by the
     * recipe (made on some other photo) is dropped either way.
     */
    fun matchToFirst(state: EditState, index: Int, own: FloatArray, first: FloatArray): EditState {
        val match = if (index == 0) null else ColorMatch(own.toList(), first.toList(), 1f)
        return state.copy(filter = state.filter.copy(match = match))
    }

    /** Returns (done, failed, pending). */
    fun summary(items: List<BatchItem>): Triple<Int, Int, Int> {
        val done = items.count { it.status == "done" }
        val failed = items.count { it.status == "failed" }
        return Triple(done, failed, items.size - done - failed)
    }
}
