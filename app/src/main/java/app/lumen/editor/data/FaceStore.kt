package app.lumen.editor.data

import app.lumen.editor.engine.ai.Face
import java.io.File

/** Detected faces saved under [dir] so a draft keeps the same faces (and face indices) across sessions. Task 1. */
@Suppress("UNUSED_PARAMETER")
class FaceStore(private val dir: File) {
    /** Saves [faces] (may be empty) and returns a new id. */
    fun save(faces: List<Face>): String = throw NotImplementedError("batch 11 task 1")

    /** Null for an unknown id or an unreadable file. */
    fun load(id: String): List<Face>? = null
}
