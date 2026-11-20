package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.CloneStroke

/**
 * Automatic blemish and mole removal (03 §3.3): finds small dark / red spots on the facial skin with a difference of
 * Gaussians and turns each into a single-point "heal" stroke whose source is nearby clean skin. Filled in by batch 15 task 1.
 */
object BlemishMath {
    /**
     * [argb] = the photo (w × h, the preview), [faces] = detected faces (source uv). [kind] = "acne" (small, red or dark)
     * | "mole" (darker, rounder, a little larger). Returns heal strokes in SOURCE uv; existing strokes are not repeated by the
     * caller's list (pass them in [existing] so spots already healed are skipped).
     */
    @Suppress("UNUSED_PARAMETER")
    fun detect(argb: IntArray, w: Int, h: Int, faces: List<Face>, kind: String, existing: List<CloneStroke> = emptyList()): List<CloneStroke> =
        emptyList()
}
