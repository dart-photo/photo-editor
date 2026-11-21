package app.lumen.editor.camera

import app.lumen.editor.data.BuiltinPresets
import app.lumen.editor.data.Presets
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FaceState
import kotlin.math.max

/**
 * What the camera is set to (10 §10.3): a built-in preset as the colour look (null = none), live beauty 0..1 (skin
 * smoothing and brightening), and which camera is in use (the front one is shown like a mirror).
 */
data class CameraLook(
    val presetId: String? = null,
    val smooth: Float = 0.4f,
    val bright: Float = 0.2f,
    val front: Boolean = true,
)

/** Pure mapping from the camera's settings to the live preview state and to the editable draft a capture opens as. */
object CameraLooks {
    private fun preset(look: CameraLook) = look.presetId?.let(BuiltinPresets::byId)

    private fun base(look: CameraLook) = EditState(crop = CropState(flipH = look.front))

    /** Live preview: the preset's colour (its face part needs detected faces, so the live beauty stands in for it). */
    fun previewState(look: CameraLook): EditState {
        val p = preset(look) ?: return base(look)
        return Presets.apply(p.copy(face = null), base(look))
    }

    /** Strengths of the develop shader's live skin pass (smooth, bright), clamped to 0..1. */
    fun live(look: CameraLook): Pair<Float, Float> = look.smooth.coerceIn(0f, 1f) to look.bright.coerceIn(0f, 1f)

    /**
     * The captured photo's draft: the same colour as the preview, and the beauty as real face edits on every detected
     * face (smooth, tone), on top of the preset's own face part (never lower than it), so everything stays adjustable.
     */
    fun draftState(look: CameraLook, faceDataId: String?, faceCount: Int): EditState {
        val colour = preset(look)?.let { Presets.apply(it.copy(face = null), base(look)) } ?: base(look)
        val (smooth, bright) = live(look)
        val template = preset(look)?.face ?: FaceEdit()
        val face = template.copy(smooth = max(template.smooth, smooth), tone = max(template.tone, bright))
        if (faceDataId == null || faceCount <= 0 || Presets.isNeutral(face)) return colour
        return colour.copy(face = FaceState(dataId = faceDataId, edits = (0 until faceCount).map { face.copy(index = it) }))
    }
}
