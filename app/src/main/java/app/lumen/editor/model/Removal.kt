package app.lumen.editor.model

import kotlinx.serialization.Serializable

/**
 * One object-removal result (05 §5.x / 09 xoá vật thể): the inpainted pixels of a rectangle, saved by PatchStore under
 * [id], placed over the SOURCE at [left]..[right] × [top]..[bottom] (source uv). Applied after clone / heal strokes.
 */
// kind: "remove" (object removal), "redeye" or "shine" (one-tap retouches, replaced as a group when run again), "flyaway",
// "text", "scratch", "glare", "bodyskin" (replaced as a group too), "textedit" and "tattoo" (appended, like "remove").
@Serializable
data class RemovalPatch(
    val id: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val kind: String = "remove",
)

@Serializable
data class RemovalState(val patches: List<RemovalPatch> = emptyList())

/**
 * Face restoration (09 siêu nét khuôn mặt): one GFPGAN patch per face, PNG with a soft alpha mask in PatchStore, drawn over
 * the source after the removal patches at [strength] (0..1).
 */
@Serializable
data class RestoreState(val patches: List<RemovalPatch> = emptyList(), val strength: Float = 1f)
