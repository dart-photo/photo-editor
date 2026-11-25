package app.lumen.editor.camera

import app.lumen.editor.data.BuiltinPresets
import app.lumen.editor.data.Presets
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FaceState
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FilterState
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
    /** A filter look (Looks id) on top of, or instead of, the preset's own filter; "none" = the preset's. */
    val filterId: String = "none",
    /** A fun / art effect (Effects id) and its amount 0..1. */
    val effectId: String = "none",
    val effectAmount: Float = 0.5f,
    val ratio: CameraRatio = CameraRatio.Classic,
    /** Face sticker id from the downloaded sticker pack; null = none. */
    val stickerId: String? = null,
    /** Face effect: [FaceFx.NONE], [FaceFx.BABY] (Em bé) or [FaceFx.OLD] (Già đi). */
    val faceFx: String = FaceFx.NONE,
    /** The user's own preset ("Của tôi") when [presetId] is one of theirs; built-in ids are looked up instead. */
    val userPreset: app.lumen.editor.data.Preset? = null,
    /** How strongly the preset applies, 0..1 (Presets.scaled). */
    val presetStrength: Float = 1f,
    /** Strength of the filter look, 0..1. */
    val filterStrength: Float = 1f,
)

/** Photo shape: a centred crop of the camera frame ([aspect] = width / height); Full keeps the whole frame. */
enum class CameraRatio(val aspect: Float?) { Classic(3f / 4f), Square(1f), Tall(9f / 16f), Full(null) }

/** Pure mapping from the camera's settings to the live preview state and to the editable draft a capture opens as. */
object CameraLooks {
    private fun preset(look: CameraLook): app.lumen.editor.data.Preset? {
        val id = look.presetId ?: return null
        val p = look.userPreset?.takeIf { it.id == id } ?: BuiltinPresets.byId(id) ?: return null
        return Presets.scaled(p, look.presetStrength)
    }

    /** Centred crop of a frame of [frameAspect] (width / height) to [ratio]. */
    fun crop(ratio: CameraRatio, frameAspect: Float, flipH: Boolean): CropState {
        val a = ratio.aspect ?: return CropState(flipH = flipH)
        if (frameAspect <= 0f) return CropState(flipH = flipH)
        return if (frameAspect > a) {
            val share = a / frameAspect
            CropState(left = (1f - share) / 2f, right = (1f + share) / 2f, flipH = flipH, aspect = a)
        } else {
            val share = frameAspect / a
            if (share >= 0.9999f) CropState(flipH = flipH) else CropState(top = (1f - share) / 2f, bottom = (1f + share) / 2f, flipH = flipH, aspect = a)
        }
    }

    private fun base(look: CameraLook, frameAspect: Float) = EditState(crop = crop(look.ratio, frameAspect, look.front))

    /** Colour of [look] on [state]: preset colour, then the chosen filter look and effect replace the preset's. */
    private fun colour(look: CameraLook, state: EditState): EditState {
        val withPreset = preset(look)?.let { Presets.apply(it.copy(face = null), state) } ?: state
        val filtered = if (look.filterId != "none") withPreset.copy(filter = FilterState(look.filterId, look.filterStrength.coerceIn(0f, 1f))) else withPreset
        val withEffect = if (look.effectId != "none") filtered.copy(effect = EffectState(look.effectId, 1f, look.effectAmount.coerceIn(0f, 1f))) else filtered
        return aged(look, withEffect)
    }

    /** Colour of the face effects: older = less saturated, warmer, more texture, a little vignette; baby = a touch brighter. */
    private fun aged(look: CameraLook, s: EditState): EditState {
        fun c(v: Float) = v.coerceIn(-1f, 1f)
        val a = s.adjust
        return when (look.faceFx) {
            FaceFx.OLD -> s.copy(adjust = a.copy(saturation = c(a.saturation - 0.3f), temperature = c(a.temperature + 0.12f), contrast = c(a.contrast + 0.12f), clarity = c(a.clarity + 0.35f), vignette = c(a.vignette + 0.2f)))
            FaceFx.BABY -> s.copy(adjust = a.copy(exposure = c(a.exposure + 0.06f)))
            else -> s
        }
    }

    /** Live preview: the colour look (a preset's face part needs detected faces, so the live beauty stands in for it). */
    fun previewState(look: CameraLook, frameAspect: Float): EditState = colour(look, base(look, frameAspect))

    /** Strengths of the develop shader's live skin pass (smooth, bright), clamped to 0..1. */
    fun live(look: CameraLook): Pair<Float, Float> {
        val s = look.smooth.coerceIn(0f, 1f)
        val b = look.bright.coerceIn(0f, 1f)
        return when (look.faceFx) {
            // Baby skin: very smooth and bright. Older: no smoothing, so the texture shows.
            FaceFx.BABY -> max(s, 0.85f) to max(b, 0.45f)
            FaceFx.OLD -> 0f to b * 0.5f
            else -> s to b
        }
    }

    /**
     * The captured photo's draft: the same colour as the preview, and the beauty as real face edits on every detected
     * face (smooth, tone), on top of the preset's own face part (never lower than it), so everything stays adjustable.
     */
    fun draftState(look: CameraLook, frameAspect: Float, faceDataId: String?, faceCount: Int): EditState {
        val colour = colour(look, base(look, frameAspect))
        val (smooth, bright) = live(look)
        val template = preset(look)?.face ?: FaceEdit()
        val shape = FaceFx.shape(look.faceFx)
        val face = template.copy(
            smooth = if (look.faceFx == FaceFx.OLD) 0f else max(template.smooth, smooth), tone = max(template.tone, bright),
            eyeSize = shape.eyeSize, nose = shape.nose, mouth = shape.mouth, chin = shape.chin, jaw = shape.jaw, slim = shape.slim,
            forehead = shape.forehead, cheeks = shape.cheeks, plump = shape.plump,
        ).let { if (look.faceFx == FaceFx.NONE) it.copy(eyeSize = template.eyeSize, nose = template.nose, mouth = template.mouth, chin = template.chin, jaw = template.jaw, slim = template.slim, forehead = template.forehead, cheeks = template.cheeks, plump = template.plump) else it }
        if (faceDataId == null || faceCount <= 0 || Presets.isNeutral(face)) return colour
        return colour.copy(face = FaceState(dataId = faceDataId, edits = (0 until faceCount).map { face.copy(index = it) }))
    }
}
