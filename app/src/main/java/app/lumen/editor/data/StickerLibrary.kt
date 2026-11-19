package app.lumen.editor.data

import java.io.File
import java.util.UUID

/** PNG stickers cut from the user's photos, kept in one folder. The caller writes the PNG into [newFile]. */
class StickerLibrary(private val dir: File) {
    init {
        dir.mkdirs()
    }

    // Random suffix, not a timestamp: two saves in the same millisecond must not collide.
    fun newFile(): File = File(dir, "sticker-${UUID.randomUUID()}.png")

    /** Newest first; non-PNG files are ignored. */
    fun list(): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".png") }.orEmpty()
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenBy { it.name })

    fun delete(file: File): Boolean =
        file.parentFile?.canonicalPath == dir.canonicalPath && file.delete()
}
