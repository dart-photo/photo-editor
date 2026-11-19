package app.lumen.editor.data

import app.lumen.editor.engine.ai.Mask
import java.io.File

/** Saves AI masks as files under [dir] so drafts can reference them by id. Stub: Task 1 fills it. */
class MaskStore(private val dir: File) {
    fun save(mask: Mask): String = ""
    fun load(id: String): Mask? = null
    fun delete(id: String) {}
}
