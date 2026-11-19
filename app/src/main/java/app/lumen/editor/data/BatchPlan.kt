package app.lumen.editor.data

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

    /** Returns (done, failed, pending). */
    fun summary(items: List<BatchItem>): Triple<Int, Int, Int> {
        val done = items.count { it.status == "done" }
        val failed = items.count { it.status == "failed" }
        return Triple(done, failed, items.size - done - failed)
    }
}
