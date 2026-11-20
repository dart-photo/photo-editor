package app.lumen.editor.model

import kotlinx.serialization.Serializable

/**
 * One object-removal result (05 §5.x / 09 xoá vật thể): the inpainted pixels of a rectangle, saved by PatchStore under
 * [id], placed over the SOURCE at [left]..[right] × [top]..[bottom] (source uv). Applied after clone / heal strokes.
 */
@Serializable
data class RemovalPatch(val id: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

@Serializable
data class RemovalState(val patches: List<RemovalPatch> = emptyList())
