package app.lumen.editor.model

import kotlinx.serialization.Serializable

/**
 * Sky replacement (Bầu trời → thay trời, spec 2026-12-02-sky-replacement-design.md). Off while [source] is null.
 * The colour match is never stored: it is recomputed from these values on every render.
 */
@Serializable
data class SkyReplace(
    /** "builtin:<id>" (assets/skies/<id>.jpg) or a draft source path (the user's own sky photo); null = no replacement. */
    val source: String? = null,
    /** MaskStore id of the refined sky mask (preview resolution, 255 = sky), null until the sky was found. */
    val maskId: String? = null,
    /** Brush fixes in SOURCE uv: brush "solid" adds sky, "eraser" removes it. */
    val strokes: List<Stroke> = emptyList(),
    /** Colour match of the rest of the photo to the new sky, 0..1. */
    val match: Float = 0.65f,
    /** Sky placement: zoom 1..4, move −1..1 (x: left..right, y: up..down), mirror. */
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val flipH: Boolean = false,
    /** Skyline softness 0..1. */
    val feather: Float = 0.3f,
    /** One of SkyPresets' looks applied to the new sky, or null. */
    val look: String? = null,
) {
    val active: Boolean get() = source != null && maskId != null
}
