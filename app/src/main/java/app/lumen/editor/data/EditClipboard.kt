package app.lumen.editor.data

import app.lumen.editor.model.EditState

/** Copy/paste of edits between photos. Behaviour is filled in by the presets track. */
object EditClipboard {
    val hasContent: Boolean get() = false

    fun copy(state: EditState) {
        // Filled in by the presets track.
    }

    fun paste(into: EditState): EditState = into
}
