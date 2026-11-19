package app.lumen.editor.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.lumen.editor.model.EditState

/** Copy/paste of colour edits between photos; in-memory, lives as long as the process. */
object EditClipboard {
    // Compose state, so the editor menu recomposes when content appears; also fine in plain JVM tests.
    private var copied by mutableStateOf<EditState?>(null)

    val hasContent: Boolean get() = copied != null

    fun copy(state: EditState) {
        copied = state
    }

    /** Takes adjust, curves, hsl, splitTone, selective, filter and effect; keeps the target's geometry, local edits and layers. */
    fun paste(into: EditState): EditState {
        val src = copied ?: return into
        return into.copy(
            adjust = src.adjust, curves = src.curves, hsl = src.hsl,
            splitTone = src.splitTone, selective = src.selective, filter = src.filter,
            effect = src.effect,
        )
    }

    fun clear() {
        copied = null
    }
}
